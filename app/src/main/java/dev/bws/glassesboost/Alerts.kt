package dev.bws.glassesboost

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object Alerts {
    const val CHANNEL = "alerts"
    const val ID_LEFT = 20
    const val ID_CHARGE = 21

    fun canNotify(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun post(ctx: Context, id: Int, title: String, text: String, actions: List<Notification.Action> = emptyList()) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Alerts (left behind, glasses still on, charge reminder)", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true); vibrationPattern = longArrayOf(0, 300, 150, 300)
        })
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_tile).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true)
            .apply { actions.forEach { addAction(it) } }.build()
        if (canNotify(ctx)) nm.notify(id, n)
    }

    fun cancel(ctx: Context, id: Int) = ctx.getSystemService(NotificationManager::class.java).cancel(id)
}

/** "Did you leave your glasses behind?" when they drop off unexpectedly. */
object LeftBehind {
    private val main = Handler(Looper.getMainLooper())
    private val fmt = SimpleDateFormat("h:mm a", Locale.US)

    fun hasLocation(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ctx.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * Reads the system log around the disconnect. Android's Bluetooth stack logs
     * "Got uncommon disconnection reason:HCI_ERR_CONNECTION_TOUT" when a link times out (out of range),
     * but logs nothing for a normal power-off from the glasses' button.
     * readable = false when the app can't see other apps' log lines (log access not granted/approved).
     */
    private data class Verdict(val readable: Boolean, val timeout: String?)
    private val TIMEOUTS = setOf("HCI_ERR_CONNECTION_TOUT", "HCI_ERR_LMP_RESPONSE_TIMEOUT", "HCI_ERR_LMP_ERR_TRANS_COLLISION", "HCI_ERR_UNSPECIFIED")

    private fun readVerdict(atMs: Long): Verdict = runCatching {
        val from = (atMs - 8_000) / 1000.0; val to = (atMs + 5_000) / 1000.0
        val p = ProcessBuilder("logcat", "-d", "-v", "epoch", "-T", String.format(Locale.US, "%.3f", from))
            .redirectErrorStream(true).start()
        val me = android.os.Process.myPid()
        var readable = false; var timeout: String? = null
        val rx = Regex("""uncommon disconnection reason:(HCI_\w+)""")
        val ws = Regex("\\s+")
        p.inputStream.bufferedReader().forEachLine { line ->
            val f = line.trim().split(ws, limit = 4)
            val t = f.getOrNull(0)?.toDoubleOrNull() ?: return@forEachLine
            if (f.getOrNull(1)?.toIntOrNull()?.let { it != me } == true) readable = true
            if (t in from..to) rx.find(line)?.groupValues?.get(1)?.takeIf { it in TIMEOUTS }?.let { timeout = it }
        }
        p.destroy()
        Verdict(readable, timeout)
    }.getOrDefault(Verdict(false, null))

    fun onDisconnected(ctx: Context, prefs: Prefs, name: String) {
        val app = ctx.applicationContext
        BatteryHistory.add(app, -1)
        prefs.lastSeenTime = System.currentTimeMillis()
        if (prefs.rememberPlace) capture(app) { loc ->
            if (loc != null) { prefs.lastSeenLat = loc.latitude; prefs.lastSeenLon = loc.longitude }
            EventLog.add(app, if (loc != null) "Saved where the glasses were last connected" else "Couldn't get a location for the last-seen place")
        }
        // Give a flaky link 20 s to come back, then decide.
        main.postDelayed({
            if (BoostService.outputs(app).any { it == name }) return@postDelayed
            val droppedAt = prefs.lastSeenTime
            Thread {
                // Prefer the live stream (works in the background); fall back to a one-off read.
                val v = if (LogWatch.readable()) Verdict(true, LogWatch.timeoutNear(droppedAt, TIMEOUTS)) else readVerdict(droppedAt)
                main.post {
                    EventLog.add(app, "Why they disconnected: " + when {
                        !v.readable -> "unknown (no log access — open the app and allow log access; alerting to be safe)"
                        v.timeout != null -> "signal lost / out of range (${v.timeout})"
                        else -> "switched off or disconnected normally"
                    })
                    if (!prefs.leftBehind) return@post
                    val lvl = prefs.lastBattery
                    if (v.readable && v.timeout == null) return@post
                    if (lvl in 0..10) { EventLog.add(app, "Left-behind alert skipped: battery was $lvl% (probably ran out)"); return@post }
                    val at = fmt.format(Date(prefs.lastSeenTime))
                    val actions = mutableListOf<Notification.Action>()
                    if (!prefs.lastSeenLat.isNaN()) actions += Notification.Action.Builder(null, "Open in Maps", mapsIntent(app, prefs)).build()
                    actions += Notification.Action.Builder(null, "Find glasses", PendingIntent.getForegroundService(app, 31,
                        Intent(app, BoostService::class.java).setAction(BoostService.ACTION_FIND), PendingIntent.FLAG_IMMUTABLE)).build()
                    Alerts.post(app, Alerts.ID_LEFT, "Did you leave your glasses behind?",
                        "They lost connection at $at${if (lvl >= 0) " with $lvl% battery" else ""}" +
                            (if (!v.readable) ". If you just turned them off, ignore this." else " (signal lost)."), actions)
                    prefs.leftAlertAt = System.currentTimeMillis()
                    prefs.leftAlertText = "They lost connection at $at" + (if (v.readable) " (signal lost)" else "") +
                        (if (lvl >= 0) " with $lvl% battery." else ".")
                    BoostService.listener?.invoke()
                    EventLog.add(app, "Left-behind alert shown")
                }
            }.start()
        }, 20_000)
    }

    fun onConnected(ctx: Context) {
        Alerts.cancel(ctx, Alerts.ID_LEFT)
        Prefs(ctx).leftAlertAt = 0L
    }

    fun mapsIntent(ctx: Context, prefs: Prefs): PendingIntent {
        val uri = Uri.parse("geo:${prefs.lastSeenLat},${prefs.lastSeenLon}?q=${prefs.lastSeenLat},${prefs.lastSeenLon}(Glasses last connected here)")
        return PendingIntent.getActivity(ctx, 30, Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
    }

    @SuppressLint("MissingPermission")
    private fun capture(ctx: Context, cb: (Location?) -> Unit) {
        if (!hasLocation(ctx)) { cb(null); return }
        val lm = ctx.getSystemService(LocationManager::class.java)
        fun lastKnown() = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        val providers = buildList { if (Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER); add(LocationManager.NETWORK_PROVIDER); add(LocationManager.GPS_PROVIDER) }
        val provider = providers.firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        if (provider == null || Build.VERSION.SDK_INT < 30) { cb(lastKnown()); return }
        var done = false
        val sig = CancellationSignal()
        runCatching {
            lm.getCurrentLocation(provider, sig, ctx.mainExecutor) { loc -> if (!done) { done = true; cb(loc ?: lastKnown()) } }
        }.onFailure { done = true; cb(lastKnown()) }
        main.postDelayed({ if (!done) { done = true; sig.cancel(); cb(lastKnown()) } }, 15_000)
    }
}

/** Evening reminder to charge the glasses if they're low. Inexact alarm (±10 min): no special permission needed. */
object ChargeReminder {
    private fun pi(ctx: Context) = PendingIntent.getBroadcast(ctx, 40, Intent(ctx, ReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun schedule(ctx: Context) {
        val prefs = Prefs(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.cancel(pi(ctx))
        if (!prefs.chargeReminder) return
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, prefs.chargeMinutes / 60); set(Calendar.MINUTE, prefs.chargeMinutes % 60)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 60_000) add(Calendar.DAY_OF_YEAR, 1)
        }
        am.setWindow(AlarmManager.RTC_WAKEUP, c.timeInMillis, 10 * 60_000L, pi(ctx))
    }

    fun fire(ctx: Context) {
        val prefs = Prefs(ctx)
        schedule(ctx) // tomorrow
        val lvl = prefs.lastBattery
        if (lvl in 0..29) {
            Alerts.post(ctx, Alerts.ID_CHARGE, "Charge your glasses", "Last battery report: $lvl%. Plug them in tonight so they're ready tomorrow.")
            EventLog.add(ctx, "Charge reminder shown ($lvl%)")
        } else EventLog.add(ctx, "Charge reminder skipped (${if (lvl < 0) "no battery report yet" else "$lvl% is enough"})")
    }

    fun timeLabel(minutes: Int): String {
        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, minutes / 60); set(Calendar.MINUTE, minutes % 60) }
        return SimpleDateFormat("h:mm a", Locale.US).format(c.time)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = ChargeReminder.fire(ctx)
}
