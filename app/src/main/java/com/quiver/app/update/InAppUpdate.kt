package com.quiver.app.update

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.quiver.app.Edition

/**
 * Google Play's flexible in-app update: if a newer version is on Play, the update
 * downloads in the background while the app keeps working, then [ready] flips on and
 * the app offers "Restart" to install it. Only the Play edition: the sideloaded full
 * edition isn't installed by Play, so Play reports nothing for it (and we skip the call).
 * Must be created as an Activity field (it registers a result launcher).
 */
class InAppUpdate(private val activity: ComponentActivity) {
    /** An update is downloaded and waiting for a restart. */
    var ready by mutableStateOf(false)
        private set

    private val manager by lazy { AppUpdateManagerFactory.create(activity) }
    private val launcher = activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}
    private val listener = InstallStateUpdatedListener { if (it.installStatus() == InstallStatus.DOWNLOADED) ready = true }
    private val prefs get() = activity.getSharedPreferences("quiver_prefs", Context.MODE_PRIVATE)

    fun onStart() {
        if (Edition.full) return
        manager.registerListener(listener)
        check()
    }

    fun onStop() {
        if (!Edition.full) manager.unregisterListener(listener)
    }

    /** Installs the downloaded update and restarts the app. */
    fun install() {
        if (!Edition.full) manager.completeUpdate()
    }

    private fun check() {
        manager.appUpdateInfo.addOnSuccessListener { info ->
            when {
                // Downloaded earlier (even in a previous session) and never installed.
                info.installStatus() == InstallStatus.DOWNLOADED -> ready = true
                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> {
                    // Ask at most once a day, so a user who said "later" isn't nagged on every launch.
                    val now = System.currentTimeMillis()
                    if (now - prefs.getLong("update_asked_at", 0L) < DAY_MS) return@addOnSuccessListener
                    prefs.edit().putLong("update_asked_at", now).apply()
                    manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build())
                }
            }
        }
    }

    private companion object { const val DAY_MS = 24 * 60 * 60 * 1000L }
}
