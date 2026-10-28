package com.kamboji.quiver.ui.move

import androidx.compose.material.icons.outlined.Share
import androidx.compose.ui.graphics.toArgb
import com.kamboji.quiver.ui.components.QuiverModalSheet
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Explore
import com.kamboji.quiver.move.NewGround
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.filled.Close
import com.kamboji.quiver.ui.components.QvIconButton
import androidx.compose.foundation.layout.fillMaxHeight
import com.kamboji.quiver.move.PaceColours
import com.kamboji.quiver.ui.locale.trPlural

import com.kamboji.quiver.ui.locale.displayName

import com.kamboji.quiver.ui.locale.tr
import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.kamboji.quiver.move.steps.Steps
import com.kamboji.quiver.move.BestEfforts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kamboji.quiver.R
import com.kamboji.quiver.move.Fix
import com.kamboji.quiver.move.Gpx
import com.kamboji.quiver.move.MoveFormat
import com.kamboji.quiver.move.MovePrefs
import com.kamboji.quiver.move.MoveRecorder
import com.kamboji.quiver.move.MoveRecovery
import com.kamboji.quiver.move.MoveSummary
import com.kamboji.quiver.move.MoveType
import com.kamboji.quiver.move.WeekReport
import com.kamboji.quiver.move.Intervals
import androidx.compose.material.icons.outlined.Route
import com.kamboji.quiver.move.data.RouteEntity
import com.kamboji.quiver.move.Routes
import com.kamboji.quiver.move.TrackMath
import com.kamboji.quiver.move.TrackTuning
import com.kamboji.quiver.move.data.MoveDatabase
import com.kamboji.quiver.move.data.MoveEntity
import com.kamboji.quiver.move.data.PointEntity
import com.kamboji.quiver.ui.components.Pill
import com.kamboji.quiver.ui.components.QvToggle
import com.kamboji.quiver.ui.components.QvTopBar
import com.kamboji.quiver.ui.components.SectionLabel
import com.kamboji.quiver.ui.components.glass
import com.kamboji.quiver.ui.shell.QuiverState
import com.kamboji.quiver.ui.shell.ToastKind
import com.kamboji.quiver.ui.theme.Accents
import com.kamboji.quiver.ui.theme.AppKey
import com.kamboji.quiver.ui.theme.Display
import com.kamboji.quiver.ui.theme.Mono
import com.kamboji.quiver.ui.theme.Quiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters


/** Monday 00:00 this week, local time — the hub tile and "This week" both use it. */
fun startOfWeekMillis(): Long =
    LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

@Composable
fun MoveScreen(state: QuiverState) {
    val context = LocalContext.current
    val live by MoveRecorder.live.collectAsState()
    val finished by MoveRecorder.finished.collectAsState()
    var detailId by remember { mutableStateOf<Long?>(null) }
    var showActivity by remember { mutableStateOf(false) }
    var showHeatmap by remember { mutableStateOf(false) }
    var showRecords by remember { mutableStateOf(false) }
    var showPast by remember { mutableStateOf(false) }
    var showRoutes by remember { mutableStateOf(false) }
    val starter = rememberMoveStarter(state)
    // While recording, the live screen is on top; back drops to the rest of Move
    // (records, past activities…) with a bar to return, and a new recording comes back to it.
    var showLive by remember { mutableStateOf(true) }
    val recordingId = live?.moveId
    LaunchedEffect(recordingId) { if (recordingId != null) showLive = true }

    // Recording ended → open its summary, once.
    LaunchedEffect(finished) {
        finished?.let { detailId = it; MoveRecorder.finished.value = null }
    }
    // Close anything the OS killed mid-recording.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { MoveRecovery.finishOrphans(context); MoveRecovery.backfillBests(context) } }

    val current = live
    Box(Modifier.fillMaxSize()) {
    when {
        current != null && showLive -> LiveScreen(state, current) { showLive = false }
        detailId != null -> {
            BackHandler { detailId = null }
            DetailScreen(state, detailId!!, onRoutes = { detailId = null; showPast = false; showRecords = false; showRoutes = true }) { detailId = null }
        }
        showActivity -> ActivityScreen(onBack = { showActivity = false }) { detailId = it }
        showHeatmap -> HeatmapScreen { showHeatmap = false }
        showPast -> {
            BackHandler { showPast = false }
            PastActivitiesScreen(onBack = { showPast = false }) { detailId = it }
        }
        showRoutes -> {
            BackHandler { showRoutes = false }
            RoutesScreen(onBack = { showRoutes = false }, onOpen = { detailId = it }) { r ->
                if (live == null) starter(r.moveType, r.id, null) else state.toast(tr(R.string.routes_finish_first), ToastKind.Info)
            }
        }
        showRecords -> {
            BackHandler { showRecords = false }
            RecordsScreen(onBack = { showRecords = false }) { detailId = it }
        }
        else -> HomeScreen(state, onActivity = { showActivity = true }, onHeatmap = { showHeatmap = true }, onRecords = { showRecords = true }, onPast = { showPast = true }, onRoutes = { showRoutes = true }) { detailId = it }
    }
    if (current != null && !showLive) RecordingBar(current, Modifier.align(Alignment.BottomCenter)) { showLive = true }
    }
}

/** Asks for what recording needs (precise location; steps and notifications where they apply), then starts; optionally racing a route. */
@Composable
internal fun rememberMoveStarter(state: QuiverState): (MoveType, Long?, Intervals.Plan?) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<Triple<MoveType, Long?, Intervals.Plan?>?>(null) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val (type, route, plan) = pending ?: return@rememberLauncherForActivityResult
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true) MoveRecorder.start(context, type, route, plan)
        else state.toast(tr(R.string.move_precise_location_is_needed_to), ToastKind.Info)
    }
    return { type, route, plan ->
        pending = Triple(type, route, plan)
        permissions.launch(
            buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (type.countsSteps) add(Manifest.permission.ACTIVITY_RECOGNITION)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.toTypedArray(),
        )
    }
}

/** Shown across Move while a recording runs in the background: what's being recorded, tap to go back to it. */
@Composable
private fun RecordingBar(live: MoveRecorder.Live, modifier: Modifier, onOpen: () -> Unit) {
    val ac = Accents.Move
    Row(
        modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(56.dp).clip(RoundedCornerShape(16.dp))
            .background(ac.a).clickable(onClick = onOpen).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(if (live.paused) ac.on.copy(alpha = 0.4f) else Color(0xFFE5484D)))
        Text(
            (if (live.paused) tr(R.string.movesvc_paused_x, MoveFormat.km(live.distanceM)) else tr(R.string.move_recording_x, live.type.displayName.lowercase()) + " · " + MoveFormat.km(live.distanceM)),
            Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ac.on, maxLines = 1,
        )
        Text(MoveFormat.duration(live.movingMs), fontSize = 14.sp, fontFamily = Mono, color = ac.on)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, tr(R.string.move_back_to_recording), Modifier.size(20.dp), tint = ac.on)
    }
}

// ---------------------------------------------------------------- home

