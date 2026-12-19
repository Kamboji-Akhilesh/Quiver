package com.quiver.app.appfunctions

import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionSerializable
import androidx.appfunctions.service.AppFunction
import com.quiver.app.ai.agent.WhenResolver
import com.quiver.app.calendar.alert.AlertScheduler
import com.quiver.app.calendar.data.AlertLead
import com.quiver.app.calendar.data.AlertStyle
import com.quiver.app.calendar.data.CalendarEntry
import com.quiver.app.calendar.data.CalendarStore
import com.quiver.app.calendar.data.EntryType
import com.quiver.app.notes.data.Note
import com.quiver.app.notes.data.NotesStore
import com.quiver.app.currency.data.CurrencyRepository
import com.quiver.app.move.data.MoveDatabase
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The note Quiver created, returned to the assistant. */
@AppFunctionSerializable
data class CreatedNote(
    /** The new note's stable id in Quiver. */
    val id: Long,
    /** The note's title as saved. */
    val title: String,
)

/** The task Quiver scheduled, returned to the assistant. */
@AppFunctionSerializable
data class CreatedTask(
    /** The new task's stable id in Quiver. */
    val id: Long,
    /** The task's title as saved. */
    val title: String,
    /** When the reminder will fire, epoch milliseconds. */
    val remindAtMillis: Long,
)

/**
 * Exposes a slice of Quiver's on-device actions to the OS assistant layer
 * (Gemini) through AppFunctions. These map onto the exact same
 * SharedPreferences stores the in-app UI and the Quiver AI agent write to, so an
 * assistant-created note / expense / task shows up identically in the app.
 *
 * Kept deliberately isolated in this package: the API is alpha and the whole
 * feature only activates on assistant-capable devices (SDK 36+). On older
 * devices the AppFunctionService is simply never bound, so the app behaves
 * identically. No-arg constructor so the runtime can instantiate it without DI;
 * each function takes its Context from the [AppFunctionContext].
 */
class QuiverAppFunctions {

    /**
     * Create a note in Quiver. Use this to jot down text, a list, or anything
     * the user wants to remember; it appears in Quiver's Notes.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param title A short title for the note.
     * @param content The note body. For a checklist, put each item on its own
     *   line prefixed with "- [ ] ".
     * @return The created note, including its Quiver id.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun createNote(
        appFunctionContext: AppFunctionContext,
        title: String,
        content: String,
    ): CreatedNote = withContext(Dispatchers.IO) {
        val store = NotesStore(appFunctionContext.context)
        val now = System.currentTimeMillis()
        val id = store.nextId()
        store.put(Note(id, title.trim(), content.trim(), 0, false, now, now))
        CreatedNote(id, title.trim().ifBlank { "Untitled" })
    }

    /**
     * Add a to-do with a reminder to Quiver's calendar. The reminder fires as a
     * notification at the given date and time.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param title What the task is, e.g. "Call the dentist".
     * @param date The reminder date as "YYYY-MM-DD".
     * @param time The reminder time of day in 24-hour "HH:mm".
     * @return The created task, including its Quiver id and reminder time.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun createTask(
        appFunctionContext: AppFunctionContext,
        title: String,
        date: String,
        time: String,
    ): CreatedTask = withContext(Dispatchers.IO) {
        val context = appFunctionContext.context
        // Same deterministic resolver the in-app agent uses for add_task, so an
        // assistant-created reminder lands on the same instant as an app one.
        val start = WhenResolver.resolve(date.ifBlank { null }, time.ifBlank { null })
        val store = CalendarStore(context)
        val entry = CalendarEntry(
            id = store.nextId(), type = EntryType.TASK, title = title.trim(), startMillis = start,
            endMillis = null, allDay = false, done = false,
            alertStyle = AlertStyle.NOTIFICATION, alertLead = AlertLead.AT_TIME,
            createdAtMillis = System.currentTimeMillis(),
        )
        store.put(entry)
        AlertScheduler.reschedule(context, entry)
        CreatedTask(entry.id, entry.title, start)
    }

    /**
     * List what is coming up in the user's Quiver calendar: events and to-dos
     * that are not done yet, soonest first. One-off items only; repeating
     * events are not expanded.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param days How many days ahead to look, 1 to 60.
     * @return One line per item with its date and time, or a note that nothing is scheduled.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun listUpcoming(appFunctionContext: AppFunctionContext, days: Int): String =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val end = now + days.coerceIn(1, 60) * 86_400_000L
            val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            CalendarStore(appFunctionContext.context).getAll()
                .filter { !it.done && it.startMillis in now..end }
                .sortedBy { it.startMillis }
                .take(30)
                .joinToString("\n") { "${fmt.format(Date(it.startMillis))} - ${it.title}" }
                .ifBlank { "Nothing scheduled in that time." }
        }

    /**
     * Search the user's Quiver notes by a word or phrase in the title or text.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param query The word or phrase to look for.
     * @return Up to 5 matching notes, each with its title and the start of its text.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun searchNotes(appFunctionContext: AppFunctionContext, query: String): String =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty()) return@withContext "Say what to search for."
            NotesStore(appFunctionContext.context).getAll()
                .filter { it.title.contains(q, true) || it.body.contains(q, true) }
                .sortedByDescending { it.updatedAtMillis }
                .take(5)
                .joinToString("\n\n") { "${it.title.ifBlank { "Untitled" }}\n${it.body.take(300)}" }
                .ifBlank { "No notes match \"$q\"." }
        }

    /**
     * Convert an amount between currencies using Quiver's live or last saved
     * exchange rates.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param amount The amount to convert.
     * @param from The 3-letter currency code to convert from, e.g. "USD".
     * @param to The 3-letter currency code to convert to, e.g. "INR".
     * @return The converted amount and the rate used, or why it could not be done.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun convertCurrency(
        appFunctionContext: AppFunctionContext,
        amount: Double,
        from: String,
        to: String,
    ): String {
        val f = from.trim().uppercase(); val t = to.trim().uppercase()
        val rate = CurrencyRepository(appFunctionContext.context).rateBetween(f, t)
            ?: return "No rate available for $f to $t (offline and nothing saved)."
        return String.format(Locale.US, "%.2f %s = %.2f %s (1 %s = %.4f %s)", amount, f, amount * rate, t, f, rate, t)
    }

    /**
     * Summarise the user's recorded Move activities (runs, walks, rides, hikes)
     * over a recent period.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param days How many days back to include, 1 to 365.
     * @return Total activities, distance, moving time and the latest few.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun moveSummary(appFunctionContext: AppFunctionContext, days: Int): String =
        withContext(Dispatchers.IO) {
            val since = System.currentTimeMillis() - days.coerceIn(1, 365) * 86_400_000L
            val rows = MoveDatabase.get(appFunctionContext.context).dao().allFinished()
                .filter { !it.auto && it.startedAt >= since }
                .sortedByDescending { it.startedAt }
            if (rows.isEmpty()) return@withContext "No recorded activities in that time."
            val km = rows.sumOf { it.distanceM } / 1000.0
            val mins = rows.sumOf { it.movingMs } / 60_000
            val fmt = DateFormat.getDateInstance(DateFormat.MEDIUM)
            val recent = rows.take(5).joinToString("\n") {
                String.format(Locale.US, "%s - %s, %.2f km", fmt.format(Date(it.startedAt)), it.moveType.label, it.distanceM / 1000.0)
            }
            String.format(Locale.US, "%d activities, %.1f km, %d min moving.\nLatest:\n%s", rows.size, km, mins, recent)
        }
}
