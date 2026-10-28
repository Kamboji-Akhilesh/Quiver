package com.kamboji.quiver.move

import com.kamboji.quiver.move.data.MoveEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordsTest {
    private fun run(id: Long, day: Long, km: Double, minutes: Long, climb: Double = 0.0, bests: String = "-") = MoveEntity(
        id = id, type = MoveType.Run.name, startedAt = day * 86_400_000, endedAt = day * 86_400_000 + minutes * 60_000,
        distanceM = km * 1000, movingMs = minutes * 60_000, elevationGainM = climb, bests = bests,
    )

    @Test fun historyListsEachRecordWhenItFell() {
        val moves = listOf(
            run(1, 1, 5.0, 30, bests = "1000:330000:1"),
            run(2, 2, 3.0, 20, bests = "1000:340000:2"), // slower: not a record
            run(3, 3, 10.0, 55, climb = 40.0, bests = "1000:300000:3"),
        )
        val recs = Records.all(MoveType.Run, moves).associateBy { it.key }

        val k1 = recs.getValue("effort1000")
        assertEquals(listOf(3L, 1L), k1.history.map { it.move.id })
        assertEquals(300_000.0, k1.current.value, 0.0)

        assertEquals(listOf(3L, 1L), recs.getValue("LongestDistance").history.map { it.move.id })
        // 5.5 min/km (run 3) beats 6.0 (run 1); run 2 at 6:40 never was a record.
        assertEquals(listOf(3L, 1L), recs.getValue("BestPace").history.map { it.move.id })
        assertEquals(listOf(3L), recs.getValue("MostClimb").history.map { it.move.id })
        assertNull(recs["MostSteps"])
    }
}
