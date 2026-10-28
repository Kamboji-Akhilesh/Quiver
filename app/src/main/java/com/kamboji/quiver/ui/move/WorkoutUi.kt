package com.kamboji.quiver.ui.move

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kamboji.quiver.R
import com.kamboji.quiver.move.HealthSync
import com.kamboji.quiver.move.HeartRate
import com.kamboji.quiver.move.Intervals
import com.kamboji.quiver.move.MoveFormat
import com.kamboji.quiver.move.MovePrefs
import com.kamboji.quiver.ui.components.Pill
import com.kamboji.quiver.ui.locale.tr
import com.kamboji.quiver.ui.theme.Accents
import com.kamboji.quiver.ui.theme.Display
import com.kamboji.quiver.ui.theme.Mono
import com.kamboji.quiver.ui.theme.Quiver

/**
 * Interval training, optional: off it's one small "+ Intervals" chip; on, it
 * names the workout with a cross to drop it. Reps of hard effort with rests
 * between, and the voice says when to go and when to ease off.
 */
@Composable
internal fun WorkoutPicker(plan: Intervals.Plan?, onPick: (Intervals.Plan?) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    var open by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            val shape = RoundedCornerShape(10.dp)
            Row(
                Modifier.heightIn(min = 36.dp).clip(shape)
                    .background(if (plan != null) ac.glow.copy(alpha = 0.12f) else Color.Transparent)
                    .border(1.dp, if (plan != null) ac.txt(colors.dark) else colors.border, shape)
                    .clickable { open = true }.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Timer, null, Modifier.size(16.dp), tint = if (plan != null) ac.txt(colors.dark) else colors.dim)
                Text(
                    plan?.let { tr(R.string.workout_on_x, MoveFormat.plan(it)) } ?: tr(R.string.workout_add),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (plan != null) ac.txt(colors.dark) else colors.dim,
                )
            }
            DropdownMenu(open, { open = false }, containerColor = colors.surf) {
                Text(
                    tr(R.string.workout_explain), fontSize = 12.sp, color = colors.dim, lineHeight = 16.sp,
                    modifier = Modifier.width(260.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                )
                @Composable
                fun item(label: String, chosen: Boolean, onClick: () -> Unit) = DropdownMenuItem(
                    text = { Text(label, color = if (chosen) ac.txt(colors.dark) else colors.text, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { open = false; onClick() },
                )
                Intervals.presets.forEach { p -> item(MoveFormat.plan(p), p == plan) { onPick(p) } }
                item(tr(R.string.workout_custom), plan != null && plan !in Intervals.presets) { custom = true }
            }
        }
        if (plan != null) Box(
            Modifier.size(32.dp).clip(CircleShape).clickable { onPick(null) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Close, tr(R.string.workout_remove), Modifier.size(16.dp), tint = colors.dim) }
    }
    if (custom) CustomWorkoutDialog(plan ?: Intervals.presets.first(), onDismiss = { custom = false }) { custom = false; onPick(it) }
}

/** Settings row: body weight, which calories are worked out from. */
@Composable
fun WeightRow() {
    val colors = Quiver.colors
    val context = LocalContext.current
    val prefs = remember { MovePrefs(context) }
    var weight by remember { mutableStateOf(prefs.weightKg) }
    var editing by remember { mutableStateOf(false) }
    SettingRow(tr(R.string.move_your_weight), tr(R.string.move_only_used_to_estimate_calories)) {
        EditChip(tr(R.string.move_weight_x, "%.0f".format(weight))) { editing = true }
    }
    if (editing) WeightDialog(weight, onDismiss = { editing = false }) { prefs.weightKg = it; weight = it; editing = false }
}

