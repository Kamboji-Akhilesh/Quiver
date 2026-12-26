package com.quiver.app.move

import org.junit.Assert.assertEquals
import org.junit.Test

class NewStretchTest {
    @Test
    fun cheersOnceAfterLeavingOldGround() {
        val s = NewStretch()
        // New from the very start (a first walk): nothing to compare with, so quiet.
        assertEquals(0, (1..20).count { s.step(true, 10.0, 0L) })
        s.step(false, 10.0, 0L)
        assertEquals(1, (1..20).count { s.step(true, 10.0, 200_000L) })
        // Another turn-off too soon stays quiet.
        s.step(false, 10.0, 210_000L)
        assertEquals(0, (1..20).count { s.step(true, 10.0, 220_000L) })
    }
}
