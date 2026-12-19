package com.quiver.app.appfunctions

import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionSerializable
import androidx.appfunctions.service.AppFunction
import com.quiver.app.expenses.data.Expense
import com.quiver.app.expenses.data.ExpenseCategory
import com.quiver.app.expenses.data.ExpenseMath
import com.quiver.app.expenses.data.ExpenseStore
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

/** Full edition only: Expenses is not part of the Play edition, so Gemini never sees this there. */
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
}
