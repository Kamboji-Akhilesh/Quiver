package com.kamboji.quiver.ui.shell

import com.kamboji.quiver.Edition
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kamboji.quiver.ui.theme.AppKey

enum class ToastKind { Success, Error, Info }

data class ToastMsg(val text: String, val kind: ToastKind, val id: Long)

/**
 * In-memory UI state for the single-surface shell: which app is showing, which
 * overlays are open, theme, and the transient toast. Navigation state only —
 * durable data lives in the existing stores/ViewModels.
 */
class QuiverState {
    var app by mutableStateOf(AppKey.Hub)
    var settingsOpen by mutableStateOf(false)

    /** Screenshots sub-screen: "home" or "history". */
    var screenshotsScreen by mutableStateOf("home")

    /** One-shot: when true, the Calendar opens its new-entry composer on entry. */
    var calendarStartNew by mutableStateOf(false)

    /** One-shot: when true, Notes opens straight into a new-note editor on entry. */
    var notesStartNew by mutableStateOf(false)
    /** Set by the quick-start widget: Move starts recording this type as soon as it opens. */
    var moveStartType by mutableStateOf<String?>(null)

    /** One-shot: when true, Expenses opens its add-expense sheet on entry. */
    var expensesStartNew by mutableStateOf(false)

    var searchOpen by mutableStateOf(false)
    var aiOpen by mutableStateOf(false)

    /** One-shot: pre-filled AI input (from the share sheet); cleared on close. */
    var aiPrefill by mutableStateOf<String?>(null)

    /** One-shot: open the AI panel already listening (widget mic); cleared on close. */
    var aiStartMic by mutableStateOf(false)
    var launcherOpen by mutableStateOf(false)
    var toast by mutableStateOf<ToastMsg?>(null)

    /**
     * Bento personalization: pinned tiles sort to the top AND render as the
     * large featured size; unpinned tiles are small and pair into rows.
     */
    var editMode by mutableStateOf(false)
    val pinned = mutableStateMapOf(
        AppKey.Screenshots to false,
        AppKey.Currency to false,
        AppKey.Calendar to false,
        AppKey.Notes to false,
        AppKey.Expenses to false,
        AppKey.Focus to false,
        AppKey.Move to false,
    )


    fun closeOverlays() {
        searchOpen = false
        aiOpen = false
        launcherOpen = false
    }

    fun go(target: AppKey) {
        // Deep links, shortcuts and the AI can name a mini-app this edition doesn't have.
        if (!Edition.has(target)) return
        app = target
        screenshotsScreen = "home"
        closeOverlays()
    }

    fun toast(text: String, kind: ToastKind = ToastKind.Success) {
        toast = ToastMsg(text, kind, System.currentTimeMillis())
    }
}
