package com.kamboji.quiver.widgets

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.kamboji.quiver.R
import com.kamboji.quiver.move.MoveFormat
import com.kamboji.quiver.move.MoveRecorder
import com.kamboji.quiver.move.MoveType
import com.kamboji.quiver.move.data.MoveDatabase
import com.kamboji.quiver.move.steps.Steps
import com.kamboji.quiver.ui.locale.displayName
import com.kamboji.quiver.ui.locale.tr
import com.kamboji.quiver.ui.shell.QuiverActivity
import com.kamboji.quiver.ui.shell.ShellCommand
import com.kamboji.quiver.ui.theme.AppKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

internal val WidgetOrange = ColorProvider(Color(0xFFFB923C))
private val WidgetTrack = ColorProvider(Color(0x33FFFFFF))

/**
 * Move at a glance: today's steps against the goal and the week so far; while
 * a recording runs, its live distance and time instead. Tap to open Move.
 */
class MoveWidget : GlanceAppWidget() {

    private data class Data(val steps: Long, val goal: Int, val weekKm: Double, val weekMin: Long, val weekTarget: Int)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = LocalDate.now()
        val db = MoveDatabase.get(context)
        val steps = db.steps().betweenOnce(today.toString(), today.plusDays(1).toString()).sumOf { it.steps }
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val week = db.dao().allFinished().filter { it.startedAt >= weekStart }
        val data = Data(steps, Steps.goal(context), week.sumOf { it.distanceM } / 1000, week.sumOf { it.movingMs } / 60_000, Steps.weeklyMinutes(context))
        // Collected, not read once: updateAll recomposes a live session without calling provideGlance again.
        provideContent { Content(context, data, MoveRecorder.live.collectAsState().value) }
    }

    @Composable
    private fun Content(context: Context, d: Data, live: MoveRecorder.Live?) {
        Column(
            GlanceModifier.fillMaxSize().background(WidgetBg).cornerRadius(24.dp).padding(14.dp)
                .clickable(actionStartActivity(openShellIntent(context, AppKey.Move))),
        ) {
            if (live != null) {
                Text(
                    (if (live.paused) tr(R.string.widget_move_paused) else tr(R.string.move_recording_x, live.type.displayName.lowercase())).uppercase(),
                    style = TextStyle(color = WidgetOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                )
                Spacer(GlanceModifier.height(4.dp))
                Text(MoveFormat.km(live.distanceM), style = TextStyle(color = WidgetText, fontSize = 26.sp, fontWeight = FontWeight.Bold))
                Text(
                    "${MoveFormat.duration(live.movingMs)} · ${MoveFormat.rate(live.type, live.distanceM, live.movingMs)}",
                    style = TextStyle(color = WidgetDim, fontSize = 12.sp),
                )
                return@Column
            }
            Text(tr(R.string.title_move).uppercase(), style = TextStyle(color = WidgetOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold))
            Spacer(GlanceModifier.height(4.dp))
            Text("%,d".format(d.steps), style = TextStyle(color = WidgetText, fontSize = 26.sp, fontWeight = FontWeight.Bold))
            Text(tr(R.string.widget_move_of_x_steps, "%,d".format(d.goal)), style = TextStyle(color = WidgetDim, fontSize = 12.sp))
            Spacer(GlanceModifier.height(8.dp))
            LinearProgressIndicator(
                progress = (d.steps.toFloat() / d.goal).coerceIn(0f, 1f),
                modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                color = WidgetOrange, backgroundColor = WidgetTrack,
            )
            Spacer(GlanceModifier.height(8.dp))
            Text(
                tr(R.string.widget_move_week_x_y_z, "%.1f".format(d.weekKm), d.weekMin, d.weekTarget),
                style = TextStyle(color = WidgetDim, fontSize = 12.sp),
            )
        }
    }
}

class MoveWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoveWidget()
}

/**
 * One tap to start a run, walk, ride or hike. It opens Quiver, which starts
 * the recording: Android only lets an app that's on screen begin tracking location.
 */
class MoveStartWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            Row(
                GlanceModifier.fillMaxSize().background(WidgetBg).cornerRadius(24.dp).padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MoveType.entries.forEachIndexed { i, t ->
                    if (i > 0) Spacer(GlanceModifier.width(6.dp))
                    Box(
                        GlanceModifier.defaultWeight().height(48.dp).cornerRadius(14.dp).background(ColorProvider(Color(0xFF1C2A35)))
                            .clickable(actionStartActivity(startIntent(context, t))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t.displayName, style = TextStyle(color = WidgetOrange, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                    }
                }
            }
        }
    }

    private fun startIntent(context: Context, type: MoveType): Intent =
        Intent(context, QuiverActivity::class.java)
            .setAction(ShellCommand.ACTION_START_MOVE)
            .putExtra(ShellCommand.EXTRA_MOVE_TYPE, type.name)
            // Distinct data per type so the four PendingIntents don't collapse into one.
            .setData(android.net.Uri.parse("quiver://move/start/${type.name}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

class MoveStartWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MoveStartWidget()
}
