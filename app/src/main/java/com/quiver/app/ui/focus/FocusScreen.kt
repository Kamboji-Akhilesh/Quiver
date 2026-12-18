package com.quiver.app.ui.focus

import com.quiver.app.ui.locale.trPlural

import com.quiver.app.ui.locale.tr
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import android.provider.Settings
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quiver.app.R
import com.quiver.app.focus.FocusGate
import com.quiver.app.focus.FocusPrefs
import com.quiver.app.focus.ScreenTime
import com.quiver.app.focus.FocusTarget
import com.quiver.app.ui.components.EnableAccessDialog
import com.quiver.app.ui.components.Pill
import com.quiver.app.ui.components.QvSegmented
import com.quiver.app.ui.components.QvToggle
import com.quiver.app.ui.components.QvTopBar
import com.quiver.app.ui.components.SectionLabel
import com.quiver.app.ui.components.glass
import com.quiver.app.ui.shell.QuiverState
import com.quiver.app.ui.theme.Accents
import com.quiver.app.ui.theme.AppKey
import com.quiver.app.ui.theme.Display
import com.quiver.app.ui.theme.Mono
import com.quiver.app.ui.theme.Quiver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FocusScreen(state: QuiverState) {
    val ac = Accents.Focus
    val colors = Quiver.colors
    val context = LocalContext.current
    val prefs = remember { FocusPrefs(context) }
    var showEnable by remember { mutableStateOf(false) }

    // Re-read on return from Settings / from a blocked app.
    val focused = LocalWindowInfo.current.isWindowFocused
    val gateReady = remember(focused) { FocusGate.ready(context) }
    // With the gate, the service is deliberately off outside YouTube/Instagram, yet blocking is on.
    val serviceOn = remember(focused) { gateReady || FocusPrefs.isServiceEnabled(context) }
    val today = remember(focused) { prefs.blockedOn() }
    val total = remember(focused) { prefs.blockedTotal }
    val blocked = remember { mutableStateMapOf<FocusTarget, Boolean>().apply { FocusTarget.entries.forEach { put(it, prefs.isBlocked(it)) } } }
    var closeApp by remember { mutableStateOf(prefs.closeApp) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            QvTopBar(stringResource(R.string.title_focus), ac, onBack = { state.go(AppKey.Hub) })
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(bottom = 150.dp),
            ) {
                // Status + counter
                Column(Modifier.fillMaxWidth().glass(colors).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(if (serviceOn) ac.a else colors.faint))
                        Text(
                            if (serviceOn) tr(R.string.focus_blocking_is_on) else tr(R.string.focus_blocking_is_off),
                            fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                            color = if (serviceOn) ac.txt(colors.dark) else colors.dim,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("$today", fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text)
                        Text(
                            tr(R.string.focus_all_time, trPlural(R.plurals.focus_feeds_blocked_today, today), total),
                            fontSize = 13.sp, color = colors.dim, modifier = Modifier.padding(bottom = 7.dp),
                        )
                    }
                }

                if (!serviceOn) {
                    Spacer(Modifier.height(12.dp))
                    EnableCard(onEnable = { showEnable = true })
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel(tr(R.string.screen_time_today))
                ScreenTimeCard(focused)

                // Once bank-safe mode is set up there's nothing to do here; Settings shows its state.
                if (!gateReady) {
                    Spacer(Modifier.height(16.dp))
                    SectionLabel(tr(R.string.focus_bank_safe))
                    BankSafeCard(focused)
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel(tr(R.string.focus_block))
                Column(Modifier.fillMaxWidth().glass(colors)) {
                    FocusTarget.entries.forEachIndexed { i, t ->
                        Row(
                            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(t.label, Modifier.weight(1f), fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                            QvToggle(blocked[t] == true, {
                                val now = blocked[t] != true
                                blocked[t] = now
                                prefs.setBlocked(t, now)
                            }, ac)
                        }
                        if (i < FocusTarget.entries.lastIndex) Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(colors.border))
                    }
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel(tr(R.string.focus_allowance))
                AllowanceCard(prefs, focused)

                Spacer(Modifier.height(16.dp))
                SectionLabel("Focus sessions")
                var silence by remember { mutableStateOf(prefs.silenceInSession) }
                Row(Modifier.fillMaxWidth().glass(colors).clickable { silence = !silence; prefs.silenceInSession = silence }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Silence social apps", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
                        Text("Any calendar event titled \"Focus\" or \"Deep work\" blocks Shorts and Reels completely and holds back Instagram, YouTube, X and other social notifications until it ends. Needs notification access (Expenses).", fontSize = 12.sp, color = colors.dim, lineHeight = 16.sp)
                    }
                    com.quiver.app.ui.components.QvToggle(silence, { silence = !silence; prefs.silenceInSession = silence }, ac)
                    
                }

                Spacer(Modifier.height(16.dp))
                SectionLabel(tr(R.string.focus_when_blocked))
                QvSegmented(
                    listOf(false to tr(R.string.focus_go_back), true to tr(R.string.focus_close_the_app)),
                    closeApp,
                ) { closeApp = it; prefs.closeApp = it }
                Text(
                    if (closeApp) tr(R.string.focus_sends_you_to_the_home)
                    else tr(R.string.focus_presses_back_you_stay_in),
                    fontSize = 12.sp, color = colors.faint, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        if (showEnable) EnableAccessDialog(
            title = tr(R.string.focus_allow_accessibility_access),
            body = tr(R.string.focus_quiver_needs_accessibility_access_to),
            step = tr(R.string.focus_in_settings_open_quiver_focus),
            accent = ac,
            onOpenSettings = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
            onDismiss = { showEnable = false },
        )
    }
}

@Composable
private fun EnableCard(onEnable: () -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Focus
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(ac.a.copy(alpha = if (colors.dark) 0.14f else 0.10f))
            .border(1.dp, ac.a.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .clickable(onClick = onEnable).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(ac.a.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.SelfImprovement, null, Modifier.size(20.dp), tint = ac.txt(colors.dark))
        }
        Column(Modifier.weight(1f)) {
            Text(tr(R.string.focus_turn_on_shorts_reels_blocking), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, fontFamily = Display, color = colors.text)
            Text(tr(R.string.focus_one_time_accessibility_permission_works), fontSize = 11.5.sp, color = colors.dim, lineHeight = 15.sp)
        }
        Text(tr(R.string.focus_enable), color = ac.txt(colors.dark), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** Setup for [FocusGate]: two one-time grants, after which banking apps never see the blocker. */
@Composable
private fun BankSafeCard(focused: Boolean) {
    val colors = Quiver.colors
    val ac = Accents.Focus
    val context = LocalContext.current
    val usage = remember(focused) { FocusGate.hasUsageAccess(context) }
    val toggle = remember(focused) { FocusGate.canToggleService(context) }
    // Starts the gate as soon as both grants are in place.
    LaunchedEffect(usage, toggle) { FocusGate.sync(context) }

    Column(Modifier.fillMaxWidth().glass(colors).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.AccountBalance, null, Modifier.size(18.dp), tint = ac.txt(colors.dark))
            Text(
                if (usage && toggle) tr(R.string.focus_bank_on) else tr(R.string.focus_bank_why),
                fontSize = 12.5.sp, color = colors.dim, lineHeight = 17.sp,
            )
        }
        if (usage && toggle) return@Column
        BankStep(tr(R.string.focus_bank_step_usage), tr(R.string.focus_bank_step_usage_why), usage, tr(R.string.focus_bank_open)) {
            runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        }
        val cmd = FocusGate.grantCommand(context)
        BankStep(tr(R.string.focus_bank_step_adb), tr(R.string.focus_bank_step_adb_why), toggle, tr(R.string.focus_bank_copy)) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", cmd))
            Toast.makeText(context, tr(R.string.focus_bank_copied), Toast.LENGTH_SHORT).show()
        }
        if (!toggle) Text(
            cmd, fontFamily = Mono, fontSize = 11.sp, color = colors.text, lineHeight = 15.sp,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.border).padding(10.dp),
        )
    }
}

