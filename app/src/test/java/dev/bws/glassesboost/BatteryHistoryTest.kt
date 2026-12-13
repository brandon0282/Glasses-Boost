package dev.bws.glassesboost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryHistoryTest {
    private val h = 3_600_000L
    private fun p(hours: Double, l: Int) = BatteryHistory.Point((hours * h).toLong(), l)

    @Test fun drainFromOneSession() {
        val r = BatteryHistory.drainPerHour(listOf(p(0.0, 100), p(1.0, 90), p(2.0, 80), p(3.0, 70)))!!
        assertEquals(10.0, r, 0.01)
    }
    @Test fun offTimeIsNotCounted() {
        // 100 -> 90 in 1 h, off for 10 h (-1 marker), back on at 90 -> 80 in 1 h
        val r = BatteryHistory.drainPerHour(listOf(p(0.0, 100), p(1.0, 90), p(1.1, -1), p(11.0, 90), p(12.0, 80)))!!
        assertEquals(10.0, r, 0.01)
    }
    @Test fun notEnoughData() = assertNull(BatteryHistory.drainPerHour(listOf(p(0.0, 100), p(0.2, 90))))
}
