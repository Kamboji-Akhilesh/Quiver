package com.quiver.app.ui.move.terrain

import org.junit.Assert.assertEquals
import org.junit.Test

class DemTest {
    @Test fun terrariumDecodesMetres() {
        // R=128,G=0,B=0 is sea level; +1 m in G; half a metre in B.
        assertEquals(0f, Dem.decode(0xFF800000.toInt()), 0.001f)
        assertEquals(1f, Dem.decode(0xFF800100.toInt()), 0.001f)
        assertEquals(0.5f, Dem.decode(0xFF800080.toInt()), 0.01f)
        assertEquals(-1f, Dem.decode(0xFF7FFF00.toInt()), 0.001f)
    }

    @Test fun tileMathPlacesKnownPoints() {
        // The prime meridian / equator is the centre of the world map.
        assertEquals(4.0, Dem.lonToTile(0.0, 3), 1e-9)
        assertEquals(4.0, Dem.latToTile(0.0, 3), 1e-9)
        // Further north is a smaller tile row.
        assertEquals(true, Dem.latToTile(46.0, 10) < Dem.latToTile(45.0, 10))
    }
}
