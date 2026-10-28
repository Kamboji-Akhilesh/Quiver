package com.kamboji.quiver.move

import com.kamboji.quiver.move.data.MoveEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class WeekReportTest {
    private val day = 86_400_000L
    private fun run(id: Long, d: Long, km: Double, minutes: Long, climb: Double = 0.0, bests: String = "-") = MoveEntity(
        id = id, type = MoveType.Run.name, startedAt = d * day, endedAt = d * day + minutes * 60_000,
        distanceM = km * 1000, movingMs = minutes * 60_000, elevationGainM = climb, bests = bests,
    )

    @Test fun comparesWithLastWeekAndCountsBrokenRecords() {
        val moves = listOf(
            run(1, 1, 5.0, 30, bests = "1000:330000:1"),
            run(2, 3, 3.0, 20, bests = "1000:340000:2"),
            run(3, 8, 10.0, 55, climb = 40.0, bests = "1000:300000:3"),
            run(4, 8, 2.0, 15), // same day: one active day
        )
        val r = WeekReport.of(moves, 7 * day, 0, 14 * day, mapOf(3L to 1200.0, 4L to 0.0), ZoneOffset.UTC)
        assertEquals(WeekReport.Totals(2, 12_000.0, 70 * 60_000, 40.0, 1), r.week)
        assertEquals(WeekReport.Totals(2, 8_000.0, 50 * 60_000, 0.0, 2), r.previous)
        // Fastest 1 km, best pace, longest distance and longest time fell; the first-ever climb record doesn't count.
        assertEquals(4, r.records)
        assertEquals(1200.0, r.newGroundM!!, 0.0)
        assertEquals(50, WeekReport.change(12.0, 8.0))
        assertNull(WeekReport.change(3.0, 0.0))
    }
}
