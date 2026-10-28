package com.kamboji.quiver.move

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewGroundTest {
    /** A straight line northwards from [lat0], one fix every 10 m, nudged [offsetM] east. */
    private fun line(lat0: Double, metres: Int, offsetM: Double = 0.0) = (0..metres / 10).map { i ->
        Fix(i * 3_000L, lat0 + i * 10 / 111_320.0, 77.0 + offsetM / (111_320.0 * Math.cos(Math.toRadians(lat0))), 5f)
    }

    @Test fun sameRoadAgainIsNotNewEvenWithGpsWander() {
        val first = line(12.0, 1_000)
        val again = line(12.0, 1_000, offsetM = 12.0)
        val ground = NewGround.perActivity(listOf(1L to first, 2L to again))
        assertEquals(1_000.0, ground.getValue(1), 20.0) // the first is all new
        assertTrue(ground.getValue(2) < 30) // the repeat isn't
    }

    @Test fun extendingTheRouteCountsOnlyTheNewPart() {
        val first = line(12.0, 1_000)
        val longer = line(12.0, 1_500)
        val ground = NewGround.perActivity(listOf(1L to first, 2L to longer))
        assertEquals(500.0, ground.getValue(2), 60.0)
    }
}
