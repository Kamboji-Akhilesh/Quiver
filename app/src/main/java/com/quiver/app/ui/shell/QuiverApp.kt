package com.quiver.app.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import com.quiver.app.ui.locale.tr
import com.quiver.app.R
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.quiver.app.ui.calendar.CalendarScreen
import com.quiver.app.ui.components.Aurora
import com.quiver.app.ui.currency.CurrencyScreen
import com.quiver.app.ui.expenses.ExpensesScreen
import com.quiver.app.ui.focus.FocusScreen
import com.quiver.app.ui.move.MoveScreen
import com.quiver.app.ui.hub.HubScreen
import com.quiver.app.ui.ai.QuiverAiPanel
import com.quiver.app.ui.notes.NotesScreen
import com.quiver.app.ui.onboarding.OnboardingOverlay
import com.quiver.app.ui.onboarding.PermissionGate
import com.quiver.app.ui.screenshots.ScreenshotsScreen
import com.quiver.app.ui.theme.Accents
import com.quiver.app.ui.theme.AppKey
import com.quiver.app.ui.settings.SettingsScreen
import com.quiver.app.ui.theme.Quiver
import com.quiver.app.ui.theme.ThemeSettings
import com.quiver.app.ui.theme.QuiverTheme

/**
 * The whole app as one surface: an aurora-washed background, the active mini-app
 * screen, the floating dock, and any open overlays (search / AI / launcher /
 * sheet) plus the toast — all sharing one [QuiverState].
 */
@Composable
fun QuiverApp(
    command: ShellCommand? = null,
    onCommandConsumed: () -> Unit = {},
    updateReady: Boolean = false,
    onInstallUpdate: () -> Unit = {},
    showOnboarding: Boolean = false,
    onOnboarded: () -> Unit = {},
) {
    val state = remember { QuiverState() }
    var onboarding by remember { mutableStateOf(showOnboarding) }

    // Apply a deep-link command (app shortcut / share router) exactly once.
    LaunchedEffect(command) {
        if (command != null) {
            command.applyTo(state)
            onCommandConsumed()
        }
    }

    // System back: unwind overlays/screens instead of leaving the app. Disabled
    // (falls through to exit) only when sitting on the Hub with nothing open.
    val onHubIdle = state.app == AppKey.Hub && !state.searchOpen && !state.aiOpen &&
        !state.launcherOpen && !state.settingsOpen
    BackHandler(enabled = !onHubIdle) {
        when {
            state.searchOpen -> state.searchOpen = false
            state.aiOpen -> state.aiOpen = false
            state.launcherOpen -> state.launcherOpen = false
            state.app == AppKey.Screenshots && state.screenshotsScreen != "home" -> state.screenshotsScreen = "home"
            state.app != AppKey.Hub -> state.go(AppKey.Hub)
        }
    }

    QuiverTheme(dark = ThemeSettings.isDark(), app = state.app) {
        val colors = Quiver.colors
        val accent = Quiver.accent
        Box(Modifier.fillMaxSize().background(colors.bg)) {
            Aurora(accent)

            // Active screen (sits under the dock; screens reserve bottom padding).
            Box(Modifier.fillMaxSize().statusBarsPadding()) {
                when (state.app) {
                    AppKey.Hub -> HubScreen(state)
                    AppKey.Screenshots -> ScreenshotsScreen(state)
                    AppKey.Currency -> CurrencyScreen(state)
                    AppKey.Calendar -> CalendarScreen(state)
                    AppKey.Notes -> NotesScreen(state)
                    AppKey.Expenses -> ExpensesScreen(state)
                    AppKey.Focus -> FocusScreen(state)
                    AppKey.Move -> MoveScreen(state)
                }
            }

            if (state.settingsOpen) SettingsScreen(state)
            // Apps is a page of its own, so the dock stays over it.
            if (state.launcherOpen) Launcher(state)

            // Dock — only on Home, so sub-screen sheets are never covered by it.
            AnimatedVisibility(
                visible = state.app == AppKey.Hub && !state.settingsOpen,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
            ) {
                Dock(state)
            }

            // Overlays (each draws its own scrim / sheet, above the dock)
            if (state.searchOpen) SearchOverlay(state)
            if (state.aiOpen) QuiverAiPanel(
                initialInput = state.aiPrefill,
                startMic = state.aiStartMic,
                onClose = { state.aiOpen = false; state.aiPrefill = null; state.aiStartMic = false },
            )

            // First-run onboarding covers the whole shell until dismissed.
            if (onboarding) {
                OnboardingOverlay { openAi ->
                    onboarding = false
                    onOnboarded()
                    if (openAi) {
                        state.closeOverlays()
                        state.aiOpen = true
                    }
                }
            }

            // Re-ask for whatever a mini-app still needs each time it's opened.
            var gateClosed by remember(state.app) { mutableStateOf(false) }
            if (!onboarding && !gateClosed && !state.settingsOpen) {
                PermissionGate(state.app) { gateClosed = true }
            }

            // A Play update finished downloading: one tap installs it and restarts.
            if (updateReady && !onboarding) {
                Text(
                    tr(R.string.update_ready),
                    color = accent.on, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp)
                        .clip(RoundedCornerShape(100.dp)).background(accent.a)
                        .clickable(onClick = onInstallUpdate).padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }

            // Toast on top of everything
            ToastHost(
                state,
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .fillMaxWidth(),
            )
        }
    }
}
