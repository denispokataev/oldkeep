package dev.catone.old_keep.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import dev.catone.old_keep.data.AppDatabase
import dev.catone.old_keep.services.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/**
 * Broadcast receiver for device boot completion.
 *
 * Reschedules all reminders from the database after device reboot. Alarms are automatically
 * cancelled on reboot, so we need to restore them.
 *
 * Error handling:
 * - Database errors → logged, boot process continues
 * - Individual note failures → logged, other notes still processed
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
        private const val TIMEOUT_MS = 10000L // 10 seconds
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }

        // Launch coroutine on IO dispatcher with timeout protection
        CoroutineScope(Dispatchers.IO).launch {
            try {
                withTimeout(TIMEOUT_MS) {
                    val db = AppDatabase.getDatabase(context)
                    // Get all notes and filter for those with reminders that are not archived
                    val allNotes = db.noteDao().getAllNotes()
                    val notesWithReminders = allNotes.filter {
                        !it.archived && it.reminderTime != null
                    }

                    val scheduler = ReminderScheduler(context)

                    for (note in notesWithReminders) {
                        try {
                            val reminderTime = note.reminderTime!!
                            val nextTime =
                                scheduler.getNextValidReminderTime(
                                    reminderTime,
                                    note.reminderRecurrenceUnit,
                                    note.reminderRecurrenceInterval ?: 1,
                                )

                            if (nextTime != null) {
                                scheduler.schedule(note.id, nextTime)
                            }
                        } catch (e: Exception) {
                            Log.e(
                                TAG,
                                "BootReceiver: Failed to reschedule reminder for note: ${note.id}",
                                e,
                            )
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "BootReceiver: Operation timed out after ${TIMEOUT_MS}ms", e)
            } catch (e: Exception) {
                Log.e(TAG, "BootReceiver: Critical error during boot rescheduling", e)
            }
        }
    }
}
