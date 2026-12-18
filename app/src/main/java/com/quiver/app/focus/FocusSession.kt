package com.quiver.app.focus

import android.content.Context
import com.quiver.app.calendar.data.CalendarEntry
import com.quiver.app.calendar.data.CalendarStore
import com.quiver.app.calendar.data.EntryType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A focus session is any calendar event titled "Focus" or "Deep work" while it is on. During one the
 * feeds are blocked outright (the daily allowance is ignored) and social-app notifications are silenced.
 */
object FocusSession {
    private val TITLE = Regex("\\b(focus|deep work)\\b", RegexOption.IGNORE_CASE)

    /** Pure: whether one of [entries] (recurrence-aware) is running at [now]. */
    fun activeAt(entries: List<CalendarEntry>, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return entries.any { e ->
            if (e.type != EntryType.EVENT || e.allDay || e.done || e.endMillis == null || !TITLE.containsMatchIn(e.title)) return@any false
            if (!e.occursOn(today)) return@any false
            // Today's copy of the (possibly repeating) event: its time of day on today's date.
            val shift = today.toEpochDay() - Instant.ofEpochMilli(e.startMillis).atZone(zone).toLocalDate().toEpochDay()
            val start = Instant.ofEpochMilli(e.startMillis).atZone(zone).plusDays(shift).toInstant().toEpochMilli()
            now in start until start + (e.endMillis - e.startMillis)
        }
    }

    private var cachedAt = 0L
    private var cached = false

    /** [activeAt] over the calendar, re-read at most every 20 s (the blocker asks several times a second). */
    fun active(context: Context): Boolean {
        val now = System.currentTimeMillis()
        if (now - cachedAt > 20_000) {
            cached = runCatching { activeAt(CalendarStore(context).getAll(), now) }.getOrDefault(false)
            cachedAt = now
        }
        return cached
    }

    /** Social apps whose notifications are held back during a session. */
    val SOCIAL = setOf(
        "com.instagram.android", "com.google.android.youtube", "com.facebook.katana", "com.twitter.android",
        "com.snapchat.android", "com.reddit.frontpage", "org.telegram.messenger", "com.linkedin.android",
    )
}
