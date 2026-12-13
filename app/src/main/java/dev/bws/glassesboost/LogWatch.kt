package dev.bws.glassesboost

import android.content.Context

/**
 * Keeps one filtered `logcat` stream open so the left-behind check can see why the glasses disconnected.
 * Android 13+ only grants log access to an app that is on screen when it starts reading, so this stream is
 * (re)started from the app's screen and then keeps running in the background with the service.
 *
 * - "uncommon disconnection reason:HCI_ERR_CONNECTION_TOUT" = link timeout (out of range).
 *   A power-off from the glasses' button logs nothing.
 * - Bluetooth quality reports (every ~6 s while connected) prove we can actually see system log lines.
 */
object LogWatch {
    private data class Drop(val atMs: Long, val reason: String)
    private val drops = ArrayDeque<Drop>()
    @Volatile private var proc: Process? = null
    @Volatile private var lastForeign = 0L
    @Volatile private var startedAt = 0L
    private val rx = Regex("""uncommon disconnection reason:(HCI_\w+)""")
    private val nameRx = Regex("""mAddr: .*mName: ([^,]*),""")
    private val rssiRx = Regex("""mRssi: (-?\d+)""")
    private data class Signal(val dbm: Int, val at: Long)
    private val signal = HashMap<String, Signal>()

    /** Latest RSSI (dBm) from the Bluetooth quality reports for a device whose name contains [name], if fresh. */
    fun rssi(name: String, maxAgeMs: Long = 20_000): Int? = synchronized(signal) {
        signal.entries.filter { name.isBlank() || it.key.contains(name.trim(), true) }
            .map { it.value }.maxByOrNull { it.at }?.takeIf { System.currentTimeMillis() - it.at < maxAgeMs }?.dbm
    }

    /** True if we've seen other apps' log lines in the last [windowMs]. */
    fun readable(windowMs: Long = 90_000) = proc?.isAlive == true && System.currentTimeMillis() - lastForeign < windowMs
    val running get() = proc?.isAlive == true

    /** Call from the app's screen (foreground). Restarts the stream if it's dead or blind. */
    fun ensure(ctx: Context) {
        val p = proc
        val blind = p != null && System.currentTimeMillis() - startedAt > 30_000 && !readable(5 * 60_000)
        if (p?.isAlive == true && !blind) return
        p?.destroy()
        val app = ctx.applicationContext
        val me = android.os.Process.myPid()
        val np = runCatching {
            ProcessBuilder("logcat", "-v", "epoch", "-T", "1", "-s",
                "bt_btm_sec:D", "BluetoothQualityReportNativeInterface:I")
                .redirectErrorStream(true).start()
        }.getOrNull() ?: return
        proc = np; startedAt = System.currentTimeMillis(); lastForeign = 0L
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        var announced = false
        var blockName: String? = null
        main.postDelayed({
            if (proc === np && lastForeign == 0L) EventLog.add(app, "Bluetooth log: no access yet (power-off detection off). Allow log access when Android asks.")
        }, 30_000)
        Thread {
            runCatching {
                np.inputStream.bufferedReader().forEachLine { line ->
                    val f = line.trim().split(Regex("\\s+"), limit = 4)
                    if (f.getOrNull(1)?.toIntOrNull()?.let { it != me } == true) {
                        lastForeign = System.currentTimeMillis()
                        if (!announced) { announced = true; main.post { EventLog.add(app, "Bluetooth log access OK: power-off detection on") } }
                    }
                    nameRx.find(line)?.let { blockName = it.groupValues[1].trim() }
                    rssiRx.find(line)?.groupValues?.get(1)?.toIntOrNull()?.let { r ->
                        blockName?.let { n -> if (r < 0) synchronized(signal) { signal[n] = Signal(r, System.currentTimeMillis()) } }
                    }
                    rx.find(line)?.groupValues?.get(1)?.let { r ->
                        val t = f.getOrNull(0)?.toDoubleOrNull()?.let { (it * 1000).toLong() } ?: System.currentTimeMillis()
                        synchronized(drops) { drops.addLast(Drop(t, r)); while (drops.size > 50) drops.removeFirst() }
                    }
                }
            }
        }.apply { isDaemon = true; name = "logwatch" }.start()
        EventLog.add(app, "Watching the Bluetooth log for disconnect reasons")
    }

    fun stop() { proc?.destroy(); proc = null }

    /** Link-loss reason logged within [atMs-8s, atMs+5s], or null. */
    fun timeoutNear(atMs: Long, reasons: Set<String>): String? = synchronized(drops) {
        drops.lastOrNull { it.atMs in (atMs - 8_000)..(atMs + 5_000) && it.reason in reasons }?.reason
    }
}
