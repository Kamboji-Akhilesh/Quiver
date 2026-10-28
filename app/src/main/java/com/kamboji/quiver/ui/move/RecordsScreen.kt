package com.kamboji.quiver.ui.move

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kamboji.quiver.R
import com.kamboji.quiver.move.BestEfforts
import com.kamboji.quiver.move.MoveFormat
import com.kamboji.quiver.move.MoveType
import com.kamboji.quiver.move.NewGround
import com.kamboji.quiver.move.Records
import com.kamboji.quiver.move.TrackTuning
import com.kamboji.quiver.move.data.MoveDatabase
import com.kamboji.quiver.move.data.MoveEntity
import com.kamboji.quiver.ui.components.QvSegmented
import com.kamboji.quiver.ui.components.QvTopBar
import com.kamboji.quiver.ui.components.glass
import com.kamboji.quiver.ui.locale.displayName
import com.kamboji.quiver.ui.locale.tr
import com.kamboji.quiver.ui.theme.Accents
import com.kamboji.quiver.ui.theme.Mono
import com.kamboji.quiver.ui.theme.Quiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every personal record per activity type, each with the records it replaced. */
@Composable
fun RecordsScreen(onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    val context = LocalContext.current
    val dao = remember { MoveDatabase.get(context).dao() }
    val moves by remember { dao.finished() }.collectAsState(emptyList())
    val ground = newGroundOf(moves)
    // Every type has a tab; it opens on the one done most recently.
    var type by remember { mutableStateOf<MoveType?>(null) }
    val shown = type ?: moves.firstOrNull { !it.auto }?.moveType ?: MoveType.Run

    Column(Modifier.fillMaxSize()) {
        QvTopBar(tr(R.string.records_title), ac, onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QvSegmented(MoveType.entries.map { it to it.displayName }, shown) { type = it }
            if (moves.none { it.moveType == shown && !it.auto }) {
                Text(tr(R.string.records_none_for_x, shown.displayName.lowercase()), fontSize = 13.sp, color = colors.dim, lineHeight = 18.sp, modifier = Modifier.fillMaxWidth().glass(colors).padding(16.dp))
                return@Column
            }

            // Exploring: all the ground ever covered, and how much of it this type found first.
            val explored = ground?.let { g -> moves.filter { it.moveType == shown }.sumOf { g[it.id] ?: 0.0 } }
            if (explored != null && explored > 0) Row(
                Modifier.fillMaxWidth().glass(colors).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(ac.iconColor(colors.dark).copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Explore, null, Modifier.size(20.dp), tint = ac.iconColor(colors.dark))
                }
                Column(Modifier.weight(1f)) {
                    Text(MoveFormat.km(explored), fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text)
                    Text(tr(R.string.records_explored_x, shown.displayName.lowercase()), fontSize = 12.5.sp, color = colors.dim)
                }
            }

            val records = Records.all(shown, moves, ground ?: emptyMap())
            // Longest distance leads; then the fastest times; distances not covered yet fold into one row.
            val efforts = records.filter { it.metric == Records.Metric.Effort }
            val longest = records.filter { it.metric == Records.Metric.LongestDistance }
            val have = efforts.map { it.distanceM }.toSet()
            val goals = BestEfforts.distances(shown).filter { it !in have }
            val others = records - efforts.toSet() - longest.toSet()
            var showGoals by remember(shown) { mutableStateOf(false) }
            val rows: List<@Composable () -> Unit> =
                (longest + efforts).map { r -> @Composable { RecordRow(r, shown, onOpen) } } +
                    (if (goals.isEmpty()) emptyList() else listOf(@Composable { GoalsToggle(goals.size, showGoals) { showGoals = !showGoals } })) +
                    (if (showGoals) goals.map { d -> @Composable { GoalRow(d) } } else emptyList()) +
                    others.map { r -> @Composable { RecordRow(r, shown, onOpen) } }
            Column(Modifier.fillMaxWidth().glass(colors).padding(horizontal = 16.dp, vertical = 2.dp)) {
                rows.forEachIndexed { i, row ->
                    row()
                    if (i < rows.lastIndex) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
                }
            }
            Text(tr(R.string.records_how), fontSize = 12.sp, color = colors.faint, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun RecordRow(r: Records.Record, type: MoveType, onOpen: (Long) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    var open by remember { mutableStateOf(false) }
    val older = r.history.drop(1)
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().clickable { if (older.isEmpty()) onOpen(r.current.move.id) else open = !open }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(recordLabel(r), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                Text(
                    shortDate(r.current.move.startedAt) + if (older.isNotEmpty()) " · " + tr(R.string.records_broken_x, r.history.size - 1) else "",
                    fontSize = 12.sp, color = colors.dim,
                )
            }
            Text(recordValue(r.metric, r.current.value, type), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Mono, color = colors.text)
            if (older.isNotEmpty()) Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp), tint = colors.dim)
        }
        if (open) Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            HistoryLine(r.current, r, type, current = true, onOpen)
            older.forEach { HistoryLine(it, r, type, current = false, onOpen) }
        }
    }
}

