package com.quiver.app.calendar

import android.content.Context
import com.quiver.app.ai.agent.WhenResolver
import com.quiver.app.calendar.alert.AlertScheduler
import com.quiver.app.calendar.data.AlertLead
import com.quiver.app.calendar.data.AlertStyle
import com.quiver.app.calendar.data.CalendarEntry
import com.quiver.app.calendar.data.CalendarStore
import com.quiver.app.calendar.data.EntryType

/** One line of text → a calendar task with a reminder. Shared by share-to-task and a note's "add to calendar". */
object QuickTask {
    /** Saves [line] ("call mom tomorrow 6pm") as a task and returns when it's due (epoch ms). No date → tomorrow morning. */
    fun add(context: Context, line: String): Long {
        val q = QuickAddParser.parse(line)
        val start = WhenResolver.resolve(q?.dateText ?: if (q?.timeText == null) "tomorrow" else null, q?.timeText)
        val store = CalendarStore(context)
        val entry = CalendarEntry(
            id = store.nextId(), type = EntryType.TASK, title = q?.title ?: line,
            startMillis = start, endMillis = null, allDay = false, done = false,
            alertStyle = AlertStyle.NOTIFICATION, alertLead = AlertLead.AT_TIME,
            createdAtMillis = System.currentTimeMillis(),
        )
        store.put(entry)
        AlertScheduler.reschedule(context, entry)
        return start
    }

    /** The text of the line holding [caret], without its list marker. */
    fun lineAt(text: String, caret: Int): String {
        val c = caret.coerceIn(0, text.length)
        val s = text.lastIndexOf('\n', c - 1) + 1
        val e = text.indexOf('\n', c).let { if (it < 0) text.length else it }
        return text.substring(s, e).replace(Regex("^\\s*(?:[-*]\\s+\\[[ xX]\\]\\s+|[-*>]\\s+|\\d+\\.\\s+|#+\\s+)"), "").trim()
    }
}
