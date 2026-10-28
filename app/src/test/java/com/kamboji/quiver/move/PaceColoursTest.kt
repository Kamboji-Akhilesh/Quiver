package com.kamboji.quiver.move

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaceColoursTest {
    @Test fun slowPartIsCoolFastPartIsWarm() {
        // 50 fixes at 2 m/s, then 50 at 5 m/s, northwards every second.
        val fixes = mutableListOf(Fix(0, 12.0, 77.0, 3f, null, null))
        repeat(100) { i ->
            val speed = if (i < 50) 2.0 else 5.0
            val last = fixes.last()
            fixes += Fix(last.t + 1_000, last.lat + speed / 111_195.0, 77.0, 3f, null, null)
        }
        val levels = PaceColours.levels(fixes)
        assertTrue(levels.first() < levels.last()) // slow start, fast finish
        assertEquals(PaceColours.SLOW, PaceColours.colour(0.0))
        assertEquals(PaceColours.MID, PaceColours.colour(0.5))
        assertEquals(PaceColours.FAST, PaceColours.colour(1.0))
        assertEquals(100, levels.size)
        assertEquals(0.0, levels[10], 1e-6)
        assertEquals(1.0, levels[90], 1e-6)
    }

    @Test fun profileFollowsSpeedAndSkipsPauses() {
        // 300 m at 2 m/s, a 5-minute stop, then 300 m at 4 m/s.
        val fixes = mutableListOf(Fix(0, 12.0, 77.0, 3f, null, null))
        fun go(speed: Double, seconds: Int) = repeat(seconds) {
            val last = fixes.last()
            fixes += Fix(last.t + 1_000, last.lat + speed / 111_195.0, 77.0, 3f, null, null)
        }
        go(2.0, 150)
        fixes += fixes.last().copy(t = fixes.last().t + 300_000)
        go(4.0, 75)
        val p = PaceColours.profile(fixes, 50.0)
        assertEquals(2.0, p.first { it.first > 100 }.second, 0.05)
        assertEquals(4.0, p.last().second, 0.05)
        assertTrue(p.all { it.second > 1.5 }) // the stop never reads as a crawl
    }
}
