package com.kamboji.quiver.move

import com.kamboji.quiver.move.data.MoveEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GhostTest {
    // Due north from the equator: 0.001° of latitude ≈ 111 m.
    private fun fix(sec: Long, lat: Double) = Fix(sec * 1000, lat, 0.0, 5f)

    @Test fun gapAndPositionFollowTheBestAttempt() {
        // 0 → 111 m in 30 s, a 60 s stop, then 111 m more in 30 s.
        val track = listOf(fix(0, 0.0), fix(30, 0.001), fix(90, 0.001), fix(120, 0.002))
        val total = TrackMath.distanceM(track.first(), track.last())
        val half = total / 2
        val p = Ghost.profile(track, total, 60_000)!!
        // The stop isn't moving time: halfway took 30 s of moving time.
        assertEquals(30_000L, Ghost.msAt(p, half))
        // At 111 m after 25 s you're 5 s ahead; after 40 s, 10 s behind.
        assertEquals(5_000L, Ghost.gapMs(p, half, 25_000))
        assertEquals(-10_000L, Ghost.gapMs(p, half, 40_000))
        assertNull(Ghost.gapMs(p, 300.0, 70_000))
        assertEquals(0.0015, Ghost.positionAt(p, 45_000).first, 1e-9)
        assertEquals(0.002, Ghost.positionAt(p, 99_000).first, 1e-9)
    }

    private fun move(id: Long, preview: String, km: Double, min: Long, type: MoveType = MoveType.Run) = MoveEntity(
        id = id, type = type.name, startedAt = id, endedAt = id + 1, distanceM = km * 1000, movingMs = min * 60_000, preview = preview,
    )

    @Test fun attemptsFollowTheRouteAndAreFastestFirst() {
        val path = (0..10).map { it * 0.0009 to 0.0 } // ~1 km north
        val same = (0..20).joinToString(";") { "%.6f,0.000100".format(java.util.Locale.ROOT, it * 0.00045) } // 11 m east of it
        val elsewhere = (0..20).joinToString(";") { "%.6f,0.010000".format(java.util.Locale.ROOT, it * 0.00045) }
        val slow = move(1, same, 1.0, 7)
        val fast = move(2, same, 1.02, 5)
        assertTrue(Routes.matches(path, 1000.0, MoveType.Run, slow))
        assertFalse(Routes.matches(path, 1000.0, MoveType.Run, move(3, elsewhere, 1.0, 5)))
        assertFalse(Routes.matches(path, 1000.0, MoveType.Run, move(4, same, 1.6, 9))) // much longer
        assertFalse(Routes.matches(path, 1000.0, MoveType.Run, move(5, same, 1.0, 9, MoveType.Ride)))
        assertEquals(listOf(2L, 1L), Routes.attempts(path, 1000.0, MoveType.Run, listOf(slow, fast)).map { it.id })
    }

    @Test fun raceEndsAtTheFinishEvenWhenGpsCutCorners() {
        val path = (0..10).map { it * 0.0009 to 0.0 }
        assertTrue(Routes.finished(path, 1000.0, 1001.0, null))
        assertTrue(Routes.finished(path, 1000.0, 900.0, Fix(0, 0.0090, 0.0001, 5f))) // 11 m from the end
        assertFalse(Routes.finished(path, 1000.0, 900.0, Fix(0, 0.0080, 0.0, 5f))) // still 100 m to go
        assertFalse(Routes.finished(path, 1000.0, 500.0, Fix(0, 0.0090, 0.0, 5f))) // a shortcut straight to the end
    }

    @Test fun aRaceIsTimedToTheRoutesEnd() {
        val raced = move(1, "", 0.6, 3).copy(routeMs = 100_000)
        assertEquals(100_000L, Routes.timeOn(550.0, raced))
        // Only followed it: cut to the route's share of the distance.
        assertEquals(165_000L, Routes.timeOn(550.0, move(2, "", 0.6, 3)))
        assertEquals(120_000L, Routes.timeOn(550.0, move(3, "", 0.5, 2)))
    }
}
