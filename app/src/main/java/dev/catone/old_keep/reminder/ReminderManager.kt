package dev.catone.old_keep.reminder

import dagger.hilt.android.scopes.ViewModelScoped
import dev.catone.old_keep.data.Note
import dev.catone.old_keep.services.ReminderScheduler
import javax.inject.Inject

/**
 * Manages reminder operations for notes. Encapsulates the logic for scheduling, cancelling, and
 * updating reminders, using ReminderScheduler for the actual alarm scheduling.
 */
@ViewModelScoped
class ReminderManager @Inject constructor(private val reminderScheduler: ReminderScheduler) {

    companion object {
        private const val TAG = "ReminderManager"
    }

    /**
     * Cancels the reminder for the given note if it exists.
     *
     * @param note The note whose reminder should be cancelled (null-safe)
     */
    fun cancelReminderIfExists(note: Note?) {
        note?.let { reminderScheduler.cancel(it.id) }
    }

    /**
     * Schedules a reminder for the given note if it has a valid reminder time.
     *
     * @param note The note to schedule reminder for
     * @return true if reminder was scheduled successfully or no reminder needed; false if
     *   scheduling was attempted but failed (e.g., permission denied)
     */
    fun scheduleReminderIfNeeded(note: Note): Boolean {
        val reminderTime = note.reminderTime ?: return true // No reminder set

        val nextValidTime =
            reminderScheduler.getNextValidReminderTime(
                reminderTime,
                note.reminderRecurrenceUnit,
                note.reminderRecurrenceInterval,
            ) ?: return true // Past non-recurring, skip

        return reminderScheduler.schedule(note.id, nextValidTime)
    }

    /**
     * Updates reminders for a note: cancels the old reminder (if any) and schedules a new one if
     * the new note has a reminder. This is the common pattern used when saving or updating notes.
     *
     * @param oldNote The previous version of the note (may be null for new notes)
     * @param newNote The new/updated note
     * @return true if scheduling succeeded or no scheduling needed; false if scheduling was
     *   attempted but failed (e.g., permission denied)
     */
    fun updateReminders(oldNote: Note?, newNote: Note): Boolean {
        // Cancel old reminder if existed
        cancelReminderIfExists(oldNote)

        // Schedule new reminder if present
        return scheduleReminderIfNeeded(newNote)
    }

    /** Checks if the app has permission to schedule exact alarms. */
    fun hasAlarmPermission(): Boolean = reminderScheduler.hasPermission()
}
