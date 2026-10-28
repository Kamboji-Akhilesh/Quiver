package com.kamboji.quiver.move

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeartRateTest {
    @Test fun parsesBothFormats() {
        assertEquals(72, HeartRate.parse(byteArrayOf(0, 72)))
        assertEquals(180, HeartRate.parse(byteArrayOf(0, 180.toByte()))) // unsigned byte
        assertEquals(300 - 160, HeartRate.parse(byteArrayOf(1, 140.toByte(), 0)))
        assertNull(HeartRate.parse(byteArrayOf(0, 0))) // strap not on skin
        assertNull(HeartRate.parse(byteArrayOf(1, 10)))
    }
}
