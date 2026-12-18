package com.quiver.app.expenses

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import com.quiver.app.R
import com.quiver.app.expenses.data.Expense
import com.quiver.app.expenses.data.ExpenseCategory
import com.quiver.app.expenses.data.ExpenseMath
import com.quiver.app.expenses.data.ExpenseStore
import com.quiver.app.ui.theme.AppKey
import com.quiver.app.widgets.openShellIntent
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** A monthly budget, remembered merchants and subscription detection. Small prefs, no schema. */
object ExpenseExtras {
    private fun prefs(c: Context) = c.getSharedPreferences("expense_extras", Context.MODE_PRIVATE)

    // ---- budget ----
    fun budgetPaise(c: Context): Long = prefs(c).getLong("budget", 0L)
    fun setBudget(c: Context, paise: Long) = prefs(c).edit().putLong("budget", paise).remove("alerted").apply()

    /** Pure: the alert level (0 none, 80, 100) for [spent] against [budget]. */
    fun level(spent: Long, budget: Long): Int = when {
        budget <= 0 -> 0
        spent >= budget -> 100
        spent * 10 >= budget * 8 -> 80
        else -> 0
    }

    /** After a new expense: one notification when this month crosses 80% and another at 100%. */
    fun checkBudget(c: Context) {
        val budget = budgetPaise(c)
        if (budget <= 0) return
        val month = YearMonth.now()
        val spent = ExpenseMath.inMonth(ExpenseStore(c).getAll(), month).sumOf { it.amountPaise }
        val lvl = level(spent, budget)
        val key = "$month:$lvl"
        if (lvl == 0 || prefs(c).getString("alerted", "")?.let { it.startsWith("$month:") && it.substringAfter(':').toInt() >= lvl } == true) return
        prefs(c).edit().putString("alerted", key).apply()
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("quiver_budget", "Budget", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(c, 0, openShellIntent(c, AppKey.Expenses), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        nm.notify(4300, NotificationCompat.Builder(c, "quiver_budget")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (lvl == 100) "Monthly budget reached" else "80% of your monthly budget used")
            .setContentText("${ExpenseMath.formatPaise(spent)} of ${ExpenseMath.formatPaise(budget)}")
            .setAutoCancel(true).setContentIntent(pi).setGroup("quiver_budget").build())
    }

    // ---- remembered merchants: fixing a category once fixes it for every later payment from that payee ----
    private fun key(note: String) = note.trim().lowercase()

    fun remember(c: Context, note: String, cat: ExpenseCategory) {
        if (key(note).isNotEmpty()) prefs(c).edit().putString("m:" + key(note), cat.id).apply()
    }

    fun recall(c: Context, note: String): ExpenseCategory? =
        prefs(c).getString("m:" + key(note), null)?.let { ExpenseCategory.parse(it) }

    // ---- subscriptions: the same payee, roughly the same amount, in 3+ different months ----
    data class Recurring(val note: String, val paise: Long, val months: Int)

    fun recurring(all: List<Expense>, zone: ZoneId = ZoneId.systemDefault()): List<Recurring> =
        all.groupBy { key(it.note) }.mapNotNull { (k, list) ->
            if (k.isEmpty()) return@mapNotNull null
            val months = list.map { YearMonth.from(Instant.ofEpochMilli(it.atMillis).atZone(zone)) }.distinct()
            val amounts = list.map { it.amountPaise }.sorted()
            val mid = amounts[amounts.size / 2]
            if (months.size >= 3 && amounts.all { kotlin.math.abs(it - mid) * 10 <= mid }) Recurring(list.first().note, mid, months.size) else null
        }.sortedByDescending { it.paise }
}
