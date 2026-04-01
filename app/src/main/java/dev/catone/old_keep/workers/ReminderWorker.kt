package dev.catone.old_keep.workers

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.catone.old_keep.data.AppDatabase
import dev.catone.old_keep.receivers.ReminderReceiver
import dev.catone.old_keep.services.ReminderScheduler

/**
 * WorkManager worker for reminders when exact alarm permission is denied. Provides approximate
 * timing as fallback for AlarmManager.
 */
class ReminderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "ReminderWorker"
    }

    override suspend fun doWork(): Result {
        val noteId = inputData.getString("note_id") ?: return Result.failure()

        return try {
            val db = AppDatabase.getDatabase(applicationContext)
            val note = db.noteDao().getById(noteId)

            if (note == null) {
                return Result.failure()
            }

            // Show notification via broadcast
            val intent =
                Intent(applicationContext, ReminderReceiver::class.java).apply {
                    action = "dev.catone.old_keep.REMINDER"
                    putExtra("note_id", noteId)
                }
            applicationContext.sendBroadcast(intent)

            // Reschedule if recurring
            note.reminderRecurrenceUnit?.let { unit ->
                note.reminderTime?.let { reminderTime ->
                    val scheduler = ReminderScheduler(applicationContext)
                    scheduler.rescheduleRecurring(
                        noteId,
                        reminderTime,
                        unit,
                        note.reminderRecurrenceInterval,
                    )
                }
            }

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error processing reminder for note: $noteId", e)
            Result.failure()
        }
    }
}
