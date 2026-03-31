package dev.catone.old_keep.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.catone.old_keep.data.AppDatabase
import dev.catone.old_keep.services.ReminderScheduler
import kotlinx.coroutines.runBlocking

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

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }

        runBlocking {
            try {
                val db = AppDatabase.getDatabase(context)
                // Get all notes and filter for those with reminders that are not archived
                val allNotes = db.noteDao().getAllNotes()
                val notesWithReminders = allNotes.filter { !it.archived && it.reminderTime != null }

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
                        // Log error for this note but continue with others
                        e.printStackTrace()
                    }
                }
            } catch (e: Exception) {
                // Database or other critical error - log but don't crash
                e.printStackTrace()
            }
        }
    }
}