@Composable
private fun HomeScreen(state: QuiverState, onActivity: () -> Unit, onHeatmap: () -> Unit, onRecords: () -> Unit, onPast: () -> Unit, onRoutes: () -> Unit, onOpen: (Long) -> Unit) {
    val ac = Accents.Move
    val colors = Quiver.colors
    val context = LocalContext.current
    val prefs = remember { MovePrefs(context) }
    val dao = remember { MoveDatabase.get(context).dao() }
    // Null until the first read, so the empty states ("no records yet"…) don't flash while loading.
    val loaded by remember { dao.finished() }.collectAsState(null)
    val moves = loaded.orEmpty()
    var type by remember { mutableStateOf(prefs.lastType) }
    var weightDialog by remember { mutableStateOf(false) }
    var weight by remember { mutableStateOf(prefs.weightKg) }

    val starter = rememberMoveStarter(state)
    var plan by remember { mutableStateOf(Intervals.decode(prefs.workout)) }
    fun start() = starter(type, null, plan)
    // From the quick-start widget: pick the type and go (asking for permissions first if needed).
    LaunchedEffect(state.moveStartType) {
        val wanted = state.moveStartType ?: return@LaunchedEffect
        state.moveStartType = null
        val t = runCatching { MoveType.valueOf(wanted) }.getOrNull() ?: return@LaunchedEffect
        type = t
        prefs.lastType = t
        // The widget is a quick, free start: no workout.
        if (MoveRecorder.live.value == null) starter(t, null, null)
    }


    Column(Modifier.fillMaxSize()) {
        QvTopBar(stringResource(R.string.title_move), ac, onBack = { state.go(AppKey.Hub) })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 150.dp),
        ) {
            StepsCard(moves, onActivity)
            Spacer(Modifier.height(14.dp))

            // Start card (not while a recording is already running: the bar at the bottom leads back to it)
            val recordingNow by MoveRecorder.live.collectAsState()
            if (recordingNow == null) Column(Modifier.fillMaxWidth().glass(colors).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoveType.entries.forEach { t -> Pill(t.displayName, t == type, ac, { type = t }) }
                }
                Box(
                    Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
                        .background(Brush.linearGradient(listOf(ac.a, ac.b)))
                        .clickable { start() },
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = ac.on)
                        Text(
                            tr(R.string.move_start_x, type.displayName.lowercase()) + (plan?.let { " · " + MoveFormat.plan(it) } ?: ""),
                            color = ac.on, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        )
                    }
                }
                WorkoutPicker(plan) { plan = it; prefs.workout = it?.encode().orEmpty() }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.move_calories_use_x), Modifier.weight(1f), fontSize = 12.5.sp, color = colors.dim)
                    EditChip(tr(R.string.move_weight_x, "%.0f".format(weight))) { weightDialog = true }
                }
            }

            Spacer(Modifier.height(16.dp))
            if (loaded == null) return@Column
            WeekCard(moves)
            Records(moves, onRecords, onOpen)

            SectionLabel(tr(R.string.common_today), trailing = {
                if (moves.any { !it.auto && it.preview.isNotEmpty() }) Text(
                    tr(R.string.move_heatmap), color = ac.txt(colors.dark), fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onHeatmap).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            })
            // Home shows today; everything older is one tap away, grouped by day.
            val today = moves.filter { isToday(it.startedAt) }
            if (today.isEmpty()) {
                Text(
                    if (moves.isEmpty()) tr(R.string.move_no_activities_yet_pick_a) else tr(R.string.move_none_today),
                    fontSize = 13.sp, color = colors.dim, modifier = Modifier.padding(top = 6.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                today.forEach { m -> ActivityRow(m) { onOpen(m.id) } }
            }
            if (moves.size > today.size) {
                Spacer(Modifier.height(10.dp))
                NavButton(tr(R.string.move_past_activities_x, moves.size - today.size), onPast)
            }
            val routeCount by remember { MoveDatabase.get(context).routes().all() }.collectAsState(emptyList())
            if (moves.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                NavButton(if (routeCount.isEmpty()) tr(R.string.routes_title) else tr(R.string.routes_x, routeCount.size), onRoutes)
            }
        }
    }

    if (weightDialog) WeightDialog(weight, onDismiss = { weightDialog = false }) {
        prefs.weightKg = it
        weight = it
        weightDialog = false
    }
}

/**
 * Today's steps from the phone's step counter as a ring, the last 7 days'
 * goal rings, and the weekly active-minutes target — like Google Fit's home.
 */
