package com.quiver.app.calendar.alert

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.quiver.app.R
import com.quiver.app.ui.locale.tr
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * "Snoozed till 3:40 PM": the time a reminder was pushed to, kept per entry so the
 * list, the detail sheet and the widget can say so. Cleared when the reminder
 * fires again, or the entry is edited, completed or deleted ([AlertScheduler.cancel]).
 */
object Snooze {
    /** Read by composables so they redraw the moment a snooze is set or cleared. */
    private var version by mutableIntStateOf(0)

    private fun prefs(c: Context) = c.getSharedPreferences("snooze", Context.MODE_PRIVATE)

    fun set(c: Context, id: Long, at: Long) {
        prefs(c).edit().putLong("s$id", at).apply()
        version++
        com.quiver.app.widgets.WidgetRefresher.calendarChanged(c)
    }

    fun clear(c: Context, id: Long) {
        if (!prefs(c).contains("s$id")) return
        prefs(c).edit().remove("s$id").apply()
        version++
        com.quiver.app.widgets.WidgetRefresher.calendarChanged(c)
    }

    /** When [id] is snoozed until, or null if it isn't (or that moment has passed). */
    fun until(c: Context, id: Long): Long? {
        version // subscribe
        return prefs(c).getLong("s$id", 0L).takeIf { it > System.currentTimeMillis() }
    }

    private val FMT = DateTimeFormatter.ofPattern("h:mm a")

    /** "Snoozed till 3:40 PM" (with the date if it isn't today), or null. */
    fun label(c: Context, id: Long): String? {
        val at = until(c, id) ?: return null
        val z = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        val day = if (z.toLocalDate() == java.time.LocalDate.now()) "" else z.format(DateTimeFormatter.ofPattern("d MMM")) + ", "
        return tr(R.string.snoozed_till, day + z.format(FMT))
    }
}
