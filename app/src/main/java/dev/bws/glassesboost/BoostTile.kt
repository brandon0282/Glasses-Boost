package dev.bws.glassesboost

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile: tap to cycle Normal -> Loud -> Max -> Custom -> Bypass. */
class BoostTile : TileService() {
    companion object {
        fun refresh(ctx: Context) = runCatching {
            requestListeningState(ctx, ComponentName(ctx, BoostTile::class.java))
        }
    }

    override fun onStartListening() = update()

    override fun onClick() {
        val prefs = Prefs(this)
        if (!prefs.serviceOn || BoostService.instance == null) {
            prefs.serviceOn = true
            try { BoostService.start(this, BoostService.ACTION_SOUND_ON) } catch (t: Throwable) { openApp(); return }
        } else {
            BoostService.start(this, BoostService.ACTION_NEXT)
        }
        update()
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }

    private fun update() {
        val t = qsTile ?: return
        val prefs = Prefs(this)
        val on = prefs.serviceOn && BoostService.instance != null
        t.state = if (on && prefs.mode != Mode.BYPASS) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "Glasses Boost"
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = if (on) prefs.mode.label else "Off"
        t.updateTile()
    }
}
