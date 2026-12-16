package dev.bws.glassesboost

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/**
 * "Your glasses are still on": a reminder when the glasses have been connected but unused (nothing playing, no call,
 * no button press) for a while. Android doesn't let a normal app disconnect them or switch them off, so the reminder
 * offers Bluetooth settings (one tap to disconnect), Keep on, or Remind in 1 hour.
 */
object IdleWatch {
    const val ID = 22
    val OPTIONS = listOf(30, 60, 120, 180)
    private const val TICK_MS = 60_000L
    private const val SNOOZE_MS = 60 * 60_000L

    private val main = Handler(Looper.getMainLooper())
    @Volatile var lastUsed = 0L; private set
    @Volatile var alerted = false; private set
    private var snoozeUntil = 0L
    private var scheduledFor = 0L
    private var app: Context? = null

    fun label(min: Int) = if (min < 60) "$min min" else if (min % 60 == 0) "${min / 60} h" else "${min / 60} h ${min % 60} min"

    fun connected(ctx: Context): Boolean {
        val want = Prefs(ctx).glassesName.trim()
        return BoostService.outputs(ctx).any { want.isEmpty() || it.contains(want, ignoreCase = true) }
    }

    private fun inUse(ctx: Context): Boolean {
        val am = ctx.getSystemService(AudioManager::class.java)
        return am.isMusicActive || am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION || Finder.running
    }

    /** When the reminder will fire (wall clock), or 0 if it won't. */
    fun dueAt(ctx: Context): Long {
        val prefs = Prefs(ctx)
        if (!prefs.idleReminder || lastUsed == 0L || alerted) return 0L
        return maxOf(lastUsed + prefs.idleMinutes * 60_000L, snoozeUntil)
    }

    private val tick = object : Runnable {
        override fun run() { app?.let { check(it) }; main.postDelayed(this, TICK_MS) }
    }

    fun start(ctx: Context) {
        app = ctx.applicationContext
        if (connected(ctx) && lastUsed == 0L) lastUsed = System.currentTimeMillis()
        main.removeCallbacks(tick); main.post(tick)
    }

    fun stop(ctx: Context) {
        main.removeCallbacks(tick); cancelAlarm(ctx); app = null
    }

    fun onConnected(ctx: Context) {
        lastUsed = System.currentTimeMillis(); snoozeUntil = 0L
        if (alerted) { alerted = false; Alerts.cancel(ctx, ID) }
        check(ctx)
    }

    fun onDisconnected(ctx: Context) {
        lastUsed = 0L; snoozeUntil = 0L; alerted = false
        Alerts.cancel(ctx, ID); cancelAlarm(ctx)
    }

    /** A glasses button press counts as use. */
    fun touch(ctx: Context) {
        if (lastUsed == 0L) return
        lastUsed = System.currentTimeMillis(); snoozeUntil = 0L
        if (alerted) { alerted = false; Alerts.cancel(ctx, ID); EventLog.add(ctx, "Unused-glasses reminder cleared: they're in use again") }
    }

    /** Called every minute while the service runs, and by the backup alarm (the phone may be asleep). */
    fun check(ctx: Context) {
        val prefs = Prefs(ctx)
        if (!prefs.idleReminder) { if (alerted) Alerts.cancel(ctx, ID); cancelAlarm(ctx); return }
        if (!connected(ctx)) return
        if (lastUsed == 0L) lastUsed = System.currentTimeMillis()
        if (inUse(ctx)) { touch(ctx); return }
        if (alerted) return
        val due = dueAt(ctx)
        if (System.currentTimeMillis() >= due) remind(ctx, prefs) else schedule(ctx, due)
    }

    fun settingsChanged(ctx: Context) {
        scheduledFor = 0L
        if (!Prefs(ctx).idleReminder) { alerted = false; snoozeUntil = 0L }
        check(ctx)
    }

    private fun remind(ctx: Context, prefs: Prefs) {
        alerted = true; cancelAlarm(ctx)
        val mins = ((System.currentTimeMillis() - lastUsed) / 60_000).toInt()
        val lvl = prefs.lastBattery
        fun svc(action: String, req: Int) = PendingIntent.getService(ctx, req,
            Intent(ctx, BoostService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        val bt = PendingIntent.getActivity(ctx, 50, Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        Alerts.post(ctx, ID, "Your glasses are still on",
            "Connected but not used for ${label(mins)}" + (if (lvl >= 0) " ($lvl% battery)." else ".") +
                " Hold their power button to switch them off, or tap Disconnect to open Bluetooth settings.",
            listOf(
                Notification.Action.Builder(null, "Disconnect", bt).build(),
                Notification.Action.Builder(null, "Keep on", svc(BoostService.ACTION_IDLE_KEEP, 51)).build(),
                Notification.Action.Builder(null, "Remind in 1 hour", svc(BoostService.ACTION_IDLE_SNOOZE, 52)).build(),
            ))
        EventLog.add(ctx, "Unused-glasses reminder shown (idle ${label(mins)})")
    }

    fun keepOn(ctx: Context) {
        Alerts.cancel(ctx, ID) // stays quiet until they're used again
        EventLog.add(ctx, "Unused-glasses reminder: keep on (quiet until they're used again)")
    }

    fun snooze(ctx: Context) {
        alerted = false; snoozeUntil = System.currentTimeMillis() + SNOOZE_MS
        Alerts.cancel(ctx, ID); scheduledFor = 0L
        EventLog.add(ctx, "Unused-glasses reminder: remind again in 1 hour")
        check(ctx)
    }

    private fun pi(ctx: Context) = PendingIntent.getBroadcast(ctx, 53, Intent(ctx, IdleReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Backup in case the phone is asleep when it's due (inexact, no special permission). */
    private fun schedule(ctx: Context, at: Long) {
        if (at == scheduledFor) return
        scheduledFor = at
        ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at + 5_000, pi(ctx))
    }

    private fun cancelAlarm(ctx: Context) {
        scheduledFor = 0L
        ctx.getSystemService(AlarmManager::class.java).cancel(pi(ctx))
    }
}

class IdleReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (BoostService.instance != null) IdleWatch.check(ctx)
    }
}
