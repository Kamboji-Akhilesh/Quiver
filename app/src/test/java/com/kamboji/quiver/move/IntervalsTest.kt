package com.kamboji.quiver.move

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalsTest {
    @Test fun distanceRepsWithTimedRests() {
        val s = Intervals.Session(Intervals.Plan(2, workM = 400, restS = 90))
        assertEquals(Intervals.Cue.Work(1, 2), s.update(100.0, 10_000)) // starts wherever the recording is
        assertNull(s.update(400.0, 70_000))
        assertEquals(Intervals.Cue.Rest(1, Intervals.Lap(80_000, 401.0), 90), s.update(501.0, 90_000))
        // Standing still: the rest still ends on time.
        assertNull(s.update(505.0, 170_000))
        assertEquals(Intervals.Cue.Work(2, 2), s.update(505.0, 180_000))
        assertEquals(200.0, s.status(705.0, 220_000).leftM!!, 0.0)
        val done = s.update(905.0, 260_000) as Intervals.Cue.Done
        assertEquals(listOf(80_000L, 80_000L), done.laps.map { it.ms })
        assertTrue(s.done)
        assertNull(s.update(1000.0, 300_000))
    }

    @Test fun planRoundTrips() {
        Intervals.presets.forEach { assertEquals(it, Intervals.decode(it.encode())) }
        val laps = listOf(Intervals.Lap(61_000, 400.5), Intervals.Lap(59_000, 398.0))
        assertEquals(laps, Intervals.decodeLaps(Intervals.encodeLaps(laps)))
    }
}
