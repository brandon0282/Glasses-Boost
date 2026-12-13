package dev.bws.glassesboost

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** Keeps the effect alive and switches it on/off as the glasses connect and disconnect. */
class BoostService : Service() {
    companion object {
        const val ACTION_NEXT = "next"
        const val ACTION_STOP = "stop"
        const val ACTION_FIND = "find"
        private const val CHANNEL = "boost"
        private const val NOTIF_ID = 1

        @Volatile var instance: BoostService? = null; private set
        var status: String = "Off"; private set
        var listener: (() -> Unit)? = null

        fun start(ctx: Context, action: String? = null) {
            val i = Intent(ctx, BoostService::class.java).setAction(action)
            if (instance != null) ctx.startService(i) else ctx.startForegroundService(i)
        }

        private val BT_OUT = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
        )

        fun outputs(ctx: Context): List<String> =
            ctx.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .filter { it.type in BT_OUT }.mapNotNull { it.productName?.toString()?.takeIf(String::isNotBlank) }.distinct()
    }

    private val engine = Engine()
    lateinit var battery: Battery; private set
    private lateinit var prefs: Prefs
    private lateinit var am: AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            added.filter { it.type in BT_OUT && it.isSink }.map { it.productName.toString() }.distinct()
                .forEach { EventLog.add(this@BoostService, "Connected: $it"); battery.glassesAppeared(it) }
            evaluate()
        }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            removed.filter { it.type in BT_OUT && it.isSink }.map { it.productName.toString() }.distinct()
                .forEach { EventLog.add(this@BoostService, "Disconnected: $it") }
            evaluate()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        am = getSystemService(AudioManager::class.java)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Boost status", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(NOTIF_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        instance = this
        am.registerAudioDeviceCallback(devices, main)
        am.addOnModeChangedListener(mainExecutor, modeListener)
        EventLog.add(this, "Glasses Boost started")
        battery = Battery(this, prefs) { listener?.invoke() }
        battery.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { prefs.serviceOn = false; stopSelf(); return START_NOT_STICKY }
            ACTION_FIND -> { Finder.start(this); return START_STICKY }
            ACTION_NEXT -> prefs.mode = Mode.entries[(prefs.mode.ordinal + 1) % Mode.entries.size]
        }
        if (!prefs.serviceOn) { stopSelf(); return START_NOT_STICKY }
        evaluate()
        return START_STICKY
    }

    private fun glasses(): String? {
        val want = prefs.glassesName.trim()
        return outputs(this).firstOrNull { want.isEmpty() || it.contains(want, ignoreCase = true) }
    }

    private var lastLogged = ""
    private val modeListener = AudioManager.OnModeChangedListener { m ->
        EventLog.add(this, when (m) {
            AudioManager.MODE_IN_CALL -> "Phone call audio started"
            AudioManager.MODE_IN_COMMUNICATION -> "Voice/video call audio started (app call or voice assistant)"
            AudioManager.MODE_RINGTONE -> "Phone ringing"
            else -> "Call audio ended"
        })
    }

    /** Re-read settings and apply them. Safe to call often (slider drags). */
    fun evaluate() {
        val mode = prefs.mode
        val sound = prefs.sound(mode)
        val g = glasses()
        status = when {
            sound == null -> { engine.release(); "Bypass — sound is untouched" }
            prefs.onlyGlasses && g == null -> { engine.release(); "Waiting for \"${prefs.glassesName}\" to connect" }
            engine.apply(sound) -> "${mode.label} — on ${g ?: "all outputs"}"
            else -> "Couldn't start the effect: ${engine.lastError}"
        }
        if (status != lastLogged && !status.startsWith("Custom")) { EventLog.add(this, "Boost: $status"); lastLogged = status }
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification())
        BoostTile.refresh(this)
        listener?.invoke()
    }

    private fun notification(): Notification {
        fun svc(action: String, req: Int) = PendingIntent.getService(
            this, req, Intent(this, BoostService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("Glasses Boost")
            .setContentText(status)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Find glasses", svc(ACTION_FIND, 3)).build())
            .addAction(Notification.Action.Builder(null, "Next preset", svc(ACTION_NEXT, 1)).build())
            .addAction(Notification.Action.Builder(null, "Turn off", svc(ACTION_STOP, 2)).build())
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .build()
    }

    override fun onDestroy() {
        am.unregisterAudioDeviceCallback(devices)
        am.removeOnModeChangedListener(modeListener)
        EventLog.add(this, "Glasses Boost stopped")
        battery.stop()
        engine.release()
        instance = null
        status = "Off"
        BoostTile.refresh(this)
        listener?.invoke()
        super.onDestroy()
    }
}
