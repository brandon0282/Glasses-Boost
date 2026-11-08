package dev.bws.glassesboost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundTest {
    @Test fun normalMatchesMacCurveAtCenters() {
        val s = Sound.NORMAL
        assertEquals(5f, s.gainAt(1000f), 1.5f)        // mid bell
        assertTrue(s.gainAt(3200f) > 4f)               // presence
        assertTrue(s.gainAt(40f) < -15f)               // bass cut
    }
    @Test fun bandsAreFiniteAndOrdered() {
        for (s in listOf(Sound.NORMAL, Sound.LOUD, Sound.MAX)) {
            val g = s.bandGains()
            assertEquals(Sound.CUTOFFS.size, g.size)
            g.forEach { assertTrue(it.isFinite() && it > -31f && it < 20f) }
        }
        for (i in 1 until Sound.CUTOFFS.size) assertTrue(Sound.CUTOFFS[i] > Sound.CUTOFFS[i - 1])
    }
    @Test fun maxIsLouderThanNormal() {
        assertTrue(Sound.MAX.boost > Sound.LOUD.boost && Sound.LOUD.boost > Sound.NORMAL.boost)
        assertTrue(Sound.MAX.compRatio > Sound.NORMAL.compRatio)
    }
}