@Composable
private fun StepsCard(moves: List<MoveEntity>, onOpen: () -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Steps.hasPermission(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        if (ok) Steps.start(context)
    }
    // The card always shows (goals, week, active minutes); without the step sensor or
    // permission the ring stays at zero and a row below explains how to turn it on.
    val chip = remember { Steps.hasChip(context) }
    val today = LocalDate.now()
    val dao = remember { MoveDatabase.get(context).steps() }
    val hours by remember { dao.between(today.minusDays(6).toString(), today.plusDays(1).toString()) }.collectAsState(emptyList())
    // Read the chip while the screen is open, so the count moves as you walk.
    LaunchedEffect(allowed) { while (allowed && chip) { Steps.sample(context); delay(30_000) } }
    val byDay = hours.groupBy { it.day }.mapValues { (_, v) -> v.sumOf { it.steps } }
    val now = byDay[today.toString()] ?: 0
    val goal = Steps.goal(context)
    val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val achieved = week.count { (byDay[it.toString()] ?: 0) >= goal }
    val weekStart = startOfWeekMillis()
    val activeMin = moves.filter { it.startedAt >= weekStart }.sumOf { it.movingMs } / 60_000
    val target = Steps.weeklyMinutes(context)

    Column(Modifier.fillMaxWidth().glass(colors).clickable(onClick = onOpen).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                Ring(now.toFloat() / goal, ac.a, colors.border, 10.dp, Modifier.fillMaxSize())
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%,d".format(now), fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text)
                    Text(tr(R.string.move_stat_steps), fontSize = 11.sp, color = colors.dim)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(R.string.steps_goal_x, "%,d".format(goal)), fontSize = 12.5.sp, color = colors.dim)
                Text(tr(R.string.steps_daily_goals, achieved), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    week.forEach { d ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Ring((byDay[d.toString()] ?: 0).toFloat() / goal, ac.a, colors.border, 3.dp, Modifier.size(20.dp))
                            Text(d.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()), fontSize = 9.5.sp, color = if (d == today) colors.text else colors.faint)
                        }
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(tr(R.string.steps_weekly_target), Modifier.weight(1f), fontSize = 12.5.sp, color = colors.dim)
                Text(tr(R.string.steps_weekly_x_of_y, activeMin, target), fontSize = 12.5.sp, fontFamily = Mono, color = colors.text)
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.border)) {
                Box(Modifier.fillMaxWidth((activeMin.toFloat() / target).coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(ac.a))
            }
        }
        if (!chip || !allowed) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (colors.flat) colors.bg else colors.surf2)
                .clickable(enabled = chip) { ask.launch(Manifest.permission.ACTIVITY_RECOGNITION) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (chip) tr(R.string.steps_enable) else tr(R.string.steps_no_sensor), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text(if (chip) tr(R.string.steps_enable_why) else tr(R.string.steps_no_sensor_why), fontSize = 12.sp, color = colors.dim, lineHeight = 16.sp)
            }
            if (chip) Text(tr(R.string.focus_enable), color = ac.txt(colors.dark), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Current personal records per activity type; tap one to open the activity it came from. */
@Composable
private fun Records(moves: List<MoveEntity>, onAll: () -> Unit, onOpen: (Long) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    // Home shows a taste: the fastest efforts for the type done most recently. Everything else is on Records.
    val type = moves.firstOrNull { !it.auto }?.moveType
    val records = type?.let { BestEfforts.records(it, moves) }.orEmpty()
    SectionLabel(tr(R.string.move_personal_records) + (type?.let { " · " + it.displayName } ?: ""), trailing = {
        if (records.isNotEmpty()) Text(
            tr(R.string.records_all), color = ac.txt(colors.dark), fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAll).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    })
    Spacer(Modifier.height(4.dp))
    if (records.isEmpty()) {
        Text(
            tr(R.string.move_no_records_yet), fontSize = 13.sp, color = colors.dim, lineHeight = 18.sp,
            modifier = Modifier.fillMaxWidth().glass(colors).padding(16.dp),
        )
    } else {
        val top = records.take(4)
        Column(Modifier.fillMaxWidth().glass(colors).padding(horizontal = 16.dp, vertical = 4.dp)) {
            top.forEachIndexed { i, (e, m) ->
                Row(Modifier.fillMaxWidth().height(44.dp).clickable { onOpen(m.id) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(BestEfforts.label(e.distanceM), Modifier.weight(1f), fontSize = 14.sp, color = colors.text)
                    Text(formatDate(m.startedAt).substringBefore(" ·"), fontSize = 12.sp, color = colors.faint, modifier = Modifier.padding(end = 12.dp))
                    Text(MoveFormat.duration(e.ms), fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = Mono, color = colors.text)
                }
                if (i < top.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

private val EXPLORE_GOALS = listOf(1, 2, 5, 10)

/** The weekly report card: this week against last, records broken, and the exploring goal. */
@Composable
private fun WeekCard(moves: List<MoveEntity>) {
    val colors = Quiver.colors
    val ac = Accents.Move
    if (moves.isEmpty()) return
    val context = LocalContext.current
    val prefs = remember { MovePrefs(context) }
    var goalKm by remember { mutableStateOf(prefs.exploreGoalKm) }
    val start = startOfWeekMillis()
    val previous = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).minusWeeks(1).toInstant().toEpochMilli()
    val ground = newGroundOf(moves)
    val r = remember(moves, ground) { WeekReport.of(moves, start, previous, Long.MAX_VALUE, ground) }
    SectionLabel(tr(R.string.move_this_week))
    Spacer(Modifier.height(4.dp))
    Column(Modifier.fillMaxWidth().glass(colors).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row {
            WeekStat(MoveFormat.km(r.week.distanceM), tr(R.string.move_stat_distance), WeekReport.change(r.week.distanceM, r.previous.distanceM), Modifier.weight(1f))
            WeekStat(MoveFormat.duration(r.week.movingMs), tr(R.string.move_moving_time), WeekReport.change(r.week.movingMs.toDouble(), r.previous.movingMs.toDouble()), Modifier.weight(1f))
            WeekStat(r.week.count.toString(), tr(R.string.move_week_activities), WeekReport.change(r.week.count.toDouble(), r.previous.count.toDouble()), Modifier.weight(1f))
        }
        Text(
            listOfNotNull(
                tr(R.string.move_week_active_days_x, r.week.activeDays),
                r.records.takeIf { it > 0 }?.let { tr(R.string.move_week_records_x, it) },
                r.week.climbM.takeIf { it >= 1 }?.let { tr(R.string.move_week_climb_x, "%.0f".format(it)) },
            ).joinToString(" · "),
            fontSize = 12.5.sp, color = colors.dim, lineHeight = 17.sp,
        )
        // Exploring goal: new ground this week; tap to change the target.
        if (r.newGroundM != null) {
            val goal = goalKm
            var picking by remember { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr(R.string.move_explore_goal), fontSize = 12.5.sp, color = colors.dim)
                        Text(tr(R.string.move_explore_x_of_y, "%.1f".format(r.newGroundM / 1000), goal), fontSize = 12.5.sp, fontFamily = Mono, color = colors.text)
                    }
                    Box {
                        EditChip(tr(R.string.move_goal_x_km, goal)) { picking = true }
                        androidx.compose.material3.DropdownMenu(picking, { picking = false }, containerColor = colors.surf) {
                            EXPLORE_GOALS.forEach { km ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(tr(R.string.move_goal_x_km, km), color = if (km == goal) ac.txt(colors.dark) else colors.text, fontWeight = if (km == goal) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = { goalKm = km; prefs.exploreGoalKm = km; picking = false },
                                )
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.border)) {
                    Box(Modifier.fillMaxWidth((r.newGroundM / 1000 / goal).toFloat().coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(ac.a))
                }
            }
        }
        if (r.previous.count > 0) Text(
            tr(R.string.move_week_last_x_y, MoveFormat.km(r.previous.distanceM), r.previous.count),
            fontSize = 12.sp, color = colors.faint,
        )
    }
    Spacer(Modifier.height(16.dp))
}

/** A full-width row that leads to another page of Move. */
@Composable
private fun NavButton(label: String, onClick: () -> Unit) {
    val colors = Quiver.colors
    Row(
        Modifier.fillMaxWidth().height(48.dp).glass(colors, RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.dim)
    }
}

/** A small outlined button with a pencil, for values you can change in place. */
@Composable
internal fun EditChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.Edit, onClick: () -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.heightIn(min = 36.dp).clip(shape).background(ac.glow.copy(alpha = 0.10f))
            .border(1.dp, ac.txt(colors.dark).copy(alpha = 0.5f), shape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ac.txt(colors.dark))
        Icon(icon, null, Modifier.size(14.dp), tint = ac.txt(colors.dark))
    }
}

@Composable
private fun WeekStat(value: String, label: String, change: Int?, modifier: Modifier) {
    val colors = Quiver.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text)
        Text(label, fontSize = 11.sp, color = colors.dim)
        if (change != null) Text(
            (if (change >= 0) "▲ " else "▼ ") + "${kotlin.math.abs(change)}%",
            fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
            color = if (change >= 0) Accents.Move.txt(colors.dark) else colors.faint,
        )
    }
}

/** A progress ring; a second lap past the goal draws over the first. */
@Composable
private fun Ring(progress: Float, color: Color, track: Color, width: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val inset = width.toPx() / 2
        val box = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset)
        val at = Offset(inset, inset)
        drawArc(track, 0f, 360f, false, at, box, style = stroke)
        if (progress > 0) drawArc(color, -90f, 360f * progress.coerceAtMost(1f), false, at, box, style = stroke)
    }
}

private fun isToday(at: Long): Boolean =
    Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()

/** Every activity, newest first, under a heading per day. */
@Composable
private fun PastActivitiesScreen(onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val colors = Quiver.colors
    val context = LocalContext.current
    val moves by remember { MoveDatabase.get(context).dao().finished() }.collectAsState(emptyList())
    val byDay = moves.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
    val today = LocalDate.now()
    Column(Modifier.fillMaxSize()) {
        QvTopBar(tr(R.string.move_past_activities), Accents.Move, onBack = onBack)
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            byDay.forEach { (day, list) ->
                item(key = day.toString()) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (day) {
                                today -> tr(R.string.common_today)
                                today.minusDays(1) -> tr(R.string.move_yesterday)
                                else -> day.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy"))
                            },
                            Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.text,
                        )
                        Text(MoveFormat.km(list.sumOf { it.distanceM }), fontSize = 13.sp, fontFamily = Mono, color = colors.dim)
                    }
                }
                items(list, key = { it.id }) { m -> ActivityRow(m) { onOpen(m.id) } }
            }
        }
    }
}

