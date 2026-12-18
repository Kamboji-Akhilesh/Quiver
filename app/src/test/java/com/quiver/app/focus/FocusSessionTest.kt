package com.quiver.app.focus

import com.quiver.app.calendar.data.*
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class FocusSessionTest {
    private val z = ZoneId.of("UTC")
    private fun ms(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 1, d, h, m).atZone(z).toInstant().toEpochMilli()
    private fun ev(title: String, rep: RepeatUnit = RepeatUnit.NONE) = CalendarEntry(1, EntryType.EVENT, title, ms(5, 10), ms(5, 12), false, false, AlertStyle.NONE, AlertLead.AT_TIME, 0, rep)

    @Test fun windowAndTitle() {
        val e = listOf(ev("Deep work"))
        assertEquals(true, FocusSession.activeAt(e, ms(5, 11), z))
        assertEquals(false, FocusSession.activeAt(e, ms(5, 12), z))
        assertEquals(false, FocusSession.activeAt(listOf(ev("Lunch")), ms(5, 11), z))
    }

    @Test fun repeatingBlockCountsOnLaterDays() =
        assertEquals(true, FocusSession.activeAt(listOf(ev("Focus", RepeatUnit.DAILY)), ms(9, 10, 30), z))
}
