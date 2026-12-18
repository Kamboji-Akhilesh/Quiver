package com.quiver.app.screenshots.notification

import com.quiver.app.ui.locale.displayName

import com.quiver.app.ui.locale.tr
import android.app.*
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import com.quiver.app.screenshots.SmartTimer
import com.quiver.app.R
import com.quiver.app.screenshots.data.SettingsManager
import com.quiver.app.screenshots.data.models.DeleteDelay
import com.quiver.app.screenshots.receiver.CancelReceiver
import com.quiver.app.screenshots.search.OcrIndexer
import com.quiver.app.screenshots.ui.EditDelayActivity
import com.quiver.app.screenshots.worker.DeleteWorker
import java.util.UUID

object ScreenshotNotification {

    private fun marks(c: Context) = c.getSharedPreferences("ss_user_choice", Context.MODE_PRIVATE)

    /** The user cancelled or picked their own time for [uri]: smart timers must never touch it again. */
    fun markUserChoice(c: Context, uri: Uri) { marks(c).edit().putBoolean(uri.toString(), true).apply() }
    private fun hasUserChoice(c: Context, uri: Uri) = marks(c).getBoolean(uri.toString(), false)

    fun handleScreenshot(context: Context, uri: Uri) {
        val delay = SettingsManager.getDelay(context)

        Log.d("SS_APP", "ScreenshotNotification: handleScreenshot uri=$uri delay=${delay.value} ${delay.unit.name}")

        // Use uri hashcode as unique notification ID so each screenshot has its own notification
        val notificationId = uri.hashCode()

        // OCR now — the image is guaranteed to still exist at detection time, so
        // its text is searchable even after auto-clean removes the file later.
        // Schedule deletion and get the unique work ID (pass notificationId so worker can dismiss it)
        val workId = DeleteWorker.schedule(context, uri, delay, notificationId)

        // Once the text is read, a receipt/ticket gets longer and a code or text-less image shorter.
        OcrIndexer.onScreenshot(context, uri) { text ->
            if (!SettingsManager.smartTimers(context) || hasUserChoice(context, uri)) return@onScreenshot
            val smart = SmartTimer.pick(text, delay)
            if (smart == delay) return@onScreenshot
            // The user already cancelled it or picked their own time: leave that alone.
            val wm = androidx.work.WorkManager.getInstance(context)
            if (wm.getWorkInfoById(workId).get()?.state != androidx.work.WorkInfo.State.ENQUEUED) return@onScreenshot
            wm.cancelWorkById(workId)
            val newId = DeleteWorker.schedule(context, uri, smart, notificationId)
            // A Cancel/Edit that landed during the swap wins: undo ours (closes the check-then-act gap).
            if (hasUserChoice(context, uri)) { wm.cancelWorkById(newId); return@onScreenshot }
            showNotification(context, uri, newId, smart, notificationId)
        }

        // Show the notification
        showNotification(context, uri, workId, delay, notificationId)
    }

    fun showUpdatedNotification(context: Context, uri: Uri, workId: UUID, delay: DeleteDelay) {
        val notificationId = uri.hashCode()
        showNotification(context, uri, workId, delay, notificationId)
    }

    private fun showNotification(context: Context, uri: Uri, workId: UUID, delay: DeleteDelay, notificationId: Int) {

        val channelId = "screenshot_channel"
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                channelId,
                tr(R.string.shotnotif_screenshot_cleanup),
                NotificationManager.IMPORTANCE_HIGH
            )
            context.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        // Edit intent - opens EditDelayActivity with the work data
        val editIntent = Intent(context, EditDelayActivity::class.java).apply {
            putExtra("work_id", workId.toString())
            putExtra("notification_id", notificationId)
            putExtra("uri", uri.toString())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val editPendingIntent = PendingIntent.getActivity(
            context,
            notificationId + 2,
            editIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Pass the work ID and notification ID to the cancel receiver
        val cancelIntent = Intent(context, CancelReceiver::class.java).apply {
            putExtra("work_id", workId.toString())
            putExtra("notification_id", notificationId)
            putExtra("uri", uri.toString())
        }
        val cancelPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val saveIntent = Intent(context, com.quiver.app.screenshots.receiver.SaveToNotesReceiver::class.java).apply {
            putExtra("notification_id", notificationId)
            putExtra("uri", uri.toString())
        }
        val savePendingIntent = PendingIntent.getBroadcast(context, notificationId + 3, saveIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val text = tr(R.string.shotnotif_will_delete_in_x, delay.displayName)

        val notification = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setGroup(channelId) // never let Android bundle Quiver's notifications — see ExpenseCapture
            .setContentTitle(tr(R.string.shotnotif_screenshot_captured))
            .setContentText(text)
            .addAction(Notification.Action.Builder(null, tr(R.string.shotnotif_cancel), cancelPendingIntent).build())
            .addAction(Notification.Action.Builder(null, tr(R.string.shotnotif_edit_time), editPendingIntent).build())
            .addAction(Notification.Action.Builder(null, "Save to Notes", savePendingIntent).build())
            .setAutoCancel(true)
            .setColor(context.getColor(R.color.md_theme_light_primary))
            .build()

        context.getSystemService(NotificationManager::class.java)
            .notify(notificationId, notification)
    }
}

