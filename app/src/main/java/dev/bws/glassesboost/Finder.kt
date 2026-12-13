package dev.bws.glassesboost

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * "Find my glasses": 10 loud warbling beeps played only on the glasses, with media volume pushed to max
 * for the duration and restored afterwards. Needs the glasses on and connected (they must be in Bluetooth range).
 */
object Finder {
    private const val RATE = 48000
    private const val BEEPS = 10
    private const val BEEP_MS = 400
    private const val GAP_MS = 250
    private const val LEAD_MS = 400 // silence first, so a sleepy Bluetooth link doesn't swallow beep 1

    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private var restore: (() -> Unit)? = null
    var listener: (() -> Unit)? = null
    val running get() = track != null

    private fun glasses(ctx: Context): AudioDeviceInfo? {
        val want = Prefs(ctx).glassesName.trim()
        return ctx.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
            .firstOrNull { want.isEmpty() || it.productName.toString().contains(want, ignoreCase = true) }
    }

    /** A warble (alternating 2.2 kHz / 3.1 kHz every 50 ms) is easier to locate by ear than a steady tone. */
    private fun pcm(): ShortArray {
        val beep = RATE * BEEP_MS / 1000
        val gap = RATE * GAP_MS / 1000
        val lead = RATE * LEAD_MS / 1000
        val out = ShortArray(lead + BEEPS * (beep + gap))
        val fade = RATE * 6 / 1000
        var phase = 0.0
        for (b in 0 until BEEPS) {
            val start = lead + b * (beep + gap)
            for (i in 0 until beep) {
                val f = if ((i / (RATE / 20)) % 2 == 0) 2200.0 else 3100.0
                phase += 2 * PI * f / RATE
                val env = min(1.0, min(i, beep - 1 - i).toDouble() / fade)
                // Slightly squared-off sine: more energy (louder) without the harshness of a full square wave.
                val s = sin(phase).let { it * 1.4 }.coerceIn(-1.0, 1.0)
                out[start + i] = (s * env * 0.95 * Short.MAX_VALUE).toInt().toShort()
            }
        }
        return out
    }

    /** Returns a line to show on screen. */
    fun start(ctx: Context): String {
        if (running) { stop(); return "Stopped." }
        val app = ctx.applicationContext
        val dev = glasses(app) ?: return EventLog.add(app, "Find my glasses: not connected, no beeps").let { "Glasses aren't connected. They must be turned on and within Bluetooth range (about 30 ft)." }
        val am = app.getSystemService(AudioManager::class.java)

        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attrs).build()
        am.requestAudioFocus(focus) // pauses music so the beeps are clear

        val oldVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0) }

        val data = pcm()
        val t = AudioTrack.Builder().setAudioAttributes(attrs)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(data.size * 2).build()
        t.write(data, 0, data.size)
        t.setPreferredDevice(dev)
        track = t
        restore = {
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, oldVol, 0) }
            am.abandonAudioFocusRequest(focus)
        }
        t.play()
        EventLog.add(app, "Find my glasses: beeping on ${dev.productName}")
        main.postDelayed(::stop, data.size * 1000L / RATE + 600)
        listener?.invoke()
        return "Beeping on ${dev.productName}. Listen for it… (tap again to stop)"
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
        restore?.invoke(); restore = null
        listener?.invoke()
    }
}
