package com.quiver.app.ui.move.terrain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerrainSizeTest {
    @Test fun landReachesPastTheViewFromAnyPointOnTheRoute() {
        for ((span, length) in listOf(100f to 400f, 2_000f to 5_000f, 30_000f to 60_000f)) {
            val margin = (terrainSide(span, length) - span) / 2
            // The camera sits 1.35 bases behind the head.
            assertTrue(margin >= chaseBase(length) * (VIEW - 1.35f))
        }
    }

    @Test fun gridSpansTheSquareInOrder() {
        val axis = (0..128).map { warp(2f * it / 128 - 1, 1_000f) }
        assertEquals(-1_000f, axis.first(), 0.01f)
        assertEquals(1_000f, axis.last(), 0.01f)
        assertTrue(axis.zipWithNext().all { (a, b) -> b > a })
    }
}
