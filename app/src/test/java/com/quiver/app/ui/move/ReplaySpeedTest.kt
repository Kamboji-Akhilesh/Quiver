package com.quiver.app.ui.move

import com.quiver.app.move.Fix
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplaySpeedTest {
    /** Points ~20 m and 15 s apart, as a walk's track has them. */
    private fun walk(stopAt: Int = -1) = (0..10).map { i ->
        Fix(i * 15_000L + if (stopAt in 0 until i) 300_000L else 0L, 12.97 + i * 0.00018, 77.59, 5f)
    }

    @Test fun walkingPaceIsNotReadAsStops() {
        assertEquals(4.8, ReplayState(walk(), emptyList()).speedKmh(5f), 0.3)
    }

    @Test fun aLongStandstillIsStillCutShort() {
        // 20 m in over five minutes: counted as 2 s, so the speed around it is higher than walking.
        assertEquals(true, ReplayState(walk(stopAt = 5), emptyList()).speedKmh(5f) > 5.0)
    }
}
