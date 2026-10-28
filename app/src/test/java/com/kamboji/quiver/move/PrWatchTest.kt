package com.kamboji.quiver.move

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrWatchTest {
    private val fiveK = mapOf(5_000 to 30 * 60_000L) // 30:00

    @Test fun quietUntilTheLastQuarter() {
        assertTrue(PrWatch.check(3_000.0, 15 * 60_000L, fiveK, null, emptySet()).isEmpty())
    }

    @Test fun onTrackWhenTheProjectionBeatsTheRecord() {
        // 4 km in 22:00 projects to 27:30, 2:30 ahead.
        val a = PrWatch.check(4_000.0, 22 * 60_000L, fiveK, null, emptySet()).single()
        assertEquals(PrWatch.Alert.OnTrack(5_000, 150_000), a)
    }

    @Test fun inReachWhenJustBehind() {
        // 4 km in 24:30 projects to 30:37, 37 s behind (2% of the record).
        val a = PrWatch.check(4_000.0, 24 * 60_000L + 30_000, fiveK, null, emptySet()).single()
        assertEquals(PrWatch.Alert.InReach(5_000, 37_500), a)
        // Well behind: nothing.
        assertTrue(PrWatch.check(4_000.0, 28 * 60_000L, fiveK, null, emptySet()).isEmpty())
    }

    @Test fun eachAlertOnce() {
        assertTrue(PrWatch.check(4_000.0, 22 * 60_000L, fiveK, null, setOf("on5000")).isEmpty())
    }

    @Test fun longestDistance() {
        assertEquals(PrWatch.Alert.NearLongest(200.0), PrWatch.check(4_800.0, 1, emptyMap(), 5_000.0, emptySet()).single())
        assertEquals(PrWatch.Alert.NewLongest, PrWatch.check(5_010.0, 1, emptyMap(), 5_000.0, setOf("nearLongest")).single())
    }
}
