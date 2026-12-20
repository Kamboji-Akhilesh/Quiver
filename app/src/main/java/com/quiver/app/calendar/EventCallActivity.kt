package com.quiver.app.calendar


import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.quiver.app.R
import android.media.Ringtone
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.quiver.app.ai.VoiceController
import com.quiver.app.ai.tts.ReminderScript
import com.quiver.app.ai.tts.ReminderSpeaker
import com.quiver.app.ai.tts.ReminderVoiceSettings
import com.quiver.app.calendar.alert.AlertNotifier
import com.quiver.app.calendar.alert.AlertScheduler
import com.quiver.app.calendar.alert.AlertTune
import com.quiver.app.calendar.data.AlertLead
import com.quiver.app.calendar.data.AlertStyle
import com.quiver.app.calendar.data.CalendarEntry
import com.quiver.app.calendar.data.CalendarStore
import com.quiver.app.calendar.data.EntryType
import com.quiver.app.ui.calendar.ReminderCallScreen
import com.quiver.app.ui.theme.Accents
import com.quiver.app.ui.theme.AppKey
import com.quiver.app.ui.theme.QuiverTheme
import java.util.Locale

/** Full-screen, ring-until-accept call alert that reads the reminder aloud. */
class EventCallActivity : ComponentActivity() {

    private var ringtone: Ringtone? = null
    private var muted = false
    private val voice by lazy { VoiceController(this) }
    private val settings by lazy { ReminderVoiceSettings(this) }
    private val speaker by lazy { ReminderSpeaker(this) }

    /** The user-selected reminder-voice language (Settings picker writes this). */
    private val lang get() = settings.language()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val id = intent.getLongExtra("id", -1L)
        val stored = CalendarStore(this).getAll().firstOrNull { it.id == id }
        // Fall back to the title passed in the intent (e.g. the connectivity test,
        // or if the entry was removed) so the call still shows.
        val entry = stored ?: intent.getStringExtra("title")?.let { t ->
            CalendarEntry(
                id = id, type = EntryType.EVENT, title = t, startMillis = System.currentTimeMillis(),
                endMillis = null, allDay = false, done = false,
                alertStyle = AlertStyle.CALL, alertLead = AlertLead.AT_TIME,
                createdAtMillis = System.currentTimeMillis(),
            )
        }
        if (entry == null) { finish(); return }

        getSystemService(NotificationManager::class.java).cancel(AlertNotifier.notificationId(id))

        // Warm up the voice engine now so it's initialised by the time the user
        // accepts (the platform TTS init is async and was missing the first line).
        speaker

        startRinging()

        setContent {
            QuiverTheme(dark = true, app = AppKey.Calendar) {
                ReminderCallScreen(
                    title = entry.title,
                    isTask = entry.isTask,
                    onAccept = { accept(entry) },
                    onToggleSpeaker = { toggleSpeaker(entry) },
                    onSnooze = { mins -> snooze(entry, mins) },
                    onVoice = { listenForCommand(entry) },
                    onDismiss = { finishCall() },
                    onMarkDone = { markDone(entry) },
                )
            }
        }
    }

    private fun startRinging() {
        runCatching {
            ringtone = AlertTune.ringtone(this)?.apply {
                isLooping = true
                play()
            }
        }
    }

    private fun stopRinging() {
        runCatching { ringtone?.stop() }
        ringtone = null
    }

    /** On accept: stop ringing, greet, and read the reminder aloud ~3 times. */
    private fun accept(entry: CalendarEntry) {
        stopRinging()
        speakAlert(entry)
    }

    private fun speakAlert(entry: CalendarEntry) {
        if (muted) return
        val text = ReminderScript.full(entry.title, entry.isTask, lang.code)
        speaker.speak(text, ReminderScript.effectiveLanguage(lang.code))
    }

    private fun toggleSpeaker(entry: CalendarEntry) {
        muted = !muted
        if (muted) speaker.silence() else speakAlert(entry)
    }

    private fun snooze(entry: CalendarEntry, minutes: Int) {
        AlertScheduler.snooze(this, entry.id, System.currentTimeMillis() + minutes * 60_000L)
        speaker.speak(ReminderScript.snoozeConfirm(minutes, lang.code), ReminderScript.effectiveLanguage(lang.code))
        finishCallDelayed()
    }

    private var pendingVoiceEntry: CalendarEntry? = null
    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val e = pendingVoiceEntry ?: return@registerForActivityResult
        if (ok) listenForCommand(e) else tell(R.string.call_voice_needs_mic)
    }

    private fun tell(res: Int) = Toast.makeText(this, getString(res), Toast.LENGTH_LONG).show()

    /** Listens for a spoken command and reschedules / completes / dismisses. */
    private fun listenForCommand(entry: CalendarEntry) {
        // The button used to do nothing when the mic permission was missing: the
        // recogniser errored silently. Ask for it here, and say so if it can't run.
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingVoiceEntry = entry
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (!voice.sttAvailable()) { tell(R.string.call_voice_unavailable); return }
        speaker.silence()
        tell(R.string.call_listening)
        voice.startListening(
            lang,
            onPartial = {},
            onResult = { text -> if (text.isBlank()) didntCatch() else handleCommand(entry, text) },
            onError = { didntCatch() },
        )
    }

    private fun didntCatch() {
        tell(R.string.call_didnt_catch)
        speaker.speak(ReminderScript.didntCatch(lang.code), ReminderScript.effectiveLanguage(lang.code))
    }

    private fun handleCommand(entry: CalendarEntry, spoken: String) {
        val t = spoken.lowercase(Locale.getDefault())
        when {
            entry.isTask && (t.contains("done") || t.contains("complete") || t.contains("finish")) -> markDone(entry)
            t.contains("dismiss") || t.contains("cancel") || t.contains("stop") || t == "no" -> finishCall()
            else -> {
                val mins = parseSnoozeMinutes(t)
                if (mins != null) snooze(entry, mins)
                else speaker.speak(ReminderScript.howToReschedule(lang.code), ReminderScript.effectiveLanguage(lang.code))
            }
        }
    }

    /** Extracts a snooze duration in minutes from a spoken phrase, or null. */
    private fun parseSnoozeMinutes(text: String): Int? {
        val num = Regex("(\\d+)").find(text)?.value?.toIntOrNull()
        return when {
            text.contains("tomorrow") || text.contains("कल") -> 24 * 60
            text.contains("hour") || text.contains("घंट") -> (num ?: 1) * 60
            text.contains("half") || text.contains("आधा") -> 30
            num != null -> num // "15 minutes", "in 15", "15 मिनट"
            text.contains("min") -> 10
            else -> null
        }
    }

    private fun markDone(entry: CalendarEntry) {
        val store = CalendarStore(this)
        store.getAll().firstOrNull { it.id == entry.id }?.let { store.put(it.copy(done = true)) }
        AlertScheduler.cancel(this, entry.id)
        finishCall()
    }

    private fun finishCall() {
        stopRinging()
        speaker.silence()
        voice.stopListening()
        finish()
    }

    /** Let a short confirmation utterance finish before closing. */
    private fun finishCallDelayed() {
        stopRinging()
        voice.stopListening()
        window.decorView.postDelayed({ runCatching { finish() } }, 2200)
    }

    override fun onDestroy() {
        stopRinging()
        runCatching { speaker.release() }
        runCatching { voice.release() }
        super.onDestroy()
    }
}
