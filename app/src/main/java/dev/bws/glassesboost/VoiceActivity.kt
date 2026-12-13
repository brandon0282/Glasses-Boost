package dev.bws.glassesboost

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle

/**
 * Receives the glasses' long press (Bluetooth "voice assistant" request = VOICE_COMMAND).
 * Music playing + setting on -> say the battery level. Otherwise hand the press to the app that had it
 * before (onbrandAUTO -> Samantha), so nothing else changes.
 */
class VoiceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val music = getSystemService(AudioManager::class.java).isMusicActive
        if (music && prefs.longPressBattery) {
            EventLog.add(this, "Long press during music → saying battery")
            cancelVoiceRecognition()
            (BoostService.instance?.battery ?: Battery(applicationContext, prefs) {}).sayNow()
        } else {
            val target = Handoff.target(this)
            if (target != null) {
                EventLog.add(this, "Long press → passed to ${Handoff.label(this, target)}")
                runCatching {
                    startActivity(Intent(Intent.ACTION_VOICE_COMMAND).setComponent(target)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { EventLog.add(this, "Long press: couldn't open ${target.packageName}: ${it.message}") }
            } else EventLog.add(this, "Long press: no other app to pass it to")
        }
        finish()
    }

    /** The glasses asked for voice recognition; tell them it's over so the phone doesn't switch to call audio. */
    @SuppressLint("MissingPermission")
    private fun cancelVoiceRecognition() {
        if (!Battery.permitted(this)) return
        val adapter = getSystemService(BluetoothManager::class.java).adapter ?: return
        val app = applicationContext
        adapter.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                val hs = proxy as BluetoothHeadset
                runCatching { hs.connectedDevices.forEach { hs.stopVoiceRecognition(it) } }
                adapter.closeProfileProxy(BluetoothProfile.HEADSET, proxy)
            }
            override fun onServiceDisconnected(profile: Int) {}
        }, BluetoothProfile.HEADSET)
    }
}

/** Which other app gets the long press when we don't use it. */
object Handoff {
    fun candidates(a: Activity): List<ComponentName> =
        a.packageManager.queryIntentActivities(Intent(Intent.ACTION_VOICE_COMMAND), 0)
            .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
            .filter { it.packageName != a.packageName }

    fun target(a: Activity): ComponentName? {
        val list = candidates(a)
        val saved = Prefs(a).handoff
        return list.firstOrNull { it.flattenToString() == saved }
            ?: list.firstOrNull { it.packageName.contains("onbrandauto") }
            ?: list.firstOrNull { it.packageName.contains("macrodroid") }
            ?: list.firstOrNull()
    }

    fun label(a: Activity, c: ComponentName): String = runCatching {
        a.packageManager.getApplicationLabel(a.packageManager.getApplicationInfo(c.packageName, 0)).toString()
    }.getOrDefault(c.packageName)
}
