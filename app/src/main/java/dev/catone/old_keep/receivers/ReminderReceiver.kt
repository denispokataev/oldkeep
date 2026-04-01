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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.catone.old_keep.R
import dev.catone.old_keep.data.AppDatabase
import dev.catone.old_keep.data.Note
import dev.catone.old_keep.data.NotificationSettings
import dev.catone.old_keep.services.ReminderScheduler
import dev.catone.old_keep.ui.MainActivity
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Broadcast receiver for alarm triggers. Shows notification when reminder fires.
 *
 * Error handling:
 * - Invalid intent → log error, no crash
 * - Note not found → log warning, no notification
 * - Notification permission denied → log, no notification
 */
@AndroidEntryPoint
class ReminderReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ReminderReceiver"
        private const val TIMEOUT_MS = 10000L // 10 seconds
    }

    @Inject lateinit var notificationSettings: NotificationSettings

    override fun onReceive(context: Context, intent: Intent) {
        val noteId =
            intent.getStringExtra("note_id")
                ?: run {
                    Log.w(TAG, "onReceive: Invalid intent - missing note_id")
                    return
                }

        // Launch coroutine on IO dispatcher with timeout protection
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeout(TIMEOUT_MS) {
                    val db = AppDatabase.getDatabase(context)
                    val note = db.noteDao().getById(noteId)

                    if (note == null) {
                        // Note not found - may have been deleted
                        Log.w(TAG, "onReceive: Note not found with id: $noteId")
                        return@withTimeout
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
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(
                    TAG,
                    "onReceive: Operation timed out after ${TIMEOUT_MS}ms for note: $noteId",
                    e,
                )
            } catch (e: Exception) {
                Log.e(TAG, "onReceive: Error processing reminder for note: $noteId", e)
            }
        }
    }

    private suspend fun showNotification(context: Context, note: Note) {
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
        try {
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
        } catch (e: Exception) {
            Log.e(TAG, "showNotification: Failed to get notification privacy setting", e)
            // Default to private
            builder.setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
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
