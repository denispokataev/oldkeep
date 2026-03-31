package dev.catone.old_keep.receivers

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.catone.old_keep.R
import dev.catone.old_keep.data.AppDatabase
import dev.catone.old_keep.data.Note
import dev.catone.old_keep.data.NotificationSettings
import dev.catone.old_keep.services.ReminderScheduler
import dev.catone.old_keep.ui.MainActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Broadcast receiver for alarm triggers. Shows notification when reminder fires.
 *
 * Error handling:
 * - Invalid intent → log error, no crash
 * - Note not found → log warning, no notification
 * - Notification permission denied → log, no notification
 */
class ReminderReceiver : BroadcastReceiver() {

    companion object {
        private lateinit var notificationSettings: NotificationSettings

        fun setNotificationSettings(settings: NotificationSettings) {
            notificationSettings = settings
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val noteId =
            intent.getStringExtra("note_id")
                ?: run {
                    // Invalid intent - no note_id
                    return
                }

        runBlocking {
            try {
                val db = AppDatabase.getDatabase(context)
                val note = db.noteDao().getById(noteId)

                if (note == null) {
                    // Note not found - may have been deleted
                    return@runBlocking
                }

                showNotification(context, note)

                // Reschedule if recurring
                note.reminderRecurrenceUnit?.let { unit ->
                    note.reminderTime?.let { reminderTime ->
                        val scheduler = ReminderScheduler(context)
                        scheduler.rescheduleRecurring(
                            noteId,
                            reminderTime,
                            unit,
                            note.reminderRecurrenceInterval,
                        )
                    }
                }
            } catch (e: Exception) {
                // Database or other error - log and return
            }
        }
    }

    private fun showNotification(context: Context, note: Note) {
        // Check notification permission (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
        }

        val channelId = "reminder_notifications"
        val title = note.title.take(50).ifEmpty { "Reminder" }
        val content = note.content.take(100)

        // Create notification channel if needed
        createNotificationChannel(context, channelId)

        // Build notification with privacy based on user setting
        val clickIntent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                putExtra("note_id", note.id)
            }
        val pendingIntent =
            PendingIntent.getActivity(
                context,
                note.id.hashCode(),
                clickIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        val builder =
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(content)
                .setStyle(NotificationCompat.BigTextStyle().bigText(content))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)

        // Apply privacy settings based on user preference
        runBlocking {
            val areNotificationsPublic = notificationSettings.areNotificationsPublic.first()
            if (areNotificationsPublic) {
                builder.setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            } else {
                builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                builder.setPublicVersion(
                    NotificationCompat.Builder(context, channelId)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle("Reminder")
                        .setContentText("Tap to view your reminder")
                        .build()
                )
            }
        }

        val notification = builder.build()

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(note.id.hashCode(), notification)
    }

    private fun createNotificationChannel(context: Context, channelId: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                NotificationChannel(channelId, "Reminders", NotificationManager.IMPORTANCE_HIGH)
                    .apply {
                        description = "Time-based reminder notifications"
                        enableVibration(true)
                    }

            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }
}
