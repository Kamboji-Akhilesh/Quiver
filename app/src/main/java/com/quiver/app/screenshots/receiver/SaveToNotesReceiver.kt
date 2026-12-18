package com.quiver.app.screenshots.receiver

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.quiver.app.notes.data.Note
import com.quiver.app.notes.data.NotesStore
import com.quiver.app.screenshots.search.ScreenshotOcr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The notification's "Save to Notes": reads the screenshot's text on the phone and keeps it as a note. */
class SaveToNotesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.getStringExtra("uri")?.let(Uri::parse) ?: return
        val notificationId = intent.getIntExtra("notification_id", -1)
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            val text = runCatching { ScreenshotOcr.recognize(app, uri) }.getOrDefault("").trim()
            val msg = if (text.isEmpty()) "No text found in this screenshot" else {
                val store = NotesStore(app)
                val now = System.currentTimeMillis()
                store.put(Note(store.nextId(), "Screenshot", text, createdAtMillis = now, updatedAtMillis = now))
                "Saved to Notes"
            }
            if (notificationId != -1 && text.isNotEmpty()) app.getSystemService(NotificationManager::class.java).cancel(notificationId)
            withContext(Dispatchers.Main) { Toast.makeText(app, msg, Toast.LENGTH_SHORT).show() }
            pending.finish()
        }
    }
}