@Composable
private fun BankStep(title: String, why: String, done: Boolean, action: String, onAction: () -> Unit) {
    val colors = Quiver.colors
    val ac = Accents.Focus
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
            Text(why, fontSize = 11.5.sp, color = colors.dim, lineHeight = 15.sp)
        }
        if (done) Icon(Icons.Outlined.CheckCircle, null, Modifier.size(22.dp), tint = ac.txt(colors.dark))
        else Text(action, color = ac.txt(colors.dark), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onAction).padding(8.dp))
    }
}

/** Today's screen time, top apps first. Reads usage events on open; nothing is stored. */
@Composable
private fun ScreenTimeCard(focused: Boolean) {
    val colors = Quiver.colors
    val ac = Accents.Focus
    val context = LocalContext.current
    val allowed = remember(focused) { FocusGate.hasUsageAccess(context) }
    val apps by produceState<List<Pair<String, Long>>?>(null, focused, allowed) {
        value = if (allowed) withContext(Dispatchers.IO) { ScreenTime.forDay(context) } else null
    }
    Column(Modifier.fillMaxWidth().glass(colors).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!allowed) {
            Text(tr(R.string.screen_time_needs_access), fontSize = 12.5.sp, color = colors.dim, lineHeight = 17.sp)
            Text(
                tr(R.string.focus_bank_open), color = ac.txt(colors.dark), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable { runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) } }
                    .padding(vertical = 4.dp),
            )
            return@Column
        }
        val list = apps ?: return@Column
        Text(ScreenTime.hm(list.sumOf { it.second }), fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = Mono, color = colors.text)
        val top = list.take(6)
        val max = top.firstOrNull()?.second ?: 1L
        top.forEach { (pkg, ms) ->
            val label = remember(pkg) {
                runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), fontSize = 13.sp, color = colors.text, maxLines = 1)
                    Text(ScreenTime.hm(ms), fontSize = 12.5.sp, fontFamily = Mono, color = colors.dim)
                }
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(colors.border)) {
                    Box(Modifier.fillMaxWidth(ms.toFloat() / max).height(5.dp).clip(RoundedCornerShape(3.dp)).background(ac.iconColor(colors.dark)))
                }
            }
        }
        if (list.isEmpty()) Text(tr(R.string.screen_time_none), fontSize = 12.5.sp, color = colors.dim)
    }
}

