package com.quiver.app.ui.onboarding

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.quiver.app.Edition
import com.quiver.app.R
import com.quiver.app.expenses.capture.PaymentCaptureService
import com.quiver.app.expenses.capture.SmsCapture
import com.quiver.app.focus.FocusGate
import com.quiver.app.move.steps.Steps
import com.quiver.app.ui.locale.tr
import com.quiver.app.ui.theme.AppKey
import com.quiver.app.ui.theme.Quiver
import com.quiver.app.ui.theme.titleRes

/**
 * Every permission Quiver asks for, in one place. Onboarding walks through them
 * app by app; a mini-app re-asks for whatever is still missing when it's opened.
 * [runtime] ones show the system popup; the rest open the matching settings page.
 */
enum class Perm(
    val icon: ImageVector,
    val title: Int,
    val why: Int,
    val runtime: Array<String>? = null,
) {
    Notifications(Icons.Outlined.Notifications, R.string.perm_notifications, R.string.perm_notifications_why, arrayOf(Manifest.permission.POST_NOTIFICATIONS)),
    ExactAlarm(Icons.Outlined.Alarm, R.string.perm_exact_alarm, R.string.perm_exact_alarm_why),
    FullScreen(Icons.Outlined.Fullscreen, R.string.perm_fullscreen, R.string.perm_fullscreen_why),
    Mic(Icons.Outlined.Mic, R.string.perm_mic, R.string.perm_mic_why, arrayOf(Manifest.permission.RECORD_AUDIO)),
    Battery(Icons.Outlined.BatteryChargingFull, R.string.perm_battery, R.string.perm_battery_why),
    Activity(Icons.Outlined.DirectionsWalk, R.string.perm_activity, R.string.perm_activity_why, arrayOf(Manifest.permission.ACTIVITY_RECOGNITION)),
    Location(Icons.Outlined.LocationOn, R.string.perm_location, R.string.perm_location_why, arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)),
    Media(Icons.Outlined.Image, R.string.perm_media, R.string.perm_media_why, arrayOf(Manifest.permission.READ_MEDIA_IMAGES)),
    Sms(Icons.Outlined.Sms, R.string.perm_sms, R.string.perm_sms_why, arrayOf(Manifest.permission.READ_SMS)),
    NotifAccess(Icons.Outlined.Notifications, R.string.perm_notif_access, R.string.perm_notif_access_why),
    UsageAccess(Icons.Outlined.Timer, R.string.perm_usage, R.string.perm_usage_why);

    /** False where Android has no such gate (older versions, or the Play edition). */
    fun applies(): Boolean = when (this) {
        Notifications, Media -> Build.VERSION.SDK_INT >= 33
        ExactAlarm -> Build.VERSION.SDK_INT >= 31
        FullScreen -> Build.VERSION.SDK_INT >= 34
        Activity -> Build.VERSION.SDK_INT >= 29
        Battery, Sms, NotifAccess, UsageAccess -> Edition.full
        else -> true
    }

    fun granted(c: Context): Boolean = when (this) {
        ExactAlarm -> Build.VERSION.SDK_INT < 31 || (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        FullScreen -> Build.VERSION.SDK_INT < 34 || c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        Battery -> (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)
        Activity -> Steps.hasPermission(c)
        Sms -> SmsCapture.hasPermission(c)
        NotifAccess -> PaymentCaptureService.isEnabled(c)
        UsageAccess -> FocusGate.hasUsageAccess(c)
        // Location: precise OR approximate is enough to start.
        Location -> runtime!!.any { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        else -> runtime!!.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    /** Opens the special-access settings page for the non-runtime permissions. */
    fun openSettings(c: Context) {
        val pkg = Uri.parse("package:${c.packageName}")
        val intent = when (this) {
            ExactAlarm -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)
            FullScreen -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)
            Battery -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
            NotifAccess -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            UsageAccess -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
        }
        runCatching { c.startActivity(intent) }
            .onFailure { runCatching { c.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)) } }
    }
}

/** What each mini-app needs, in the order it's explained. */
fun permsFor(app: AppKey): List<Perm> = when (app) {
    AppKey.Calendar -> listOf(Perm.Notifications, Perm.ExactAlarm, Perm.FullScreen, Perm.Mic, Perm.Battery)
    AppKey.Move -> listOf(Perm.Activity, Perm.Location, Perm.Notifications)
    AppKey.Screenshots -> listOf(Perm.Media, Perm.Notifications)
    AppKey.Expenses -> listOf(Perm.Sms, Perm.NotifAccess)
    AppKey.Focus -> listOf(Perm.UsageAccess)
    AppKey.Currency -> listOf(Perm.Notifications)
    else -> emptyList()
}.filter { it.applies() }

/** Apps (in this edition) that have something to ask for, in onboarding order. */
val PermApps = listOf(AppKey.Calendar, AppKey.Move, AppKey.Screenshots, AppKey.Expenses, AppKey.Focus)
    .filter { Edition.has(it) && permsFor(it).isNotEmpty() }

fun missingFor(c: Context, app: AppKey): List<Perm> = permsFor(app).filter { !it.granted(c) }

/**
 * One permission: icon, what it's for, and an Allow button that raises the system
 * popup (or opens the settings page). Re-reads the grant whenever the app resumes,
 * so coming back from settings flips it to a tick. After a refused popup the next
 * tap goes to app settings, since Android won't ask twice.
 */
@Composable
fun PermRow(perm: Perm, modifier: Modifier = Modifier) {
    val colors = Quiver.colors
    val context = LocalContext.current
    var granted by remember { mutableStateOf(perm.granted(context)) }
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = perm.granted(context)
        refused = !granted
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) granted = perm.granted(context) }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(colors.surf)
            .border(1.dp, colors.border, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(perm.icon, null, Modifier.size(24.dp), tint = Quiver.accent.txt(colors.dark))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tr(perm.title), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.text)
            Text(tr(perm.why), fontSize = 12.sp, color = colors.dim, lineHeight = 16.sp)
        }
        if (granted) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(Quiver.accent.a), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = Quiver.accent.on)
            }
        } else {
            Text(
                tr(R.string.perm_allow), color = Quiver.accent.on, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(100.dp)).background(Quiver.accent.a)
                    .clickable {
                        val rt = perm.runtime
                        if (rt != null && !refused) launcher.launch(rt) else perm.openSettings(context)
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * Shown over a mini-app each time it opens while something it needs is still
 * missing (declined in onboarding, or the user updated from a build without it).
 */
@Composable
fun PermissionGate(app: AppKey, onClose: () -> Unit) {
    val colors = Quiver.colors
    val context = LocalContext.current
    val perms = remember(app) { missingFor(context, app) }
    if (perms.isEmpty()) return
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(if (colors.dark) androidx.compose.ui.graphics.Color(0xFF14141F) else androidx.compose.ui.graphics.Color(0xFFFAFBFE))
                .border(1.dp, colors.border, RoundedCornerShape(28.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(tr(R.string.perm_needed_title, tr(app.titleRes)), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.text)
            perms.forEach { PermRow(it) }
            Text(
                tr(R.string.perm_done), color = colors.dim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.End).clip(RoundedCornerShape(100.dp)).clickable(onClick = onClose)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}