@Composable
private fun ActivityRow(m: MoveEntity, onClick: () -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    Row(
        // Auto-detected activities have no route to open.
        Modifier.fillMaxWidth().glass(colors).then(if (m.auto) Modifier else Modifier.clickable(onClick = onClick)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RouteThumb(
            MoveSummary.parsePreview(m.preview), ac.txt(colors.dark),
            Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)).background(if (colors.flat) colors.surf2 else ac.a.copy(alpha = 0.10f)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(MoveSummary.title(m.moveType, m.startedAt), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Text(formatDate(m.startedAt), fontSize = 12.sp, color = colors.dim)
            Text(
                if (m.auto) tr(R.string.steps_auto_row, MoveFormat.duration(m.movingMs), "%,d".format(m.steps))
                else "${MoveFormat.km(m.distanceM)} · ${MoveFormat.duration(m.movingMs)} · ${MoveFormat.rate(m.moveType, m.distanceM, m.movingMs)}",
                fontSize = 12.5.sp, fontWeight = FontWeight.Medium, fontFamily = Mono, color = colors.text,
            )
        }
    }
}

// ---------------------------------------------------------------- live

@Composable
private fun LiveScreen(state: QuiverState, live: MoveRecorder.Live, onBack: () -> Unit) {
    val ac = Accents.Move
    val colors = Quiver.colors
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var confirmDiscard by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }

    Column(Modifier.fillMaxSize()) {
        // Back leaves the recording running and shows the rest of Move.
        BackHandler(onBack = onBack)
        QvTopBar(
            if (live.paused) tr(R.string.move_paused_x, live.type.displayName) else tr(R.string.move_recording_x, live.type.displayName.lowercase()),
            ac, onBack = onBack, trailing = { GpsBadge(live.accuracyM) },
        )
        val mapModifier = Modifier.fillMaxWidth().height(260.dp).padding(horizontal = 20.dp).clip(RoundedCornerShape(20.dp))
        // Before the first fix there's nowhere to centre the map: say so rather than show empty ocean tiles.
        if (live.track.isEmpty() && live.ghost == null) Box(mapModifier.background(if (colors.flat) colors.surf2 else ac.a.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.Explore, null, Modifier.size(28.dp), tint = ac.iconColor(colors.dark))
                Text(tr(R.string.move_finding_location), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text(tr(R.string.move_finding_location_sub), fontSize = 12.sp, color = colors.dim)
            }
        } else MoveMap(
            live.track, follow = true, accent = ac.a, dark = colors.dark,
            modifier = mapModifier,
            guide = live.ghost?.path, ghost = live.ghost?.at,
        )
        live.ghost?.let { g -> GhostBar(g, live) }
        live.interval?.let { IntervalBar(it) }
        Column(
            Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("%.2f".format(live.distanceM / 1000), fontSize = 64.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text, letterSpacing = (-2).sp)
            Text(tr(R.string.move_kilometres), fontSize = 13.sp, color = colors.dim)
            Spacer(Modifier.height(18.dp))
            Column(Modifier.fillMaxWidth().glass(colors).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigStat(MoveFormat.duration(live.movingMs), tr(R.string.move_moving_time), Modifier.weight(1f))
                    BigStat(
                        if (live.type == MoveType.Ride) MoveFormat.speed((live.speedMps ?: 0.0) * 3.6)
                        else MoveFormat.pace(live.speedMps?.takeIf { it >= live.type.pauseSpeedMps }?.let { (1000 / it).toLong() }),
                        if (live.type == MoveType.Ride) tr(R.string.move_stat_speed) else tr(R.string.move_current_pace),
                        Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (live.type.countsSteps) BigStat("%,d".format(live.steps), tr(R.string.move_stat_steps), Modifier.weight(1f))
                    else BigStat(MoveFormat.duration(now - live.startedAt), tr(R.string.move_stat_elapsed), Modifier.weight(1f))
                    BigStat(tr(R.string.unit_m, "%.0f".format(live.elevationGainM)), tr(R.string.move_stat_climb), Modifier.weight(1f))
                    live.heartRate?.let { BigStat("$it", tr(R.string.move_stat_bpm), Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.fillMaxWidth().padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(
                if (live.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                if (live.paused) tr(R.string.move_resume) else tr(R.string.move_pause),
                // Glass: coloured Pause, pink Finish (original). Flat themes: quiet Pause, accent Finish.
                if (colors.flat) colors.surf else ac.a, if (colors.flat) colors.text else Color.White,
            ) { if (live.paused) MoveRecorder.resume(context) else MoveRecorder.pause(context) }
            RoundButton(
                Icons.Filled.Stop, tr(R.string.move_finish),
                if (colors.flat) ac.a else Color(0xFFFB7185), if (colors.flat) ac.on else Color.White,
            ) { MoveRecorder.finish(context) }
        }
        Text(
            tr(R.string.move_discard), fontSize = 12.sp, color = colors.faint,
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 20.dp).clickable { confirmDiscard = true },
        )
    }

    if (confirmDiscard) ConfirmDialog(
        tr(R.string.move_discard_this_x, live.type.displayName.lowercase()), tr(R.string.move_it_won_t_be_saved), tr(R.string.move_discard),
        onDismiss = { confirmDiscard = false },
    ) { confirmDiscard = false; MoveRecorder.discard(context) }
}

/** The interval workout: which rep, work or rest, and what's left of it. */
@Composable
private fun IntervalBar(s: Intervals.Status) {
    val colors = Quiver.colors
    val ac = Accents.Move
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp).clip(RoundedCornerShape(14.dp))
            .background(if (s.working && !s.done) ac.a else colors.surf).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            MoveFormat.interval(s), Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Mono,
            color = if (s.working && !s.done) ac.on else colors.text,
        )
    }
}

/** Racing a route: the gap to your best attempt, green ahead and red behind. */
@Composable
private fun GhostBar(g: MoveRecorder.GhostLive, live: MoveRecorder.Live) {
    val colors = Quiver.colors
    val gap = g.gapMs?.takeIf { live.distanceM >= 20 }
    val tint = when {
        gap == null -> colors.dim
        gap >= 0 -> Color(0xFF22C55E)
        else -> Color(0xFFE5484D)
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp).glass(colors, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
        Column(Modifier.weight(1f)) {
            Text(tr(R.string.routes_racing_x, g.route), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1)
            if (gap == null) Text(
                when {
                    g.bestMs == null -> tr(R.string.routes_first_attempt)
                    g.gapMs == null -> tr(R.string.routes_ghost_finished)
                    else -> tr(R.string.routes_time_to_beat_x, MoveFormat.duration(g.bestMs))
                },
                fontSize = 12.sp, color = colors.dim,
            )
        }
        if (gap != null) Text(MoveFormat.gap(gap), fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = tint)
    }
}

@Composable
private fun GpsBadge(accuracyM: Float?) {
    val colors = Quiver.colors
    // Only speak up when it matters: a good fix needs no badge.
    val (label, color) = when {
        accuracyM == null -> tr(R.string.move_finding_gps) to colors.faint
        accuracyM <= TrackTuning.MAX_ACCURACY_M -> return
        else -> tr(R.string.move_weak_gps) to Color(0xFFFB7185)
    }
    Row(
        Modifier.clip(RoundedCornerShape(100.dp)).background(color.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

// ---------------------------------------------------------------- detail

@Composable
private fun DetailScreen(state: QuiverState, id: Long, onRoutes: () -> Unit, onBack: () -> Unit) {
    val ac = Accents.Move
    val colors = Quiver.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { MoveDatabase.get(context).dao() }
    var confirmDelete by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var fullAction by remember { mutableStateOf<FullAction?>(null) }

    val loaded by produceState<Pair<MoveEntity, List<PointEntity>>?>(null, id) {
        value = withContext(Dispatchers.IO) { dao.byId(id)?.let { it to dao.points(id) } }
    }
    val (move, points) = loaded ?: run {
        Column(Modifier.fillMaxSize()) { QvTopBar(stringResource(R.string.title_move), ac, onBack = onBack) }
        return
    }
    val type = move.moveType
    val title = MoveSummary.title(type, move.startedAt)
    val track = remember(points) { MoveSummary.replay(type, points).track }
    val allMoves by remember { dao.finished() }.collectAsState(emptyList())

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            // Raw fixes (only the hopeless ones dropped): Strava then smooths them itself, like its own recordings.
            val raw = points.map { it.toFix() }.filter { it.accM <= TrackTuning.MAX_ACCURACY_M }
            runCatching {
                context.contentResolver.openOutputStream(uri)!!.use { it.write(Gpx.write(title, type, raw).toByteArray()) }
            }.onSuccess { withContext(Dispatchers.Main) { state.toast(tr(R.string.move_gpx_saved)) } }
                .onFailure { withContext(Dispatchers.Main) { state.toast(tr(R.string.move_export_failed), ToastKind.Error) } }
        }
    }

    Column(Modifier.fillMaxSize()) {
        QvTopBar(
            title, ac, onBack = onBack, subtitle = formatDate(move.startedAt),
            trailing = { if (track.size > 1) QvIconButton(Icons.Outlined.Share, { sharing = true }, contentDescription = tr(R.string.move_share)) },
        )
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 150.dp)) {
            if (track.size > 1) {
                RouteWithReplay(move, track, BestEfforts.prs(move, allMoves), fullAction) { fullAction = null }
                Spacer(Modifier.height(12.dp))
            }
            Column(Modifier.fillMaxWidth().glass(colors).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Stat(MoveFormat.km(move.distanceM), tr(R.string.move_stat_distance), Modifier.weight(1f))
                    Stat(MoveFormat.duration(move.movingMs), tr(R.string.move_moving_time), Modifier.weight(1f))
                    Stat(MoveFormat.rate(type, move.distanceM, move.movingMs), if (type == MoveType.Ride) tr(R.string.move_avg_speed) else tr(R.string.move_avg_pace), Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    Stat(tr(R.string.unit_m, "%.0f".format(move.elevationGainM)), tr(R.string.move_stat_climb), Modifier.weight(1f))
                    Stat(MoveFormat.duration(move.elapsedMs), tr(R.string.move_stat_elapsed), Modifier.weight(1f))
                    Stat(if (move.steps > 0) "${move.steps}" else "${move.calories}", if (move.steps > 0) tr(R.string.move_stat_steps) else tr(R.string.move_stat_kcal), Modifier.weight(1f))
                }
                if (move.steps > 0) Text(tr(R.string.move_x_kcal, move.calories), fontSize = 12.sp, color = colors.dim)
            }

            // New ground: how much of this route no earlier activity (of any kind) had covered.
            val newGround by produceState<Double?>(null, move.id) {
                value = withContext(Dispatchers.IO) {
                    val visited = HashSet<Long>()
                    dao.allFinished().filter { !it.auto && it.startedAt < move.startedAt }.forEach { m ->
                        visited += NewGround.cells(dao.points(m.id).map { it.toFix() }.filter { it.accM <= TrackTuning.MAX_ACCURACY_M })
                    }
                    NewGround.newMetres(track, visited)
                }
            }
            newGround?.takeIf { move.distanceM > 0 && track.size > 1 }?.let { m ->
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().glass(colors).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Outlined.Explore, null, Modifier.size(20.dp), tint = ac.iconColor(colors.dark))
                    Text(tr(R.string.move_new_ground), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                    if (m < 50) Text(tr(R.string.move_new_ground_none), fontSize = 13.sp, color = colors.dim)
                    else Text(
                        tr(R.string.move_new_ground_x_y, MoveFormat.km(m), (m / move.distanceM * 100).toInt().coerceIn(0, 100)),
                        fontSize = 13.sp, fontFamily = Mono, color = colors.text,
                    )
                }
            }

            // Routes: where this sits on a saved route it follows, or save it as one.
            if (!move.auto && track.size > 1) {
                val routes by remember { MoveDatabase.get(context).routes().all() }.collectAsState(emptyList())
                var naming by remember { mutableStateOf(false) }
                val on = remember(routes, allMoves, move) {
                    routes.firstNotNullOfOrNull { r ->
                        val attempts = Routes.attempts(r.points, r.distanceM, r.moveType, allMoves)
                        attempts.indexOfFirst { it.id == move.id }.takeIf { it >= 0 }?.let { Triple(r, it + 1, attempts.size) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().glass(colors).clickable { if (on != null) onRoutes() else naming = true }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(Icons.Outlined.Route, null, Modifier.size(20.dp), tint = ac.iconColor(colors.dark))
                    if (on != null) {
                        Text(tr(R.string.routes_title), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                        Text(tr(R.string.routes_on_x_rank_y_z, on.first.name, on.second, on.third), fontSize = 13.sp, color = colors.text)
                    } else {
                        Text(tr(R.string.routes_save), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ac.txt(colors.dark))
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.dim)
                }
                if (naming) NameDialog(tr(R.string.routes_name), title, onDismiss = { naming = false }) { name ->
                    naming = false
                    scope.launch(Dispatchers.IO) {
                        MoveDatabase.get(context).routes().insert(
                            RouteEntity(name = name, type = move.type, distanceM = move.distanceM, path = MoveSummary.preview(track), createdAt = System.currentTimeMillis(), fromMoveId = move.id),
                        )
                        withContext(Dispatchers.Main) { state.toast(tr(R.string.routes_saved)) }
                    }
                }
            }

            val efforts = remember(move) { BestEfforts.decode(move.bests) }
            if (efforts.isNotEmpty()) {
                val prs = remember(move, allMoves) { BestEfforts.prs(move, allMoves).associateBy { it.effort.distanceM } }
                Spacer(Modifier.height(18.dp))
                SectionLabel(tr(R.string.move_best_efforts))
                Spacer(Modifier.height(4.dp))
                Column(Modifier.fillMaxWidth().glass(colors).padding(horizontal = 16.dp, vertical = 2.dp)) {
                    efforts.forEachIndexed { i, e ->
                        val pr = prs[e.distanceM]
                        Row(Modifier.height(42.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(BestEfforts.label(e.distanceM), Modifier.weight(1f), fontSize = 14.sp, color = colors.text)
                            if (pr != null) {
                                Text(
                                    "PR", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ac.on,
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(ac.a).padding(horizontal = 7.dp, vertical = 3.dp),
                                )
                                Text(
                                    if (pr.previousMs != null) tr(R.string.move_was_x, MoveFormat.duration(pr.previousMs)) else tr(R.string.move_pr_first),
                                    fontSize = 12.sp, color = colors.dim,
                                )
                            }
                            Text(MoveFormat.duration(e.ms), fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = Mono, color = colors.text)
                        }
                        if (i < efforts.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
                    }
                }
            }

            val laps = remember(move) { Intervals.decodeLaps(move.laps) }
            Intervals.decode(move.workout)?.takeIf { laps.isNotEmpty() }?.let { p ->
                Spacer(Modifier.height(18.dp))
                SectionLabel(tr(R.string.workout_section), trailing = { Text(MoveFormat.plan(p), fontSize = 12.5.sp, fontFamily = Mono, color = colors.dim) })
                Spacer(Modifier.height(4.dp))
                Column(Modifier.fillMaxWidth().glass(colors).padding(horizontal = 16.dp, vertical = 4.dp)) {
                    val fastest = laps.minOf { if (p.workM != null) it.ms.toDouble() else -it.metres }
                    laps.forEachIndexed { i, lap ->
                        val best = (if (p.workM != null) lap.ms.toDouble() else -lap.metres) == fastest && laps.size > 1
                        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(tr(R.string.workout_rep_n, i + 1), Modifier.weight(1f), fontSize = 14.sp, color = colors.text)
                            Text(
                                MoveFormat.rate(type, lap.metres, lap.ms), fontSize = 13.sp, fontFamily = Mono, color = colors.dim,
                                modifier = Modifier.padding(end = 14.dp),
                            )
                            Text(
                                if (p.workM != null) MoveFormat.duration(lap.ms) else "%.0f m".format(lap.metres), fontSize = 14.sp,
                                fontWeight = if (best) FontWeight.Bold else FontWeight.Medium, fontFamily = Mono,
                                color = if (best) ac.txt(colors.dark) else colors.text,
                            )
                        }
                    }
                }
            }

            val heart = remember(points) { points.mapNotNull { it.hr } }
            if (heart.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                SectionLabel(tr(R.string.move_heart_rate))
                Spacer(Modifier.height(4.dp))
                Column(Modifier.fillMaxWidth().glass(colors).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Stat("${heart.average().toInt()}", tr(R.string.move_avg_bpm), Modifier.weight(1f))
                        Stat("${heart.max()}", tr(R.string.move_max_bpm), Modifier.weight(1f))
                    }
                    val series = remember(points) { heartProfile(points) }
                    if (series.size > 1) RouteChart(series, Color(0xFFE5484D), { tr(R.string.move_bpm_x, it.toInt()) }, Modifier.fillMaxWidth())
                }
            }

            if (move.splits.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                SectionLabel(tr(R.string.move_splits))
                Splits(move.splits, type)
            }

            val paces = remember(track) { PaceColours.profile(track, maxOf(50.0, move.distanceM / 40)) }
            if (paces.size > 2) {
                Spacer(Modifier.height(18.dp))
                SectionLabel(if (type == MoveType.Ride) tr(R.string.move_speed_chart) else tr(R.string.move_pace_chart))
                Spacer(Modifier.height(4.dp))
                val avgMps = move.distanceM / (move.movingMs / 1000.0).coerceAtLeast(1.0)
                val paceLabel: (Double) -> String = { mps ->
                    if (type == MoveType.Ride) MoveFormat.speed(mps * 3.6) else MoveFormat.pace((1000 / mps).toLong())
                }
                RouteChart(
                    paces, ac.txt(colors.dark), paceLabel, Modifier.fillMaxWidth().glass(colors).padding(14.dp),
                    reference = avgMps, referenceLabel = tr(R.string.move_pace_chart_avg, paceLabel(avgMps)), trim = true,
                )
            }

            val profile = remember(track) { elevationProfile(track) }
            if (profile.size > 2) {
                Spacer(Modifier.height(18.dp))
                SectionLabel(tr(R.string.move_elevation))
                Spacer(Modifier.height(4.dp))
                // Without a barometer some phones report one fixed GPS altitude: say so rather than draw a flat line.
                if (profile.maxOf { it.second } - profile.minOf { it.second } < 1.0) Text(
                    tr(R.string.move_no_elevation), fontSize = 13.sp, color = colors.dim, lineHeight = 18.sp,
                    modifier = Modifier.fillMaxWidth().glass(colors).padding(16.dp),
                )
                else RouteChart(profile, ac.txt(colors.dark), { tr(R.string.unit_m, "%.0f".format(it)) }, Modifier.fillMaxWidth().glass(colors).padding(14.dp))
            }

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(tr(R.string.move_export_gpx), false, ac, { exporter.launch("${title.replace(' ', '-')}-${LocalDate.now()}.gpx") })
                Pill(tr(R.string.move_delete), false, Accents.Expenses, { confirmDelete = true })
            }
            Text(
                tr(R.string.move_gpx_opens_in_strava_google),
                fontSize = 11.5.sp, color = colors.faint, lineHeight = 15.sp, modifier = Modifier.padding(top = 10.dp),
            )
        }
    }

    if (sharing) ShareSheet(move, track, onDismiss = { sharing = false }) { fullAction = it }
        if (confirmDelete) ConfirmDialog(tr(R.string.move_delete_this_activity), tr(R.string.move_its_route_and_stats_are), tr(R.string.move_delete), onDismiss = { confirmDelete = false }) {
        confirmDelete = false
        scope.launch {
            withContext(Dispatchers.IO) { dao.delete(id) }
            state.toast(tr(R.string.move_activity_deleted), ToastKind.Error)
            onBack()
        }
    }
}

/**
 * The route coloured by pace, with a Replay that redraws it over ~15 s. When
 * the replay passes the point where a PR was set, it says so.
 */
@Composable
private fun RouteWithReplay(move: MoveEntity, track: List<Fix>, prs: List<BestEfforts.Pr>, fullAction: FullAction?, onFullDone: () -> Unit) {
    val ac = Accents.Move
    val colors = Quiver.colors
    val replay = rememberReplay(track, prs)
    var fullScreen by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(20.dp))) {
        MoveMap(track, follow = false, accent = ac.a, dark = colors.dark, modifier = Modifier.fillMaxSize(), paceColours = true, replayAt = replay.at)
        // The small map doesn't take gestures (the page scrolls over it); a tap opens it full screen.
        if (replay.at == null) Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { fullScreen = true }
                .semantics { contentDescription = tr(R.string.move_open_map) },
        )
        ReplayOverlay(replay)
    }
    if (fullScreen || fullAction != null) FullMap(move, track, prs, fullAction, onClose = { fullScreen = false; onFullDone() })
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        ReplayButton(replay)
        Spacer(Modifier.weight(1f))
        PaceLegend()
    }
}

