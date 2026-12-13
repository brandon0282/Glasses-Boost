package dev.bws.glassesboost

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/** Offline phone voice. Starts on demand, shuts down a while after the last line so it doesn't hold the TTS engine. */
class Speaker(private val ctx: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private val queue = ArrayList<String>()
    private val idle = Runnable { shutdown() }

    fun say(text: String) = main.post {
        main.removeCallbacks(idle)
        queue += text
        if (tts == null) {
            tts = TextToSpeech(ctx.applicationContext) { status ->
                main.post {
                    ready = status == TextToSpeech.SUCCESS
                    if (ready) flush() else shutdown()
                }
            }.apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { main.removeCallbacks(idle); main.postDelayed(idle, 30_000) }
                    @Deprecated("Deprecated in Java") override fun onError(id: String?) {}
                })
            }
        } else if (ready) flush()
    }

    private fun flush() {
        val t = tts ?: return
        for (line in queue) t.speak(line, TextToSpeech.QUEUE_ADD, null, "b${System.nanoTime()}")
        queue.clear()
        main.postDelayed(idle, 60_000)
    }

    fun shutdown() {
        main.removeCallbacks(idle)
        runCatching { tts?.shutdown() }
        tts = null; ready = false
    }
}