/** Settings row: the weekly new-ground target shown on Move's week card. */
@Composable
fun ExploreGoalRow() {
    val colors = Quiver.colors
    val ac = Accents.Move
    val context = LocalContext.current
    val prefs = remember { MovePrefs(context) }
    var goal by remember { mutableStateOf(prefs.exploreGoalKm) }
    var open by remember { mutableStateOf(false) }
    SettingRow(tr(R.string.move_explore_goal_setting), tr(R.string.move_explore_goal_setting_sub)) {
        Box {
            EditChip(tr(R.string.move_goal_x_km, goal)) { open = true }
            DropdownMenu(open, { open = false }, containerColor = colors.surf) {
                EXPLORE_GOALS.forEach { km ->
                    DropdownMenuItem(
                        text = { Text(tr(R.string.move_goal_x_km, km), color = if (km == goal) ac.txt(colors.dark) else colors.text, fontWeight = if (km == goal) FontWeight.Bold else FontWeight.Normal) },
                        onClick = { goal = km; prefs.exploreGoalKm = km; open = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, sub: String, trailing: @Composable () -> Unit) {
    val colors = Quiver.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Text(sub, fontSize = 12.sp, color = colors.dim)
        }
        trailing()
    }
}

@Composable
private fun CustomWorkoutDialog(start: Intervals.Plan, onDismiss: () -> Unit, onSave: (Intervals.Plan) -> Unit) {
    val colors = Quiver.colors
    var reps by remember { mutableStateOf(start.reps) }
    var byDistance by remember { mutableStateOf(start.workM != null) }
    var metres by remember { mutableStateOf(start.workM ?: 400) }
    var seconds by remember { mutableStateOf(start.workS ?: 60) }
    var rest by remember { mutableStateOf(start.restS) }
    val plan = if (byDistance) Intervals.Plan(reps, workM = metres, restS = rest) else Intervals.Plan(reps, workS = seconds, restS = rest)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(if (colors.flat) colors.surf else if (colors.dark) Color(0xFF14141F) else Color(0xFFFAFBFE))
                .border(1.dp, colors.border, RoundedCornerShape(28.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(tr(R.string.workout_custom_title), fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Display, color = colors.text)
            Text(MoveFormat.plan(plan), fontSize = 13.sp, fontFamily = Mono, color = colors.dim)
            Stepper(tr(R.string.workout_reps), "$reps", { reps = (reps - 1).coerceAtLeast(1) }) { reps = (reps + 1).coerceAtMost(50) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(tr(R.string.workout_by_distance), byDistance, Accents.Move, { byDistance = true }, Modifier.weight(1f))
                Pill(tr(R.string.workout_by_time), !byDistance, Accents.Move, { byDistance = false }, Modifier.weight(1f))
            }
            if (byDistance) Stepper(tr(R.string.workout_work), "$metres m", { metres = (metres - 100).coerceAtLeast(100) }) { metres = (metres + 100).coerceAtMost(10_000) }
            else Stepper(tr(R.string.workout_work), MoveFormat.duration(seconds * 1000L), { seconds = (seconds - 15).coerceAtLeast(15) }) { seconds = (seconds + 15).coerceAtMost(3600) }
            Stepper(tr(R.string.workout_rest), MoveFormat.duration(rest * 1000L), { rest = (rest - 15).coerceAtLeast(0) }) { rest = (rest + 15).coerceAtMost(900) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill(tr(R.string.move_cancel), false, Accents.Move, onDismiss, Modifier.weight(1f))
                Pill(tr(R.string.move_save), true, Accents.Move, { onSave(plan) }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val colors = Quiver.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp, color = colors.text)
        StepButton(Icons.Filled.Remove, onMinus)
        Text(value, Modifier.width(76.dp), fontSize = 15.sp, fontFamily = Mono, color = colors.text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepButton(Icons.Filled.Add, onPlus)
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    val colors = Quiver.colors
    Box(
        Modifier.size(38.dp).clip(CircleShape).border(1.dp, colors.border, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(18.dp), tint = colors.text) }
}

/**
 * Settings row for the Bluetooth heart-rate sensor: pair one (a scan for
 * anything speaking the Heart Rate service), change it or forget it.
 */
@Composable
fun HeartRateRow() {
    val colors = Quiver.colors
    val context = LocalContext.current
    val prefs = remember { MovePrefs(context) }
    var name by remember { mutableStateOf(prefs.heartRateName) }
    var scanning by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { got ->
        if (got.values.all { it }) scanning = true
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable { if (HeartRate.allowed(context)) scanning = true else ask.launch(HeartRate.permissions) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr(R.string.hr_title), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Text(name?.let { tr(R.string.hr_paired_x, it) } ?: tr(R.string.hr_sub), fontSize = 12.sp, color = colors.dim)
        }
        EditChip(if (name == null) tr(R.string.hr_pair) else tr(R.string.hr_change), androidx.compose.material.icons.Icons.Outlined.Bluetooth) {
            if (HeartRate.allowed(context)) scanning = true else ask.launch(HeartRate.permissions)
        }
    }
    if (scanning) HeartRateScanDialog(
        paired = name != null,
        onDismiss = { scanning = false },
        onForget = { prefs.heartRateAddress = null; prefs.heartRateName = null; name = null; scanning = false },
    ) { n, address ->
        prefs.heartRateAddress = address
        prefs.heartRateName = n
        name = n
        scanning = false
    }
}

@Composable
private fun HeartRateScanDialog(paired: Boolean, onDismiss: () -> Unit, onForget: () -> Unit, onPick: (String, String) -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Move
    val context = LocalContext.current
    val found = remember { mutableStateListOf<Pair<String, String>>() }
    val on = remember { HeartRate.bluetoothOn(context) }
    DisposableEffect(Unit) {
        val stop = HeartRate.scan(context) { n, a -> found += n to a }
        onDispose { stop() }
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(if (colors.flat) colors.surf else if (colors.dark) Color(0xFF14141F) else Color(0xFFFAFBFE))
                .border(1.dp, colors.border, RoundedCornerShape(28.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(tr(R.string.hr_title), fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = Display, color = colors.text)
            Text(if (on) tr(R.string.hr_scanning) else tr(R.string.hr_bluetooth_off), fontSize = 13.sp, color = colors.dim, lineHeight = 18.sp)
            found.forEach { (n, a) ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.surf).clickable { onPick(n, a) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(18.dp), tint = ac.txt(colors.dark))
                    Text(n, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (paired) Pill(tr(R.string.hr_forget), false, Accents.Expenses, onForget, Modifier.weight(1f))
                Pill(tr(R.string.move_cancel), false, Accents.Move, onDismiss, Modifier.weight(1f))
            }
        }
    }
}

/** Settings row: copy activities into Health Connect, asking for its write permissions first. */
@Composable
fun HealthConnectRow() {
    val colors = Quiver.colors
    val context = LocalContext.current
    val prefs = remember { MovePrefs(context) }
    var on by remember { mutableStateOf(prefs.healthSync) }
    var note by remember { mutableStateOf<String?>(null) }
    // Permissions can be withdrawn in Health Connect itself: show the switch as it really is.
    androidx.compose.runtime.LaunchedEffect(Unit) { if (on && !HealthSync.granted(context)) { on = false; prefs.healthSync = false } }
    val ask = rememberLauncherForActivityResult(androidx.health.connect.client.PermissionController.createRequestPermissionResultContract()) { got ->
        if (got.containsAll(HealthSync.permissions)) {
            on = true
            prefs.healthSync = true
            HealthSync.enqueue(context) // everything recorded so far
            note = tr(R.string.health_syncing)
        } else note = tr(R.string.health_denied)
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp).clickable {
            when {
                on -> { on = false; prefs.healthSync = false; note = null }
                !HealthSync.available(context) -> {
                    note = tr(R.string.health_missing)
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=com.google.android.apps.healthdata"))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
                else -> ask.launch(HealthSync.permissions)
            }
        }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr(R.string.health_title), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Text(note ?: tr(R.string.health_sub), fontSize = 12.sp, color = colors.dim)
        }
        com.kamboji.quiver.ui.components.QvToggle(on, {}, Quiver.accent)
    }
}