@Composable
private fun ReplayButton(replay: ReplayState) {
    Pill(
        when { replay.playing -> tr(R.string.move_replay_stop); replay.progress != null -> tr(R.string.move_replay_resume); else -> tr(R.string.move_replay) },
        replay.playing, Accents.Move, { replay.toggle() },
    )
}

@Composable
private fun PaceLegend() {
    val ac = Accents.Move
    val colors = Quiver.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(tr(R.string.move_pace_slower), fontSize = 11.sp, color = colors.dim)
        Box(Modifier.width(54.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Brush.horizontalGradient(listOf(ac.a.copy(alpha = 0.25f), ac.a))))
        Text(tr(R.string.move_pace_faster), fontSize = 11.sp, color = colors.dim)
    }
}

/** What the full-screen map should do as it opens, when the share sheet sends there. */
private enum class FullAction { Map, Video }

/**
 * How to share an activity: the trail alone on a story card, the trail as a
 * transparent sticker to put over a photo, the map with the route, or the
 * replay as a video. The pick and the stats switch are remembered.
 */
@Composable
private fun ShareSheet(move: MoveEntity, track: List<Fix>, onDismiss: () -> Unit, openFull: (FullAction) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    val context = LocalContext.current
    val prefs = remember { MovePrefs(context) }
    var style by remember { mutableStateOf(prefs.shareStyle) }
    var stats by remember { mutableStateOf(prefs.shareStats) }
    val scope = rememberCoroutineScope()
    val accent = ac.a.toArgb()
    QuiverModalSheet(onDismiss) { hide ->
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.move_share), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = Display, color = colors.text)
            listOf(
                "card" to (R.string.move_share_card to R.string.move_share_card_sub),
                "sticker" to (R.string.move_share_sticker to R.string.move_share_sticker_sub),
                "map" to (R.string.move_share_map to R.string.move_share_map_sub),
                "video" to (R.string.move_share_video to R.string.move_share_video_sub),
            ).forEach { (key, labels) ->
                val on = style == key
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .border(1.dp, if (on) ac.txt(colors.dark) else colors.border, RoundedCornerShape(14.dp))
                        .background(if (on) ac.a.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { style = key }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(tr(labels.first), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                        Text(tr(labels.second), fontSize = 12.sp, color = colors.dim)
                    }
                }
            }
            if (style == "card" || style == "sticker") Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.move_share_stats), Modifier.weight(1f), fontSize = 14.sp, color = colors.text)
                QvToggle(stats, { stats = !stats }, ac)
            }
            Box(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(ac.a).clickable {
                    prefs.shareStyle = style
                    prefs.shareStats = stats
                    when (style) {
                        "map" -> { hide(); openFull(FullAction.Map) }
                        "video" -> { hide(); openFull(FullAction.Video) }
                        else -> scope.launch {
                            val bmp = withContext(Dispatchers.Default) { ShareImage.trail(context, move, track, accent, sticker = style == "sticker", stats = stats) }
                            withContext(Dispatchers.IO) { ShareImage.share(context, bmp, "quiver-${style}-${move.id}") }
                            hide()
                        }
                    }
                },
                contentAlignment = Alignment.Center,
            ) { Text(tr(R.string.move_share), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = ac.on) }
        }
    }
}

