package dev.catone.old_keep.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.catone.old_keep.receivers.ReminderReceiver
import dev.catone.old_keep.workers.ReminderWorker
import java.util.Calendar
import java.util.concurrent.TimeUnit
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
     *
     * @param noteId The note ID to include in the alarm intent
     * @param timeMillis The time to schedule the alarm (epoch millis)
     * @return true if scheduled successfully, false if permission denied or failed
     */
    fun schedule(noteId: String, timeMillis: Long): Boolean {
        // Check permission first
        if (!hasPermission()) {
            // Fallback to WorkManager if exact alarm permission denied
            return scheduleWithWorkManager(noteId, timeMillis)
        }

        return try {
            val intent =
                Intent(context, ReminderReceiver::class.java).apply {
                    action = "dev.catone.old_keep.REMINDER"
                    putExtra("note_id", noteId)
                }

            val pendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    noteId.hashCode(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    timeMillis,
                    pendingIntent,
                )
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, timeMillis, pendingIntent)
            }
            true
        } catch (e: SecurityException) {
            // Permission denied - fallback to WorkManager
            scheduleWithWorkManager(noteId, timeMillis)
        } catch (e: Exception) {
            // AlarmManager unavailable or other failure
            false
        }
    }

    /**
     * Cancel a scheduled reminder.
     *
     * @param noteId The note ID whose alarm should be cancelled
     */
    fun cancel(noteId: String) {
        try {
            val intent = Intent(context, ReminderReceiver::class.java)
            val pendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    noteId.hashCode(),
                    intent,
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
                )
            pendingIntent?.let { alarmManager.cancel(it) }
            // Also cancel WorkManager reminder if any
            cancelWorkManagerReminder(noteId)
        } catch (e: Exception) {
            // Silently ignore - cancel failure is not critical
        }
    }

    /**
     * Check if we have permission to schedule exact alarms. Returns true if permission is granted
     * or not required (older Android).
     */
    fun hasPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12+ requires checking canScheduleExactAlarms
            alarmManager.canScheduleExactAlarms()
        } else {
            true // Not required on older versions
        }
    }

    /**
     * Reschedule a recurring reminder. For recurring reminders, the next occurrence is calculated
     * from the current time (when the notification fires), not from the original scheduling date.
     *
     * @param noteId The note ID to reschedule
     * @param timeMillis The original reminder time (epoch millis) - used for time-of-day reference
     * @param recurring The recurring type (daily/weekly/monthly)
     * @return true if rescheduled successfully
     */
    fun rescheduleRecurring(
        noteId: String,
        timeMillis: Long,
        recurrenceUnit: String?,
        recurrenceInterval: Int? = 1,
    ): Boolean {
        if (recurrenceUnit == null) return false

        val nextTime =
            calculateNextRecurringFromCurrentTime(
                timeMillis,
                recurrenceUnit,
                recurrenceInterval ?: 1,
            )
        return schedule(noteId, nextTime)
    }

    /**
     * Calculate the next occurrence based on recurring type, starting from current time. This
     * ensures recurring reminders are scheduled from the date of notification, not from the
     * original scheduling date.
     */
    private fun calculateNextRecurringFromCurrentTime(
        originalTimeMillis: Long,
        recurrenceUnit: String,
        recurrenceInterval: Int,
    ): Long {
        // Get the time component (hour, minute, second) from the original reminder
        val originalCalendar = Calendar.getInstance().apply { timeInMillis = originalTimeMillis }
        val hour = originalCalendar.get(Calendar.HOUR_OF_DAY)
        val minute = originalCalendar.get(Calendar.MINUTE)
        val second = originalCalendar.get(Calendar.SECOND)

        // Start from current time and set the time components
        val calendar =
            Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, second)
                set(Calendar.MILLISECOND, 0)

                // If the calculated time is in the past, add the recurring interval
                if (before(Calendar.getInstance())) {
                    add(getCalendarUnit(recurrenceUnit), recurrenceInterval)
                }
            }

        return calendar.timeInMillis
    }

    /** Get the calendar unit for recurring type. */
    private fun getCalendarUnit(recurrenceUnit: String): Int {
        return when (recurrenceUnit.lowercase()) {
            "day" -> Calendar.DAY_OF_MONTH
            "week" -> Calendar.WEEK_OF_YEAR
            "month" -> Calendar.MONTH
            else -> Calendar.DAY_OF_MONTH
        }
    }

    /** Calculate the next occurrence based on recurring type (legacy, from fixed date). */
    private fun calculateNextRecurring(currentMillis: Long, recurring: String): Long {
        val calendar = Calendar.getInstance().apply { timeInMillis = currentMillis }

        return when (recurring.lowercase()) {
            "daily" -> {
                calendar.add(Calendar.DAY_OF_MONTH, 1)
                calendar.timeInMillis
            }
            "weekly" -> {
                calendar.add(Calendar.DAY_OF_MONTH, 7)
                calendar.timeInMillis
            }
            "monthly" -> {
                calendar.add(Calendar.MONTH, 1)
                calendar.timeInMillis
            }
            else -> currentMillis
        }
    }

    /** Check if a recurring type is valid. */
    fun isValidRecurring(type: String?): Boolean {
        return when (type?.lowercase()) {
            "daily",
            "weekly",
            "monthly",
            null -> true
            else -> false
        }
    }

    /**
     * Calculate the next valid reminder time during restore. For past reminders:
     * - If recurring: return next future occurrence
     * - If not recurring: return null (skip scheduling) For future reminders: return as-is
     */
    fun getNextValidReminderTime(
        reminderTime: Long,
        recurrenceUnit: String?,
        recurrenceInterval: Int? = 1,
    ): Long? {
        val now = System.currentTimeMillis()

        // If reminder is in the future, keep it as-is
        if (reminderTime > now) {
            return reminderTime
        }

        // If reminder is in the past and NOT recurring, skip it
        if (recurrenceUnit == null) {
            return null
        }

        // If reminder is in the past AND recurring, calculate next future occurrence
        return calculateNextRecurringAfterDate(
            reminderTime,
            recurrenceUnit,
            recurrenceInterval ?: 1,
            now,
        )
    }

    /**
     * Calculate the next occurrence after a given date, ensuring it's in the future. This is
     * similar to calculateNextRecurringFromCurrentTime but starts from the original reminder date
     * and advances until we pass the reference date.
     */
    private fun calculateNextRecurringAfterDate(
        originalTimeMillis: Long,
        recurrenceUnit: String,
        recurrenceInterval: Int,
        afterDate: Long,
    ): Long {
        // Get the time component (hour, minute, second) from the original reminder
        val originalCalendar = Calendar.getInstance().apply { timeInMillis = originalTimeMillis }
        val hour = originalCalendar.get(Calendar.HOUR_OF_DAY)
        val minute = originalCalendar.get(Calendar.MINUTE)
        val second = originalCalendar.get(Calendar.SECOND)

        // Start from the original reminder date and advance until we're past the reference date
        val calendar =
            Calendar.getInstance().apply {
                timeInMillis = originalTimeMillis
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, second)
                set(Calendar.MILLISECOND, 0)

                // Keep adding the recurrence interval until we're past the reference date
                while (timeInMillis <= afterDate) {
                    add(getCalendarUnit(recurrenceUnit), recurrenceInterval)
                }
            }

        return calendar.timeInMillis
    }

    /**
     * Schedule a reminder using WorkManager as fallback when exact alarm permission is denied. Uses
     * approximate timing with minimum delay.
     *
     * @param noteId The note ID to include in the alarm intent
     * @param timeMillis The time to schedule the alarm (epoch millis)
     * @return true if scheduled successfully
     */
    fun scheduleWithWorkManager(noteId: String, timeMillis: Long): Boolean {
        return try {
            val delay = maxOf(0, timeMillis - System.currentTimeMillis())

            val inputData = Data.Builder().putString("note_id", noteId).build()

            val workRequest =
                OneTimeWorkRequestBuilder<ReminderWorker>()
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .addTag("reminder_$noteId")
                    .setInputData(inputData)
                    .build()

            WorkManager.getInstance(context).enqueue(workRequest)
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Cancel a WorkManager reminder.
     *
     * @param noteId The note ID whose alarm should be cancelled
     */
    fun cancelWorkManagerReminder(noteId: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag("reminder_$noteId")
    }
}
