package com.quiver.app.brief

import com.quiver.app.Edition
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.quiver.app.R
import com.quiver.app.calendar.data.CalendarStore
import com.quiver.app.expenses.data.ExpenseMath
import com.quiver.app.expenses.data.ExpenseStore
import com.quiver.app.focus.FocusGate
import com.quiver.app.focus.FocusPrefs
import com.quiver.app.focus.ScreenTime
import com.quiver.app.move.data.MoveDatabase
import com.quiver.app.ui.locale.tr
import com.quiver.app.ui.locale.trPlural
import com.quiver.app.widgets.openShellIntent
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * One notification each morning: today's calendar, yesterday's spend, screen
 * time, blocked feeds and Move distance. Nothing older than yesterday. Built on the phone
 * from Quiver's own data; nothing is fetched.
 */
object MorningBrief {

    /** Everything the brief says, gathered by [MorningBriefWorker]. */
    data class Inputs(
        val today: List<String>,
        val spentYesterdayPaise: Long,
        val screenYesterdayMs: Long?,
        val blockedYesterday: Int,
        val kmYesterday: Double,
        /** % of this month's budget used, 0 when there's no budget. */
        val budgetPct: Int = 0,
        val overdueTasks: Int = 0,
    )

    /** Which lines the brief shows, in order. Pure, so it's unit-tested. */
    internal fun keys(i: Inputs): List<String> = buildList {
        add(if (i.today.isEmpty()) "nothing_today" else "today")
        if (i.spentYesterdayPaise > 0) add("spent")
        if ((i.screenYesterdayMs ?: 0) >= 60_000) add("screen")
        if (i.blockedYesterday > 0) add("blocked")
        if (i.kmYesterday >= 0.1) add("moved")
        if (i.budgetPct >= 80) add("budget")
        if (i.overdueTasks > 0) add("overdue")
    }

    fun lines(i: Inputs): List<String> = keys(i).map {
        when (it) {
            "nothing_today" -> tr(R.string.brief_nothing_today)
            "today" -> tr(R.string.brief_today_x, trPlural(R.plurals.count_items, i.today.size), i.today.take(4).joinToString(", "))
            "spent" -> tr(R.string.brief_spent_x, ExpenseMath.formatPaise(i.spentYesterdayPaise))
            "screen" -> tr(R.string.brief_screen_x, ScreenTime.hm(i.screenYesterdayMs!!))
            "blocked" -> tr(R.string.brief_blocked_x, trPlural(R.plurals.count_feeds, i.blockedYesterday))
            "budget" -> tr(R.string.brief_budget_x, i.budgetPct)
            "overdue" -> tr(R.string.brief_overdue_x, i.overdueTasks)
            else -> tr(R.string.brief_moved_x, "%.1f".format(i.kmYesterday))
        }
    }

    private const val PREF = "morning_brief"
    private const val WORK = "quiver_morning_brief"
    private const val CHANNEL = "morning_brief"

    fun isOn(context: Context) = prefs(context).getBoolean("on", false)
    fun time(context: Context): LocalTime = LocalTime.of(prefs(context).getInt("h", 7), prefs(context).getInt("m", 30))

    fun set(context: Context, on: Boolean, time: LocalTime = time(context)) {
        prefs(context).edit().putBoolean("on", on).putInt("h", time.hour).putInt("m", time.minute).apply()
        if (on) schedule(context) else WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    /** Arms the next brief. A one-shot that re-arms itself keeps the time exact; periodic work drifts. */
    fun schedule(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        if (!isOn(context)) return
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(time(context))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val req = OneTimeWorkRequestBuilder<MorningBriefWorker>()
            .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, policy, req)
    }

    internal suspend fun gather(context: Context): Inputs {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        val timeFmt = DateTimeFormatter.ofPattern("h:mm a")
        val agenda = CalendarStore(context).getAll()
            .filter { it.occursOn(today) && !it.done }
            .sortedBy { if (it.allDay) -1 else Instant.ofEpochMilli(it.startMillis).atZone(zone).toLocalTime().toSecondOfDay() }
            .map { e ->
                if (e.allDay || e.isTask) e.title
                else "${e.title} ${Instant.ofEpochMilli(e.startMillis).atZone(zone).toLocalTime().format(timeFmt)}"
            }
        // Spend and screen time come from Expenses and Focus, which only the full edition has.
        val spent = if (!Edition.full) 0L else ExpenseStore(context).getAll()
            .filter { Instant.ofEpochMilli(it.atMillis).atZone(zone).toLocalDate() == yesterday }
            .sumOf { it.amountPaise }
        val screen = if (Edition.full && FocusGate.hasUsageAccess(context)) ScreenTime.forDay(context, yesterday).sumOf { it.second } else null
        // Only activities started by hand: auto-detected walks aren't "what I did".
        val from = yesterday.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val metres = MoveDatabase.get(context).dao().allFinished().filter { !it.auto && it.startedAt in from until until }.sumOf { it.distanceM }
        val budget = if (Edition.full) com.quiver.app.expenses.ExpenseExtras.budgetPaise(context) else 0L
        val monthSpent = if (budget > 0) ExpenseMath.inMonth(ExpenseStore(context).getAll(), java.time.YearMonth.from(today)).sumOf { it.amountPaise } else 0L
        val overdue = CalendarStore(context).getAll().count { it.isTask && !it.done && !it.repeats && it.startMillis < today.atStartOfDay(zone).toInstant().toEpochMilli() }
        return Inputs(agenda, spent, screen, if (Edition.full) FocusPrefs(context).blockedOn(yesterday) else 0, metres / 1000,
            if (budget > 0) (monthSpent * 100 / budget).toInt() else 0, overdue)
    }

    internal fun post(context: Context, lines: List<String>) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.brief_channel), NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(context, 0, openShellIntent(context, null), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr(R.string.brief_title))
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setGroup(CHANNEL) // never let Android bundle Quiver's notifications — see ExpenseCapture
            .build()
        nm.notify(NOTIF_ID, n)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    private const val NOTIF_ID = 4200
}

class MorningBriefWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!MorningBrief.isOn(applicationContext)) return Result.success()
        runCatching { MorningBrief.post(applicationContext, MorningBrief.lines(MorningBrief.gather(applicationContext))) }
        // Append: REPLACE from inside the running worker would cancel it.
        MorningBrief.schedule(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}
