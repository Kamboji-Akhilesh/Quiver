package com.quiver.app.ui.move

import com.quiver.app.move.steps.Steps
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.quiver.app.R
import com.quiver.app.move.HealthSync
import com.quiver.app.move.HeartRate
import com.quiver.app.move.MovePrefs
import com.quiver.app.ui.components.Pill
import com.quiver.app.ui.locale.tr
import com.quiver.app.ui.theme.Accents
import com.quiver.app.ui.theme.Display
import com.quiver.app.ui.theme.Quiver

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

/** Daily step goal and weekly active-minutes target (moved here from the Activity screen). */
@Composable
fun ActivityGoalsRow() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var steps by remember { mutableStateOf(Steps.goal(context)) }
    var minutes by remember { mutableStateOf(Steps.weeklyMinutes(context)) }
    SettingRow(tr(R.string.activity_goals), tr(R.string.activity_goals_x, "%,d".format(steps), minutes)) {
        EditChip(tr(R.string.calendar_edit)) { open = true }
    }
    if (open) GoalsSheet(onDismiss = { open = false }) { s, m ->
        Steps.setGoal(context, s)
        Steps.setWeeklyMinutes(context, m)
        steps = s; minutes = m
        open = false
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
        com.quiver.app.ui.components.QvToggle(on, {}, Quiver.accent)
    }
}