/**
 * The route on a full-screen map: pinch and pan, place names on to zoom in
 * further, the flyover replay, and Save video — which plays the replay once
 * with the controls hidden and records it to Movies/Quiver.
 */
@Composable
private fun FullMap(move: MoveEntity, track: List<Fix>, prs: List<BestEfforts.Pr>, action: FullAction?, onClose: () -> Unit) {
    val ac = Accents.Move
    val colors = Quiver.colors
    val context = LocalContext.current
    var labels by remember { mutableStateOf(MovePrefs(context).mapLabels) }
    val replay = rememberReplay(track, prs)
    var recording by remember { mutableStateOf(false) }
    var shareVideo by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { if (!recording) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        // Shares the map as it looks now, with the buttons hidden for the moment of the picture.
        suspend fun shareMap() {
            window ?: return
            capturing = true
            delay(250)
            val shot = ReplayVideo.snapshot(window)
            capturing = false
            if (shot != null) withContext(Dispatchers.IO) { ShareImage.share(context, shot, "quiver-map-${move.id}") }
        }
        // Opened from the share sheet: give the map a moment to load its tiles, then share.
        LaunchedEffect(action) {
            when (action) {
                FullAction.Map -> { delay(3_500); shareMap() }
                FullAction.Video -> { delay(2_000); shareVideo = true; recording = true }
                null -> Unit
            }
        }
        LaunchedEffect(recording) {
            if (!recording || window == null) return@LaunchedEffect
            replay.restart()
            var endedAt = 0L
            val title = MoveSummary.title(move.moveType, move.startedAt)
            val uri = ReplayVideo.record(context, window, "Quiver ${title} ${java.time.LocalDate.now()}") {
                // Keep a beat on the finished route before stopping.
                if (replay.ended && endedAt == 0L) endedAt = System.currentTimeMillis()
                endedAt != 0L && System.currentTimeMillis() - endedAt > 1_500 || !replay.playing && !replay.ended
            }
            recording = false
            if (uri != null && shareVideo) { shareVideo = false; ShareImage.send(context, uri, "video/mp4"); return@LaunchedEffect }
            android.widget.Toast.makeText(
                context,
                if (uri != null) tr(R.string.move_video_saved) else tr(R.string.move_video_failed),
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
        Box(Modifier.fillMaxSize().background(colors.bg)) {
            MoveMap(track, follow = false, accent = ac.a, dark = colors.dark, modifier = Modifier.fillMaxSize(), paceColours = true, replayAt = replay.at, labels = labels)
            ReplayOverlay(replay, top = if (recording) 16.dp else 76.dp)
            // Controls stay out of the saved video and shared pictures.
            if (!recording && !capturing) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QvIconButton(Icons.Filled.Close, onClose, contentDescription = tr(R.string.calendar_close))
                    Spacer(Modifier.weight(1f))
                    val scope = rememberCoroutineScope()
                    QvIconButton(Icons.Outlined.Share, { scope.launch { shareMap() } }, contentDescription = tr(R.string.move_share))
                    Row(
                        Modifier.height(40.dp).glass(colors, RoundedCornerShape(12.dp)).clickable { labels = !labels }.padding(start = 12.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(tr(R.string.move_place_names), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = colors.text)
                        QvToggle(labels, { labels = !labels }, ac)
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp)
                        .glass(colors, RoundedCornerShape(18.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ReplayButton(replay)
                    Pill(tr(R.string.move_save_video), false, ac, { replay.playing = false; replay.progress = null; recording = true })
                    Spacer(Modifier.weight(1f))
                    PaceLegend()
                }
            }
        }
    }
}

@Composable
private fun Splits(splits: List<Long>, type: MoveType) {
    val colors = Quiver.colors
    val ac = Accents.Move
    val fastest = splits.min()
    Column(Modifier.fillMaxWidth().glass(colors, RoundedCornerShape(20.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        splits.forEachIndexed { i, ms ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${i + 1}", fontSize = 12.sp, fontFamily = Mono, color = colors.dim, modifier = Modifier.width(22.dp))
                Box(Modifier.weight(1f).height(10.dp)) {
                    // Faster split → longer bar, like Strava.
                    Box(
                        Modifier.fillMaxWidth((fastest.toFloat() / ms).coerceIn(0.15f, 1f)).height(10.dp)
                            .clip(RoundedCornerShape(5.dp)).background(if (ms == fastest) ac.a else ac.a.copy(alpha = 0.45f)),
                    )
                }
                Text(
                    if (type == MoveType.Ride) MoveFormat.speed(3600.0 / (ms / 1000.0)) else MoveFormat.pace(ms / 1000),
                    fontSize = 12.sp, fontFamily = Mono, color = colors.text,
                )
            }
        }
    }
}

/** (cumulative distance m, altitude m) along the cleaned track. */
/** Heart rate against distance along the activity, from the points that carry it. */
private fun heartProfile(points: List<PointEntity>): List<Pair<Double, Double>> {
    var d = 0.0
    var last: PointEntity? = null
    return points.mapNotNull { p ->
        last?.let { d += TrackMath.distanceM(it.lat, it.lon, p.lat, p.lon).takeIf { m -> m < 500 } ?: 0.0 }
        last = p
        p.hr?.let { d to it.toDouble() }
    }
}

private fun elevationProfile(track: List<Fix>): List<Pair<Double, Double>> {
    var d = 0.0
    return track.zipWithNext().mapNotNull { (a, b) ->
        d += TrackMath.distanceM(a, b)
        b.altM?.let { d to it }
    }
}

/**
 * A value along the route (pace, elevation): filled line, the extremes on the
 * right, an optional dashed [reference] (the average), and touch to read it —
 * the finger's spot shows its distance and value until the next touch.
 */
@Composable
private fun RouteChart(
    points: List<Pair<Double, Double>>,
    color: Color,
    label: (Double) -> String,
    modifier: Modifier,
    reference: Double? = null,
    referenceLabel: String? = null,
    trim: Boolean = false,
) {
    val colors = Quiver.colors
    val sorted = points.map { it.second }.sorted()
    // Pace trims the extremes so one GPS hiccup doesn't flatten everything else.
    val lo = if (trim) sorted[(sorted.size * 0.02).toInt()] else sorted.first()
    val hi = if (trim) sorted[(sorted.size * 0.98).toInt().coerceAtMost(sorted.lastIndex)] else sorted.last()
    val span = (hi - lo).takeIf { it > 1e-6 } ?: 1.0
    val maxD = points.last().first.coerceAtLeast(1.0)
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    Column(modifier) {
        Text(
            picked?.let { "${MoveFormat.km(points[it].first)} · ${label(points[it].second)}" } ?: tr(R.string.move_chart_touch),
            fontSize = 12.sp, fontFamily = if (picked != null) Mono else null, fontWeight = if (picked != null) FontWeight.SemiBold else null,
            color = if (picked != null) colors.text else colors.faint, modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(Modifier.fillMaxWidth().height(120.dp)) {
            Canvas(
                Modifier.weight(1f).fillMaxSize().pointerInput(points) {
                    // Nearest point to the finger, by distance along the route.
                    fun pick(x: Float) {
                        val d = (x / size.width).coerceIn(0f, 1f) * maxD
                        picked = points.indices.minBy { kotlin.math.abs(points[it].first - d) }
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        pick(down.position.x)
                        down.consume()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { if (it.pressed) { pick(it.position.x); it.consume() } }
                        } while (event.changes.any { it.pressed })
                    }
                },
            ) {
                fun x(d: Double) = (d / maxD * size.width).toFloat()
                fun y(v: Double) = (size.height - ((v.coerceIn(lo, hi) - lo) / span * size.height)).toFloat()
                val line = Path().apply { points.forEachIndexed { i, (d, v) -> if (i == 0) moveTo(x(d), y(v)) else lineTo(x(d), y(v)) } }
                val fill = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), Color.Transparent)))
                drawPath(line, color, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                reference?.let { r ->
                    drawLine(colors.dim, Offset(0f, y(r)), Offset(size.width, y(r)), 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                }
                picked?.let { i ->
                    val (d, v) = points[i]
                    drawLine(colors.text.copy(alpha = 0.5f), Offset(x(d), 0f), Offset(x(d), size.height), 2f)
                    drawCircle(colors.bg, 9f, Offset(x(d), y(v)))
                    drawCircle(color, 6f, Offset(x(d), y(v)))
                }
            }
            Column(Modifier.padding(start = 8.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Text(label(hi), fontSize = 10.sp, fontFamily = Mono, color = colors.faint)
                Text(label(lo), fontSize = 10.sp, fontFamily = Mono, color = colors.faint)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("0", fontSize = 10.sp, fontFamily = Mono, color = colors.faint)
            if (referenceLabel != null) Text(referenceLabel, fontSize = 10.sp, color = colors.faint)
            Text(MoveFormat.km(maxD), fontSize = 10.sp, fontFamily = Mono, color = colors.faint)
        }
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
internal fun RouteThumb(points: List<Pair<Double, Double>>, color: Color, modifier: Modifier) {
    Canvas(modifier.padding(8.dp)) {
        if (points.size < 2) return@Canvas
        val minLat = points.minOf { it.first }
        val maxLat = points.maxOf { it.first }
        val minLon = points.minOf { it.second }
        val maxLon = points.maxOf { it.second }
        // Keep the route's real shape: one scale for both axes (lon shrinks with latitude).
        val lonScale = kotlin.math.cos(Math.toRadians((minLat + maxLat) / 2))
        val spanX = ((maxLon - minLon) * lonScale).coerceAtLeast(1e-9)
        val spanY = (maxLat - minLat).coerceAtLeast(1e-9)
        val scale = minOf(size.width / spanX, size.height / spanY)
        val ox = (size.width - spanX * scale) / 2
        val oy = (size.height - spanY * scale) / 2
        val path = Path()
        points.forEachIndexed { i, (lat, lon) ->
            val x = (ox + (lon - minLon) * lonScale * scale).toFloat()
            val y = (oy + (maxLat - lat) * scale).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = Quiver.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text, maxLines = 1)
        Text(label, fontSize = 11.5.sp, color = colors.dim, maxLines = 1)
    }
}

@Composable
private fun BigStat(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = Quiver.colors
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text, maxLines = 1)
        Text(label, fontSize = 12.sp, color = colors.dim, maxLines = 1)
    }
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, tint: Color, onClick: () -> Unit) {
    val colors = Quiver.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.size(76.dp).clip(CircleShape).background(color)
                .border(1.dp, if (color == colors.surf) colors.border else Color.Transparent, CircleShape).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, Modifier.size(30.dp), tint = tint) }
        Text(label, fontSize = 12.5.sp, color = colors.dim)
    }
}

@Composable
internal fun ConfirmDialog(title: String, body: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val colors = Quiver.colors
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(if (colors.flat) colors.surf else if (colors.dark) Color(0xFF14141F) else Color(0xFFFAFBFE))
                .border(1.dp, colors.border, RoundedCornerShape(28.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Display, color = colors.text)
            Text(body, fontSize = 13.sp, color = colors.dim)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(tr(R.string.move_cancel), false, Accents.Move, onDismiss, Modifier.weight(1f))
                Pill(action, true, Accents.Expenses, onConfirm, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun WeightDialog(current: Double, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val colors = Quiver.colors
    var text by remember { mutableStateOf("%.0f".format(current)) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(if (colors.flat) colors.surf else if (colors.dark) Color(0xFF14141F) else Color(0xFFFAFBFE))
                .border(1.dp, colors.border, RoundedCornerShape(28.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr(R.string.move_your_weight), fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Display, color = colors.text)
            Text(tr(R.string.move_only_used_to_estimate_calories), fontSize = 13.sp, color = colors.dim)
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(100.dp)).background(colors.surf)
                    .border(1.dp, colors.border, RoundedCornerShape(100.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    text, { new -> text = new.filter { it.isDigit() || it == '.' }.take(5) }, singleLine = true,
                    textStyle = TextStyle(color = colors.text, fontSize = 15.sp), cursorBrush = SolidColor(Accents.Move.a),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                Text(tr(R.string.unit_kg), fontSize = 15.sp, color = colors.dim, modifier = Modifier.align(Alignment.CenterEnd))
            }
            Pill(tr(R.string.move_save), true, Accents.Move, {
                text.toDoubleOrNull()?.takeIf { it in 25.0..300.0 }?.let(onSave)
            }, Modifier.fillMaxWidth())
        }
    }
}

/** Asks for a name (a route's), starting from [initial]. */
@Composable
internal fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val colors = Quiver.colors
    var text by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(if (colors.flat) colors.surf else if (colors.dark) Color(0xFF14141F) else Color(0xFFFAFBFE))
                .border(1.dp, colors.border, RoundedCornerShape(28.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Display, color = colors.text)
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(100.dp)).background(colors.surf)
                    .border(1.dp, colors.border, RoundedCornerShape(100.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    text, { text = it.take(40) }, singleLine = true,
                    textStyle = TextStyle(color = colors.text, fontSize = 15.sp), cursorBrush = SolidColor(Accents.Move.a),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(tr(R.string.move_cancel), false, Accents.Move, onDismiss, Modifier.weight(1f))
                Pill(tr(R.string.move_save), true, Accents.Move, { text.trim().takeIf { it.isNotEmpty() }?.let(onSave) }, Modifier.weight(1f))
            }
        }
    }
}

// Built per call so the pattern follows the phone's current locale.
internal fun formatDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE d MMM · h:mm a", java.util.Locale.getDefault()))

/** Every recorded route on one map: the paths you take most glow brightest. */
@Composable
private fun HeatmapScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val ac = Accents.Move
    val colors = Quiver.colors
    val context = LocalContext.current
    val moves by remember { MoveDatabase.get(context).dao().finished() }.collectAsState(emptyList())
    var type by remember { mutableStateOf<MoveType?>(null) }
    val routes = remember(moves, type) {
        moves.filter { !it.auto && (type == null || it.moveType == type) }.map { MoveSummary.parsePreview(it.preview) }
    }
    Column(Modifier.fillMaxSize()) {
        QvTopBar(tr(R.string.move_heatmap), ac, onBack = onBack)
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(tr(R.string.move_heatmap_all), type == null, ac, { type = null })
            MoveType.entries.forEach { t -> Pill(t.displayName, t == type, ac, { type = t }) }
        }
        Spacer(Modifier.height(12.dp))
        HeatMap(
            routes, ac.a, colors.dark,
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp).padding(bottom = 120.dp).clip(RoundedCornerShape(24.dp)),
        )
    }
}
