package com.kamboji.quiver.ui.shell

import com.kamboji.quiver.move.MoveType
import android.content.Intent
import com.kamboji.quiver.ui.theme.AppKey

/**
 * A one-shot instruction carried into the shell by a launch intent. App
 * shortcuts and the share router use these to land the user on the right
 * screen (optionally opening its composer or the AI panel) instead of the Hub.
 */
data class ShellCommand(
    val target: AppKey? = null,
    val startNew: Boolean = false,
    val openAi: Boolean = false,
    val aiPrefill: String? = null,
    val aiMic: Boolean = false,
    val toast: String? = null,
    /** Screenshots sub-screen to land on ("history", "search"); ignored for other targets. */
    val screen: String? = null,
    /** A Move activity type to start recording straight away (the quick-start widget). */
    val moveStart: String? = null,
    /** Open Settings (Health Connect's "why does this app need access" link lands here). */
    val openSettings: Boolean = false,
    /** Distinguishes two identical commands so the shell re-applies both. */
    val nonce: Long = System.currentTimeMillis(),
) {
    fun applyTo(state: QuiverState) {
        target?.let { state.go(it) }
        if (target == AppKey.Screenshots && screen != null) state.screenshotsScreen = screen
        if (startNew) when (target) {
            AppKey.Notes -> state.notesStartNew = true
            AppKey.Calendar -> state.calendarStartNew = true
            AppKey.Expenses -> state.expensesStartNew = true
            else -> {}
        }
        if (openAi) {
            state.closeOverlays()
            state.aiPrefill = aiPrefill
            state.aiStartMic = aiMic
            state.aiOpen = true
        }
        toast?.let { state.toast(it) }
        moveStart?.let { state.go(AppKey.Move); state.moveStartType = it }
        if (openSettings) { state.closeOverlays(); state.settingsOpen = true }
    }

    companion object {
        // Static app shortcuts (res/xml/shortcuts.xml) target these actions.
        const val ACTION_NEW_NOTE = "com.kamboji.quiver.NEW_NOTE"
        const val ACTION_NEW_TASK = "com.kamboji.quiver.NEW_TASK"
        const val ACTION_ADD_EXPENSE = "com.kamboji.quiver.ADD_EXPENSE"
        const val ACTION_ASK_AI = "com.kamboji.quiver.ASK_AI"

        // Generic "open this screen" used by the share router after it has
        // already written the shared data into a store.
        const val ACTION_OPEN = "com.kamboji.quiver.OPEN"
        const val ACTION_START_MOVE = "com.kamboji.quiver.START_MOVE"
        /** A non-exported alias of the shell: intents through it can only come from Quiver itself. */
        const val INTERNAL_ENTRY = "com.kamboji.quiver.ui.shell.InternalEntry"

        private fun internal(intent: Intent) = intent.component?.className == INTERNAL_ENTRY
        const val EXTRA_MOVE_TYPE = "quiver.move_type"
        const val EXTRA_TARGET = "quiver.target"
        const val EXTRA_START_NEW = "quiver.start_new"
        const val EXTRA_TOAST = "quiver.toast"
        const val EXTRA_SCREEN = "quiver.screen"
        const val EXTRA_AI_PREFILL = "quiver.ai_prefill"
        const val EXTRA_AI_MIC = "quiver.ai_mic"

        fun fromIntent(intent: Intent?): ShellCommand? = when (intent?.action) {
            ACTION_NEW_NOTE -> ShellCommand(AppKey.Notes, startNew = true)
            ACTION_NEW_TASK -> ShellCommand(AppKey.Calendar, startNew = true)
            ACTION_ADD_EXPENSE -> ShellCommand(AppKey.Expenses, startNew = true)
            ACTION_ASK_AI -> ShellCommand(
                openAi = true,
                aiPrefill = intent.getStringExtra(EXTRA_AI_PREFILL),
                aiMic = intent.getBooleanExtra(EXTRA_AI_MIC, false),
            )
            "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE", "android.intent.action.VIEW_PERMISSION_USAGE" -> ShellCommand(openSettings = true)
            // Only through the non-exported entry (the widget): an exported one would let any app start GPS tracking.
            ACTION_START_MOVE -> intent.getStringExtra(EXTRA_MOVE_TYPE)
                ?.takeIf { internal(intent) && it in MoveType.entries.map { t -> t.name } }
                ?.let { ShellCommand(moveStart = it) }
            ACTION_OPEN -> ShellCommand(
                target = intent.getStringExtra(EXTRA_TARGET)
                    ?.let { t -> AppKey.entries.firstOrNull { it.name == t } },
                startNew = intent.getBooleanExtra(EXTRA_START_NEW, false),
                // Any app can open the shell; only Quiver's own entry may put words in its mouth.
                toast = intent.getStringExtra(EXTRA_TOAST)?.takeIf { internal(intent) },
                screen = intent.getStringExtra(EXTRA_SCREEN),
            )
            else -> null
        }
    }
}
