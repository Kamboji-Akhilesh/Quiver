package com.quiver.app.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

class TravelBufferTest {
    @Test fun firesEarlierByTheBuffer() =
        assertEquals(30 * 60_000L, TravelBuffer.shift({ if (it < 3_600_000L) 3_600_000L else null }, 0L, 30))

    @Test fun neverInThePast() =
        // A 10:00 alert with a 30-min buffer, asked at 9:45: the shifted time would be 9:30, so there is none.
        assertEquals(null, TravelBuffer.shift({ if (it < 600L * 60_000) 600L * 60_000 else null }, 585L * 60_000, 30))
}
