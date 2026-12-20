package com.quiver.app.ui.shell


import com.quiver.app.Edition
import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.quiver.app.screenshots.service.ScreenshotService

/** Single-surface entry point for the redesigned Quiver hub. */
class QuiverActivity : ComponentActivity() {

    /** One-shot deep-link command (app shortcut / share router) for the shell. */
    private val command = mutableStateOf<ShellCommand?>(null)

    private val update = com.quiver.app.update.InAppUpdate(this)

    override fun onStart() {
        super.onStart()
        update.onStart()
    }

    override fun onStop() {
        update.onStop()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        command.value = ShellCommand.fromIntent(intent)
        val prefs = getSharedPreferences("quiver_prefs", Context.MODE_PRIVATE)
        val firstRun = !prefs.getBoolean("onboarded", false)
        setContent {
            QuiverApp(
                command = command.value,
                onCommandConsumed = { command.value = null },
                updateReady = update.ready,
                onInstallUpdate = update::install,
                showOnboarding = firstRun,
                onOnboarded = { prefs.edit().putBoolean("onboarded", true).apply() },
            )
        }
        // Permissions are asked only in onboarding, and again per mini-app (PermissionGate).
        // Self-heal screenshot monitoring: the OS kills the service on app
        // updates and aggressive battery managers kill it at will, so restart
        // it (if not paused) every time the app is opened.
        if (Edition.full) ScreenshotService.startIfEnabled(this)
    }

    // singleTask: a shortcut/share launch while the app is alive lands here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        command.value = ShellCommand.fromIntent(intent)
    }
}