/** Let the feeds play for a few minutes a day, then block. */
@Composable
private fun AllowanceCard(prefs: FocusPrefs, focused: Boolean) {
    val colors = Quiver.colors
    val ac = Accents.Focus
    var minutes by remember { mutableStateOf(prefs.allowanceMin) }
    val used = remember(focused) { prefs.feedMsToday() / 60_000 }
    Column(Modifier.fillMaxWidth().glass(colors).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0, 5, 10, 15).forEach { m ->
                val on = minutes == m
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(11.dp))
                        .background(if (on) ac.a.copy(alpha = 0.12f) else Color.Transparent)
                        .border(1.dp, if (on) ac.a else colors.border, RoundedCornerShape(11.dp))
                        .clickable { minutes = m; prefs.allowanceMin = m },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (m == 0) tr(R.string.focus_allowance_off) else tr(R.string.focus_allowance_x, m),
                        fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) ac.txt(colors.dark) else colors.text,
                    )
                }
            }
        }
        if (minutes == 0) {
            Text(tr(R.string.focus_allowance_off_why), fontSize = 12.5.sp, color = colors.dim, lineHeight = 17.sp)
        } else {
            Row {
                Text(tr(R.string.focus_allowance_why), Modifier.weight(1f), fontSize = 12.5.sp, color = colors.dim)
                Text(tr(R.string.focus_allowance_used_x_y, minOf(used, minutes.toLong()), minutes), fontSize = 12.5.sp, fontFamily = Mono, color = colors.text)
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.border)) {
                Box(Modifier.fillMaxWidth((used.toFloat() / minutes).coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(ac.a))
            }
        }
    }
}
