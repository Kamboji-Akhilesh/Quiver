package com.quiver.app.move

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreetsTest {
    // A crossroads: north-south and east-west streets meeting at the middle, ~220 m each way.
    private val mid = LL(12.97, 77.59)
    private fun north(m: Double) = LL(mid.lat + m / 111_320.0, mid.lon)
    private fun east(m: Double) = LL(mid.lat, mid.lon + m / 108_480.0)
    private val ways = listOf(
        listOf(north(-220.0), mid, north(220.0)),
        listOf(east(-220.0), mid, east(220.0)),
    )

    private fun walked(vararg line: LL) = NewGround.cells(line.mapIndexed { i, p -> Fix(i * 60_000L, p.lat, p.lon, 5f) })

    @Test fun coverageCountsOnlyWalkedStreet() {
        val c = Streets.coverage(ways, walked(north(-220.0), north(0.0), north(220.0)))
        assertEquals(880.0, c.totalM, 5.0)
        // The north-south street, plus up to ~50 m of the cross street each side (the GPS margin).
        assertEquals(57.0, c.percent, 7.0)
    }

    @Test fun suggestsTheSideStreetNotYetWalked() {
        // Been straight through before, and to the west: only the east side is new.
        val visited = walked(north(-220.0), north(220.0)) + walked(east(-220.0), mid)
        val turn = Streets.Graph(ways).turn(north(-30.0), 0.0, visited)
        assertEquals(Streets.Side.Right, turn?.side)
    }

    @Test fun staysQuietWhenStraightOnIsNewToo() {
        assertNull(Streets.Graph(ways).turn(north(-30.0), 0.0, walked(north(-220.0), north(-30.0))))
    }

    @Test fun pointsAtTheUnwalkedSide() {
        val c = Streets.coverage(listOf(listOf(east(100.0), east(600.0))), emptySet())
        assertEquals("east", Streets.compass(Streets.freshDirection(c, mid)!!.first))
    }
}
