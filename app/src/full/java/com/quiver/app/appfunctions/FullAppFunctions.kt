package com.quiver.app.appfunctions

import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionSerializable
import androidx.appfunctions.service.AppFunction
import com.quiver.app.expenses.data.Expense
import com.quiver.app.expenses.data.ExpenseCategory
import com.quiver.app.expenses.data.ExpenseMath
import com.quiver.app.expenses.data.ExpenseStore
import com.quiver.app.focus.FocusPrefs
import com.quiver.app.screenshots.data.db.AppDatabase
import com.quiver.app.screenshots.search.ScreenshotSearch
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The expense Quiver logged, returned to the assistant. */
@AppFunctionSerializable
data class LoggedExpense(
    /** The new expense's stable id in Quiver. */
    val id: Long,
    /** The amount recorded, in rupees. */
    val amount: Double,
    /** The category it was filed under. */
    val category: String,
)

/** Full edition only: Expenses, Screenshots and Focus are not part of the Play edition, so Gemini never sees these there. */
class FullAppFunctions {

    /**
     * Record money the user spent, in Quiver's expense tracker (amounts are in
     * Indian rupees).
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param amount The amount spent, in rupees.
     * @param category One of: food, groceries, transport, shopping, bills,
     *   health, entertainment, other. Unknown values are filed as "other".
     * @param note A short description of the spend, e.g. "lunch".
     * @return The logged expense, including its Quiver id and resolved category.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun addExpense(
        appFunctionContext: AppFunctionContext,
        amount: Double,
        category: String,
        note: String,
    ): LoggedExpense = withContext(Dispatchers.IO) {
        val paise = ExpenseMath.toPaise(amount)
            ?: throw IllegalArgumentException("Amount must be a positive number of rupees")
        val cat = ExpenseCategory.parse(category)
        val store = ExpenseStore(appFunctionContext.context)
        val id = store.nextId()
        store.put(Expense(id, paise, cat, note.trim(), System.currentTimeMillis()))
        LoggedExpense(id, paise / 100.0, cat.id)
    }

    /**
     * Summarise the user's spending for a month from Quiver's expense tracker.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param month The month as "YYYY-MM", or empty for this month.
     * @return Total, per-category amounts and the latest entries.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun listExpenses(appFunctionContext: AppFunctionContext, month: String): String =
        withContext(Dispatchers.IO) {
            val ym = if (month.isBlank()) YearMonth.now()
            else runCatching { YearMonth.parse(month.trim()) }.getOrElse { return@withContext "Use the format YYYY-MM." }
            val rows = ExpenseMath.inMonth(ExpenseStore(appFunctionContext.context).getAll(), ym)
            if (rows.isEmpty()) return@withContext "No expenses recorded in $ym."
            val s = ExpenseMath.summarize(rows)
            buildString {
                appendLine("Total ${ExpenseMath.formatPaise(s.totalPaise)} across ${rows.size} entries in $ym.")
                s.byCategory.forEach { (c, p) -> appendLine("${c.id}: ${ExpenseMath.formatPaise(p)}") }
                append("Latest: " + rows.sortedByDescending { it.atMillis }.take(5)
                    .joinToString("; ") { "${ExpenseMath.formatPaise(it.amountPaise)} ${it.note.ifBlank { it.category.label }}" })
            }
        }

    /**
     * Search the text inside the user's screenshots, which Quiver reads on the
     * phone. Useful for finding a Wi-Fi password, address or ticket they screenshotted.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @param query The word or phrase to look for.
     * @return Up to 5 matching screenshots with the matching text.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun searchScreenshots(appFunctionContext: AppFunctionContext, query: String): String =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.isEmpty()) return@withContext "Say what to search for."
            val dao = AppDatabase.getDatabase(appFunctionContext.context).screenshotTextDao()
            val hits = ScreenshotSearch.rank(q, dao.candidates(ScreenshotSearch.likeArg(q)), limit = 5)
            if (hits.isEmpty()) "No screenshot text matched \"$q\"."
            else hits.joinToString("\n") { "${it.row.fileName}: ${it.snippet}" }
        }

    /**
     * Report today's Focus stats: how long the user spent in Shorts and Reels
     * and how many times Quiver blocked a feed.
     *
     * @param appFunctionContext The execution context supplied by the system.
     * @return Minutes watched and blocks today, plus the all-time block count.
     */
    @AppFunction(isDescribedByKDoc = true)
    suspend fun focusToday(appFunctionContext: AppFunctionContext): String {
        val f = FocusPrefs(appFunctionContext.context)
        return "Today: ${f.feedMsToday() / 60_000} min in Shorts/Reels, ${f.blockedOn()} blocks. All time: ${f.blockedTotal} blocks."
    }
}
