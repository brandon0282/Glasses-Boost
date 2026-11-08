package dev.bws.glassesboost

import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.DynamicsProcessing.Config
import android.media.audiofx.DynamicsProcessing.Eq
import android.media.audiofx.DynamicsProcessing.EqBand
import android.media.audiofx.DynamicsProcessing.Limiter
import android.media.audiofx.DynamicsProcessing.Mbc
import android.media.audiofx.DynamicsProcessing.MbcBand

/**
 * Android's built-in DynamicsProcessing effect on audio session 0 (the global output mix), the same
 * approach system-wide EQ apps use. Chain: input gain (boost) -> 14-band EQ -> compressor -> limiter.
 */
class Engine {
    private var dp: DynamicsProcessing? = null
    var lastError: String? = null; private set
    val active get() = dp != null

    fun apply(s: Sound): Boolean = try {
        val d = dp ?: create().also { dp = it }
        val bands = s.bandGains()
        val eq = Eq(true, true, bands.size)
        bands.forEachIndexed { i, g -> eq.setBand(i, EqBand(true, Sound.CUTOFFS[i], g)) }
        d.setPreEqAllChannelsTo(eq)
        val mbc = Mbc(true, s.squeeze > 0f, 1)
        mbc.setBand(0, MbcBand(true, 20000f, 5f, 120f, s.compRatio, s.compThreshold, 6f, -90f, 1f, 0f, s.compMakeup))
        d.setMbcAllChannelsTo(mbc)
        // Brickwall-ish limiter just under full scale: lets the boost go up without crackling.
        d.setLimiterAllChannelsTo(Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f))
        d.setInputGainAllChannelsTo(s.boost)
        d.enabled = true
        lastError = null
        true
    } catch (t: Throwable) {
        lastError = "${t.javaClass.simpleName}: ${t.message}"
        release()
        false
    }

    private fun create(): DynamicsProcessing {
        val cfg = Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
            true, Sound.CUTOFFS.size,   // pre-EQ
            true, 1,                    // compressor
            false, 0,                   // post-EQ
            true,                       // limiter
        ).setPreferredFrameDuration(10f).build()
        return DynamicsProcessing(Int.MAX_VALUE, 0, cfg)
    }

    fun release() {
        runCatching { dp?.enabled = false }
        runCatching { dp?.release() }
        dp = null
    }
}
