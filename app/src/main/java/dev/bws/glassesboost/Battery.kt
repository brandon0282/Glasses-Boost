package dev.bws.glassesboost

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Speaks the glasses' battery when they connect, and warns at 20% / 10%.
 * The glasses report battery to the phone over the hands-free link (AT+IPHONEACCEV) a moment after connecting;
 * Android rebroadcasts it as BATTERY_LEVEL_CHANGED, which needs the "Nearby devices" permission.
 */
@SuppressLint("MissingPermission")
class Battery(private val ctx: Context, private val prefs: Prefs, private val onLevel: () -> Unit) {
    companion object {
        const val ACTION_LEVEL = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"

        fun permitted(ctx: Context) = Build.VERSION.SDK_INT < 31 ||
            ctx.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    }

    private val main = Handler(Looper.getMainLooper())
    private val speaker = Speaker(ctx)
    private val pending = HashMap<String, Runnable>()       // address -> fallback announcement
    private val lastSpoken = HashMap<String, Long>()          // address -> time of last connect announcement
    private val warned = HashMap<String, Int>()               // address -> lowest threshold already warned

    private fun matches(d: BluetoothDevice?): Boolean {
        if (d == null || !permitted(ctx)) return false
        val name = runCatching { d.name }.getOrNull() ?: return false
        val want = prefs.glassesName.trim()
        return want.isEmpty() || name.contains(want, ignoreCase = true)
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            @Suppress("DEPRECATION") val d: BluetoothDevice? = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            if (!matches(d)) return
            val addr = d!!.address
            if (i.action == BluetoothDevice.ACTION_ACL_CONNECTED) EventLog.add(ctx, "Bluetooth link up: ${runCatching { d.name }.getOrNull()}")
            when (i.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> connected(d)
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    pending.remove(addr)?.let(main::removeCallbacks)
                    EventLog.add(ctx, "Bluetooth link down: " + (i.extras?.keySet()?.joinToString { k -> "$k=${i.extras?.get(k)}" } ?: ""))
                }
                ACTION_LEVEL -> {
                    val level = i.getIntExtra(EXTRA_LEVEL, -1)
                    if (level < 0) return
                    prefs.lastBattery = level
                    BatteryHistory.add(ctx, level)
                    EventLog.add(ctx, "Battery report: $level%")
                    onLevel()
                    pending.remove(addr)?.let { main.removeCallbacks(it); announce(addr, level, delayMs = 1500) }
                        ?: warnIfLow(addr, level)
                }
            }
        }
    }

    fun start() {
        val f = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(ACTION_LEVEL)
        }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED)
        else ctx.registerReceiver(receiver, f)
    }

    fun stop() {
        runCatching { ctx.unregisterReceiver(receiver) }
        pending.values.forEach(main::removeCallbacks); pending.clear()
        speaker.shutdown()
    }

    /** Called when the glasses' audio output appears (they were just turned on / connected). */
    fun glassesAppeared(name: String) {
        if (!permitted(ctx)) { EventLog.add(ctx, "Can't read battery: Nearby devices permission is off"); return }
        val bm = ctx.getSystemService(BluetoothManager::class.java)
        val d = runCatching { bm.adapter?.bondedDevices?.firstOrNull { runCatching { it.name }.getOrNull() == name } }.getOrNull()
        if (d != null && matches(d)) connected(d)
    }

    private fun connected(d: BluetoothDevice) {
        val addr = d.address
        if (System.currentTimeMillis() - (lastSpoken[addr] ?: 0L) < 20_000) return // flaky reconnects
        warned.remove(addr)
        // Usually the battery report arrives within a couple of seconds; if it doesn't, ask Android directly.
        val fallback = Runnable { pending.remove(addr); announce(addr, readLevel(d), delayMs = 0) }
        pending.remove(addr)?.let(main::removeCallbacks)
        pending[addr] = fallback
        main.postDelayed(fallback, 4000)
    }

    private fun announce(addr: String, level: Int, delayMs: Long) {
        if (!prefs.announceConnect) { if (level >= 0) warnIfLow(addr, level); return }
        lastSpoken[addr] = System.currentTimeMillis()
        if (level in 0..100) {
            // Count a low level as already warned, so the connect announcement isn't followed by a duplicate warning.
            warned[addr] = when { level <= 10 -> 10; level <= 20 -> 20; else -> 100 }
        }
        val text = if (level in 0..100) "Glasses connected. Battery $level percent." + if (level <= 20) " Charge soon." else ""
                   else "Glasses connected."
        main.postDelayed({ speaker.say(text); EventLog.add(ctx, "Said: $text") }, delayMs)
    }

    private fun warnIfLow(addr: String, level: Int) {
        if (!prefs.lowWarnings) return
        val done = warned[addr] ?: 100
        if (level > 30) { warned[addr] = 100; return } // charged back up: re-arm
        val threshold = when { level <= 10 -> 10; level <= 20 -> 20; else -> return }
        if (threshold >= done) return
        warned[addr] = threshold
        EventLog.add(ctx, "Low-battery warning at $level%")
        speaker.say(if (threshold == 10) "Glasses battery $level percent. Charge them soon." else "Glasses battery low, $level percent.")
    }

    /** Hidden-but-public-ish BluetoothDevice.getBatteryLevel(); -1 if unavailable. */
    private fun readLevel(d: BluetoothDevice): Int = runCatching {
        BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(d) as Int
    }.getOrDefault(-1)

    fun say(text: String) { speaker.say(text); EventLog.add(ctx, "Said: $text") }

    /** For the "Say battery now" button. Returns what was said, for on-screen feedback. */
    fun sayNow(): String {
        val bm = ctx.getSystemService(BluetoothManager::class.java)
        val dev = if (permitted(ctx)) runCatching { bm.adapter?.bondedDevices?.filter(::matches) }.getOrNull().orEmpty() else emptyList()
        val connected = BoostService.outputs(ctx).any { prefs.glassesName.isBlank() || it.contains(prefs.glassesName, true) }
        val level = dev.map(::readLevel).firstOrNull { it >= 0 } ?: if (connected) prefs.lastBattery else -1
        if (connected && level >= 0) { prefs.lastBattery = level; BatteryHistory.add(ctx, level) }
        val text = when {
            !connected -> "Glasses aren't connected."
            level >= 0 -> "Glasses battery $level percent."
            else -> "Glasses battery level isn't available yet."
        }
        speaker.say(text)
        EventLog.add(ctx, "Say battery now: $text")
        return text
    }
}
