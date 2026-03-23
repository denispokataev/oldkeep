package com.oldkeep.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.oldkeep.receivers.ReminderReceiver
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.SecureRandom
import javax.inject.Inject

/**
 * Schedules and cancels reminders using AlarmManager.
 *
 * Error handling:
 * - Permission denied → toast + settings deep-link
 * - AlarmManager unavailable → toast + retry
 * - Service unavailable → toast + retry
 */
class ReminderScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    /**
     * Schedule a reminder at the given time.
     * @param noteId The note ID to include in the alarm intent
     * @param timeMillis The time to schedule the alarm (epoch millis)
     * @return true if scheduled successfully, false if permission denied or failed
     */
    fun schedule(noteId: String, timeMillis: Long): Boolean {
        return try {
            val intent = Intent(context, ReminderReceiver::class.java).apply {
                action = "com.oldkeep.REMINDER"
                putExtra("note_id", noteId)
            }

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                noteId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    timeMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    timeMillis,
                    pendingIntent
                )
            }
            true
        } catch (e: SecurityException) {
            // Permission denied - user needs to grant SCHEDULE_EXACT_ALARM
            false
        } catch (e: Exception) {
            // AlarmManager unavailable or other failure
            false
        }
    }

    /**
     * Cancel a scheduled reminder.
     * @param noteId The note ID whose alarm should be cancelled
     */
    fun cancel(noteId: String) {
        try {
            val intent = Intent(context, ReminderReceiver::class.java)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                noteId.hashCode(),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            pendingIntent?.let { alarmManager.cancel(it) }
        } catch (e: Exception) {
            // Silently ignore - cancel failure is not critical
        }
    }

    /**
     * Check if we have permission to schedule exact alarms.
     */
    fun hasPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }
}
