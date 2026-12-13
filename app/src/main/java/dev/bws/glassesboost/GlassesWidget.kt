package dev.bws.glassesboost

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Home-screen widget: battery, preset, and Say / Find / next-preset buttons. */
class GlassesWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = refresh(ctx)

    companion object {
        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = runCatching { mgr.getAppWidgetIds(ComponentName(ctx, GlassesWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            val prefs = Prefs(ctx)
            val connected = BoostService.outputs(ctx).any { prefs.glassesName.isBlank() || it.contains(prefs.glassesName.trim(), true) }
            val lvl = prefs.lastBattery
            fun svc(action: String, req: Int) = PendingIntent.getForegroundService(ctx, 100 + req,
                Intent(ctx, BoostService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
            val v = RemoteViews(ctx.packageName, R.layout.widget).apply {
                setTextViewText(R.id.w_battery, if (lvl >= 0) "$lvl%" else "—")
                setTextViewText(R.id.w_state, when {
                    !connected -> "Glasses not connected"
                    !prefs.serviceOn || BoostService.instance == null -> "Connected · Boost off"
                    else -> "Connected · ${prefs.mode.label}"
                })
                setTextViewText(R.id.w_preset, if (prefs.serviceOn) "${prefs.mode.label} ▸" else "Boost off")
                setOnClickPendingIntent(R.id.w_say, svc(BoostService.ACTION_SAY, 1))
                setOnClickPendingIntent(R.id.w_find, svc(BoostService.ACTION_FIND, 2))
                setOnClickPendingIntent(R.id.w_preset, svc(BoostService.ACTION_NEXT, 3))
                setOnClickPendingIntent(R.id.w_top, PendingIntent.getActivity(ctx, 104, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            }
            mgr.updateAppWidget(ids, v)
        }
    }
}
