package dev.bws.glassesboost

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Samples the phone's own microphone for 1.5 s every 45 s (only while the glasses are connected and no call is on)
 * and flips Normal <-> Loud with hysteresis. Levels are a rough "dB" (dBFS + 100), good enough for a threshold.
 */
class AutoLoud(private val ctx: Context, private val prefs: Prefs, private val onChange: () -> Unit) {
    companion object {
        @Volatile var lastDb: Int = -1; private set
        fun permitted(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    private val thread = HandlerThread("autoloud").apply { start() }
    private val bg = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private var loud = 0; private var quiet = 0
    private val tick = object : Runnable { override fun run() { check(); bg.postDelayed(this, 45_000) } }

    fun start() { bg.removeCallbacks(tick); bg.postDelayed(tick, 5_000) }
    fun stop() { bg.removeCallbacks(tick); thread.quitSafely() }

    private fun glassesOn() = BoostService.outputs(ctx).any { prefs.glassesName.isBlank() || it.contains(prefs.glassesName, true) }

    private fun check() {
        if (!prefs.autoLoud || !prefs.serviceOn || !permitted(ctx) || !glassesOn()) return
        if (BoostService.instance?.micReady != true) return
        if (ctx.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) return
        val db = sample() ?: return
        lastDb = db
        val th = prefs.autoLoudThreshold
        when {
            db >= th -> { loud++; quiet = 0 }
            db < th - 6 -> { quiet++; loud = 0 }
            else -> { loud = 0; quiet = 0 }
        }
        main.post {
            if (loud >= 2 && prefs.mode == Mode.NORMAL) {
                prefs.mode = Mode.LOUD; prefs.autoSwitched = true
                EventLog.add(ctx, "Auto Loud: noisy (~$db dB) → Loud"); onChange()
            } else if (quiet >= 3 && prefs.autoSwitched && prefs.mode == Mode.LOUD) {
                prefs.mode = Mode.NORMAL; prefs.autoSwitched = false
                EventLog.add(ctx, "Auto Loud: quiet again (~$db dB) → Normal"); onChange()
            } else BoostService.listener?.invoke()
        }
    }

    @SuppressLint("MissingPermission")
    private fun sample(): Int? = runCatching {
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, rate))
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        val buf = ShortArray(rate * 3 / 2)
        rec.startRecording()
        var n = 0
        while (n < buf.size) { val r = rec.read(buf, n, buf.size - n); if (r <= 0) break; n += r }
        rec.stop(); rec.release()
        if (n < rate / 2) return null
        var sum = 0.0
        for (i in rate / 10 until n) sum += buf[i].toDouble() * buf[i] // skip the first 100 ms (mic settling)
        val rms = sqrt(sum / (n - rate / 10))
        if (rms < 1) return null // silenced (another app is recording)
        (20 * log10(rms / 32768.0) + 100).toInt()
    }.getOrNull()
}
