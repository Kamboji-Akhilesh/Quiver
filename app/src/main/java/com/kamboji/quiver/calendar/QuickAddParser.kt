package com.kamboji.quiver.calendar

/**
 * Deterministic splitter behind the calendar quick-add field and share-to-task:
 * pulls the "when" fragments ("tomorrow", "6pm", "friday evening") out of a
 * one-line entry and returns the leftover words as the title. The fragments are
 * then resolved by WhenResolver — the same deterministic half the AI agent
 * uses — so typed and AI-created entries agree on meaning.
 */
object QuickAddParser {

    /** [dateText]/[timeText] are canonical fragments WhenResolver understands. */
    data class Result(val title: String, val dateText: String?, val timeText: String?) {
        val hasWhen get() = dateText != null || timeText != null
    }

    private val TIME_AMPM = Regex("(?i)\\b(?:at\\s+)?(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm)\\b")
    private val TIME_24H = Regex("\\b(?:at\\s+)?([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b")
    private val DAYPART = Regex("(?i)\\b(?:in\\s+the\\s+)?(morning|afternoon|evening|noon|night)\\b")
    private val ISO_DATE = Regex("\\b(\\d{4}-\\d{2}-\\d{2})\\b")
    private const val MONTHS = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t|tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
    // "5 nov", "5th of november", "nov 5", "november 5th".
    private val DAY_MONTH = Regex("(?i)\\b(?:on\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTHS)\\b")
    private val MONTH_DAY = Regex("(?i)\\b(?:on\\s+)?($MONTHS)\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b")

    /** [day] of the month named [month] as an ISO date: this year, or next if it's already gone; null if no such day. */
    private fun monthDate(day: String, month: String, today: java.time.LocalDate): String? {
        val m = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(month.take(3).lowercase()) + 1
        // The next time that day comes round (29 feb: the next leap year).
        return (0..4).firstNotNullOfOrNull { y ->
            runCatching { java.time.LocalDate.of(today.year + y, m, day.toInt()) }.getOrNull()?.takeIf { !it.isBefore(today) }
        }?.toString()
    }

    private val DAY_WORD = Regex(
        "(?i)\\b(?:on\\s+)?(?:(?:next|this)\\s+)?(day\\s+after\\s+tomorrow|tomorrow|tmrw|today|tonight|" +
            "sun(?:day)?|mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?)\\b",
    )

    fun parse(raw: String, today: java.time.LocalDate = java.time.LocalDate.now()): Result? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        var dateText: String? = null
        var timeText: String? = null

        // Clock time first ("at 6pm", "6.30 pm", "18:00") so a bare hour isn't
        // mistaken for part of the title.
        TIME_AMPM.find(s)?.let { m ->
            val h = m.groupValues[1].toInt()
            if (h in 1..12) {
                val min = m.groupValues[2].ifEmpty { "00" }
                timeText = "$h:$min ${m.groupValues[3].lowercase()}"
                s = s.removeRange(m.range)
            }
        }
        if (timeText == null) TIME_24H.find(s)?.let { m ->
            timeText = "%02d:%s".format(m.groupValues[1].toInt(), m.groupValues[2])
            s = s.removeRange(m.range)
        }

        ISO_DATE.find(s)?.let { m ->
            dateText = m.groupValues[1]
            s = s.removeRange(m.range)
        }
        if (dateText == null) (DAY_MONTH.find(s)?.let { m -> m to monthDate(m.groupValues[1], m.groupValues[2], today) }
            ?: MONTH_DAY.find(s)?.let { m -> m to monthDate(m.groupValues[2], m.groupValues[1], today) })
            ?.let { (m, iso) -> if (iso != null) { dateText = iso; s = s.removeRange(m.range) } }
        if (dateText == null) DAY_WORD.find(s)?.let { m ->
            val word = m.groupValues[1].lowercase().replace(Regex("\\s+"), " ")
            dateText = when (word) {
                "day after tomorrow" -> "day after"
                "tmrw" -> "tomorrow"
                "tonight" -> "today"
                else -> word
            }
            if (word == "tonight" && timeText == null) timeText = "night"
            s = s.removeRange(m.range)
        }

        if (timeText == null) DAYPART.find(s)?.let { m ->
            timeText = m.groupValues[1].lowercase()
            s = s.removeRange(m.range)
        }

        val title = s.replace(Regex("\\s+"), " ")
            .trim(' ', ',', '-', '–', '·', ':')
            .removePrefix("at ").removePrefix("on ")
            .removeSuffix(" at").removeSuffix(" on")
            .trim()
        if (title.isEmpty()) return null
        return Result(title, dateText, timeText)
    }
}
