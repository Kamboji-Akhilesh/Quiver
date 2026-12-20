package com.quiver.app.calendar.alert

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri

/**
 * The tune call-style reminders play: one of the phone's built-in alarm sounds,
 * chosen for this app only. Played on the ALARM stream so it rings in silent /
 * vibrate mode (like the Clock app) and never sounds like an incoming call.
 */
object AlertTune {
    private const val KEY = "alert_tune"

    val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun default(): Uri =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    fun uri(c: Context): Uri =
        c.getSharedPreferences("quiver_prefs", Context.MODE_PRIVATE).getString(KEY, null)?.let(Uri::parse) ?: default()

    fun set(c: Context, uri: Uri?) {
        c.getSharedPreferences("quiver_prefs", Context.MODE_PRIVATE).edit().apply {
            if (uri == null) remove(KEY) else putString(KEY, uri.toString())
        }.apply()
    }

    /** The chosen tune, or the default if it was removed from the phone. */
    fun ringtone(c: Context): Ringtone? =
        (RingtoneManager.getRingtone(c, uri(c)) ?: RingtoneManager.getRingtone(c, default()))
            ?.apply { audioAttributes = attrs }

    fun title(c: Context): String = runCatching { ringtone(c)?.getTitle(c) }.getOrNull().orEmpty()
}
