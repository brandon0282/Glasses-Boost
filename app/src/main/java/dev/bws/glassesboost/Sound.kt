package dev.bws.glassesboost

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One sound setting. Same knobs as the Mac playback tuner (presets/playback.json), plus boost + compression. */
data class Sound(
    val hp: Float,      // bass cut below this (Hz) — tiny speakers waste loudness on bass they can't play
    val bass: Float,    // dB around 250 Hz
    val mid: Float,     // dB around 1 kHz (voices, body)
    val pres: Float,    // dB around 3.2 kHz (clarity, cuts through noise)
    val treble: Float,  // dB shelf above ~7 kHz
    val boost: Float,   // dB of input gain (the limiter keeps peaks safe)
    val squeeze: Float, // 0..100 compression: brings quiet parts up so it sounds louder
) {
    companion object {
        /** Exact Mac-measured curve (presets/playback.json) with light compression. */
        val NORMAL = Sound(120f, 3f, 5f, 5f, 6f, 4.5f, 20f)
        val LOUD = Sound(200f, 0f, 5f, 7f, 5f, 9f, 55f)
        val MAX = Sound(300f, -3f, 6f, 8f, 4f, 14f, 85f)

        /** Upper edge of each pre-EQ band (DynamicsProcessing bands are "gain up to this frequency"). */
        val CUTOFFS = floatArrayOf(60f, 100f, 160f, 250f, 400f, 630f, 1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 16000f, 20000f)

        private fun log2(x: Float) = (ln(x.toDouble()) / ln(2.0)).toFloat()
        private fun bell(f: Float, f0: Float, g: Float, sigmaOct: Float = 0.7f): Float {
            val o = log2(f / f0); return g * exp(-(o * o) / (2 * sigmaOct * sigmaOct))
        }
    }

    /** The gain (dB) at frequency f. */
    fun gainAt(f: Float): Float {
        var g = 0f
        if (f < hp) g -= min(30f, 18f * log2(hp / f)) // ~18 dB/octave below the cut
        g += bell(f, 250f, bass) + bell(f, 1000f, mid) + bell(f, 3200f, pres)
        g += treble / (1f + exp(-3f * log2(f / 7300f)))   // smooth shelf
        return g
    }

    /** One gain per band, measured at the band's geometric center. */
    fun bandGains(): FloatArray = FloatArray(CUTOFFS.size) { i ->
        val lo = if (i == 0) 30f else CUTOFFS[i - 1]
        gainAt(sqrt(lo * CUTOFFS[i]))
    }

    // Compressor numbers derived from the 0..100 squeeze knob.
    val compThreshold get() = -6f - 24f * (squeeze / 100f)
    val compRatio get() = 1f + 7f * (squeeze / 100f)
    val compMakeup get() = max(0f, -compThreshold * (1f - 1f / compRatio) * 0.5f)
}

enum class Mode(val label: String) { NORMAL("Normal"), LOUD("Loud"), MAX("Max"), CUSTOM("Custom"), BYPASS("Bypass") }
