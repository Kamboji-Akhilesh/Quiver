package com.kamboji.quiver.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The quick-add splitter feeds WhenResolver, so these tests pin the exact
 * canonical fragments it must emit — not the resolved timestamps.
 */
class QuickAddParserTest {

    @Test
    fun `title, date and time split apart`() {
        val r = QuickAddParser.parse("dentist tomorrow 6pm")!!
        assertEquals("dentist", r.title)
        assertEquals("tomorrow", r.dateText)
        assertEquals("6:00 pm", r.timeText)
    }

    @Test
    fun `date without time stays a bare date`() {
        val r = QuickAddParser.parse("call mom tomorrow")!!
        assertEquals("call mom", r.title)
        assertEquals("tomorrow", r.dateText)
        assertNull(r.timeText)
    }

    @Test
    fun `24h time is zero-padded for the resolver`() {
        val r = QuickAddParser.parse("standup 9:30")!!
        assertEquals("standup", r.title)
        assertEquals("09:30", r.timeText)
    }

    @Test
    fun `tonight sets both date and time`() {
        val r = QuickAddParser.parse("submit report tonight")!!
        assertEquals("submit report", r.title)
        assertEquals("today", r.dateText)
        assertEquals("night", r.timeText)
    }

    @Test
    fun `weekday plus daypart with connector words stripped`() {
        val r = QuickAddParser.parse("gym on friday evening")!!
        assertEquals("gym", r.title)
        assertEquals("friday", r.dateText)
        assertEquals("evening", r.timeText)
    }

    @Test
    fun `at-prefixed clock time is absorbed into the fragment`() {
        val r = QuickAddParser.parse("lunch with priya at 1 pm")!!
        assertEquals("lunch with priya", r.title)
        assertEquals("1:00 pm", r.timeText)
    }

    @Test
    fun `iso date passes through with a daypart`() {
        val r = QuickAddParser.parse("pay rent 2027-04-01 morning")!!
        assertEquals("pay rent", r.title)
        assertEquals("2027-04-01", r.dateText)
        assertEquals("morning", r.timeText)
    }

    @Test
    fun `day after tomorrow canonicalizes for the resolver`() {
        val r = QuickAddParser.parse("meeting day after tomorrow 10am")!!
        assertEquals("meeting", r.title)
        assertEquals("day after", r.dateText)
        assertEquals("10:00 am", r.timeText)
    }

    @Test
    fun `dotted minutes normalize to colon`() {
        val r = QuickAddParser.parse("train tomorrow 6.30pm")!!
        assertEquals("6:30 pm", r.timeText)
    }

    @Test
    fun `plain text is all title with no when`() {
        val r = QuickAddParser.parse("buy milk")!!
        assertEquals("buy milk", r.title)
        assertFalse(r.hasWhen)
    }

    @Test
    fun `morning is a daypart, not monday`() {
        val r = QuickAddParser.parse("walk in the morning")!!
        assertEquals("walk", r.title)
        assertNull(r.dateText)
        assertEquals("morning", r.timeText)
    }

    @Test
    fun `when-only input has no title and is rejected`() {
        assertNull(QuickAddParser.parse("tomorrow 6pm"))
        assertNull(QuickAddParser.parse("   "))
    }

    /**
     * A non-Latin title keeps its script while the English "when" tokens are still
     * split off. This is the shape the localized `quick_add_placeholder` strings
     * advertise, so it must keep working.
     */
    @Test
    fun `non-Latin title with English when-tokens still splits`() {
        val r = QuickAddParser.parse("डेंटिस्ट tomorrow 6pm")!!
        assertEquals("डेंटिस्ट", r.title)
        assertEquals("tomorrow", r.dateText)
        assertEquals("6:00 pm", r.timeText)
    }

    /**
     * KNOWN GAP: the "when" vocabulary is English-only, and `\d` is ASCII-only, so
     * Indic day-words, dayparts and digits are not recognised — the whole line
     * becomes the title and the entry lands on the selected day with no time.
     * This pins current behaviour; if quick-add ever learns these languages, the
     * localized example strings should be translated in full at the same time.
     */
    @Test
    fun `Indic when-words are not parsed yet`() {
        val hi = QuickAddParser.parse("कल शाम 6 बजे डेंटिस्ट")!!
        assertEquals("कल शाम 6 बजे डेंटिस्ट", hi.title)
        assertNull(hi.dateText)
        assertNull(hi.timeText)
        assertFalse(hi.hasWhen)

        // Devanagari digits don't match \d either.
        val mr = QuickAddParser.parse("उद्या संध्याकाळी ६ वाजता डेंटिस्ट")!!
        assertNull(mr.timeText)
    }

    @Test fun monthNameDates() {
        val today = java.time.LocalDate.of(2026, 10, 28)
        assertEquals(QuickAddParser.Result("dentist", "2026-11-05", "3:00 pm"), QuickAddParser.parse("dentist 5 nov 3pm", today))
        assertEquals(QuickAddParser.Result("trip", "2026-12-24", null), QuickAddParser.parse("trip on december 24th", today))
        // Already past this year: next year.
        assertEquals(QuickAddParser.Result("taxes", "2027-03-31", null), QuickAddParser.parse("taxes 31st of march", today))
        // No such day: left in the title, not turned into a wrong date.
        assertEquals(QuickAddParser.Result("meeting 31 feb", null, null), QuickAddParser.parse("meeting 31 feb", today))
        assertEquals(QuickAddParser.Result("leap day", "2028-02-29", null), QuickAddParser.parse("leap day 29 feb", today))
    }
}