@Composable
private fun GoalsToggle(count: Int, open: Boolean, onClick: () -> Unit) {
    val colors = Quiver.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.records_goals_x, count), Modifier.weight(1f), fontSize = 13.5.sp, color = colors.dim)
        Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp), tint = colors.dim)
    }
}

@Composable
private fun GoalRow(d: Int) {
    val colors = Quiver.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr(R.string.records_fastest_x, BestEfforts.label(d)), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.faint)
            Text(tr(R.string.records_goal_x, MoveFormat.km(d.toDouble())), fontSize = 12.sp, color = colors.faint)
        }
        Text("—", fontSize = 15.sp, fontFamily = Mono, color = colors.faint)
    }
}

@Composable
private fun HistoryLine(e: Records.Entry, r: Records.Record, type: MoveType, current: Boolean, onOpen: (Long) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onOpen(e.move.id) }.padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(if (current) ac.txt(colors.dark) else colors.border2))
        Text(shortDate(e.move.startedAt), Modifier.weight(1f), fontSize = 12.5.sp, color = if (current) colors.text else colors.dim)
        Text(recordValue(r.metric, e.value, type), fontSize = 13.sp, fontFamily = Mono, color = if (current) colors.text else colors.dim)
    }
}

/** New-ground metres per activity, worked out once in the background (it reads every route). */
@Composable
internal fun newGroundOf(moves: List<MoveEntity>): Map<Long, Double>? {
    val context = LocalContext.current
    val key = moves.map { it.id }
    return produceState<Map<Long, Double>?>(null, key) {
        value = withContext(Dispatchers.IO) {
            val dao = MoveDatabase.get(context).dao()
            NewGround.perActivity(
                moves.filter { !it.auto }.sortedBy { it.startedAt }.map { m ->
                    m.id to dao.points(m.id).map { it.toFix() }.filter { it.accM <= TrackTuning.MAX_ACCURACY_M }
                },
            )
        }
    }.value
}

@Composable
private fun recordLabel(r: Records.Record): String = when (r.metric) {
    Records.Metric.Effort -> tr(R.string.records_fastest_x, BestEfforts.label(r.distanceM))
    Records.Metric.BestPace -> tr(R.string.records_best_pace)
    Records.Metric.LongestDistance -> tr(R.string.records_longest_distance)
    Records.Metric.LongestTime -> tr(R.string.records_longest_time)
    Records.Metric.MostClimb -> tr(R.string.records_most_climb)
    Records.Metric.MostCalories -> tr(R.string.records_most_calories)
    Records.Metric.MostSteps -> tr(R.string.records_most_steps)
    Records.Metric.MostNewGround -> tr(R.string.records_most_new_ground)
}

internal fun recordValue(metric: Records.Metric, v: Double, type: MoveType): String = when (metric) {
    Records.Metric.Effort, Records.Metric.LongestTime -> MoveFormat.duration(v.toLong())
    Records.Metric.BestPace -> if (type == MoveType.Ride) MoveFormat.speed(3600 / v) else MoveFormat.pace(v.toLong())
    Records.Metric.LongestDistance, Records.Metric.MostNewGround -> MoveFormat.km(v)
    Records.Metric.MostClimb -> tr(R.string.unit_m, "%.0f".format(v))
    Records.Metric.MostCalories -> tr(R.string.move_x_kcal, v.toInt())
    Records.Metric.MostSteps -> "%,d".format(v.toLong())
}

private fun shortDate(at: Long): String =
    java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy"))
