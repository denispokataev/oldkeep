package dev.catone.old_keep.ui.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.catone.old_keep.data.BackupManager
import dev.catone.old_keep.data.DatabaseEncryptionManager
import dev.catone.old_keep.data.Note
import dev.catone.old_keep.data.NoteRepository
import dev.catone.old_keep.data.NotificationSettings
import dev.catone.old_keep.reminder.ReminderManager
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** ViewModel for Note operations. Handles UI-related data and business logic. */
@HiltViewModel
class NoteViewModel
@Inject
constructor(
    application: Application,
    private val repository: NoteRepository,
    private val reminderManager: ReminderManager,
    private val backupManager: BackupManager,
    private val databaseEncryptionManager: DatabaseEncryptionManager,
    private val notificationSettings: NotificationSettings,
) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "NoteViewModel"
    }

    // Current note being edited
    private val _currentNote = MutableStateFlow<Note?>(null)
    val currentNote: StateFlow<Note?> = _currentNote.asStateFlow()

    // All notes (for list screen)
    val allNotes: Flow<List<Note>> = repository.allNotes

    // Last deleted note ID (for undo snackbar)
    private val _lastDeletedNote = MutableStateFlow<Note?>(null)
    val lastDeletedNote: StateFlow<Note?> = _lastDeletedNote.asStateFlow()

    // Alarm permission status
    private val _hasAlarmPermission = MutableStateFlow(true)
    val hasAlarmPermission: StateFlow<Boolean> = _hasAlarmPermission.asStateFlow()
    // Encryption status
    private val _isEncrypted = MutableStateFlow(false)
    val isEncrypted: StateFlow<Boolean> = _isEncrypted.asStateFlow()

    // Notification privacy status
    val areNotificationsPublic: Flow<Boolean> = notificationSettings.areNotificationsPublic

    init {
        // Check permission on init
        _hasAlarmPermission.value = reminderManager.hasAlarmPermission()
        // Observe encryption status
        viewModelScope.launch {
            databaseEncryptionManager.isEncrypted.collect { encrypted ->
                _isEncrypted.value = encrypted
            }
        }
    }

    /** Create a new note with optional reminder. */
    fun createNote(title: String = "", content: String = "") {
        val note =
            Note(
                id = UUID.randomUUID().toString(),
                title = title,
                content = content,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
            )
        _currentNote.value = note
    }

    /** Load a note by ID for editing. */
    fun loadNote(noteId: String) {
        viewModelScope.launch { _currentNote.value = repository.getNoteById(noteId) }
    }

    /**
     * Save note with auto-save debounce. Schedules reminder if needed. Returns true if reminder was
     * scheduled successfully (or not needed).
     */
    fun saveNote(
        title: String,
        content: String,
        reminderTime: Long? = null,
        reminderRecurrenceInterval: Int? = 1,
        reminderRecurrenceUnit: String? = "day",
    ): Boolean {
        var saved = true
        viewModelScope.launch {
            val current = _currentNote.value
            val note =
                current?.copy(
                    title = title,
                    content = content,
                    reminderTime = reminderTime,
                    reminderRecurrenceInterval = reminderRecurrenceInterval,
                    reminderRecurrenceUnit = reminderRecurrenceUnit,
                    updatedAt = System.currentTimeMillis(),
                    position =
                        current?.position?.takeIf { it > 0 }
                            ?: (repository.getMaxPosition()?.plus(1) ?: 1),
                ) ?: return@launch

            repository.insertNote(note)

            // Update reminders: cancel old if exists, schedule new if present
            val scheduled = reminderManager.updateReminders(current, note)
            if (!scheduled) {
                _hasAlarmPermission.value = false
            }
        }
        return saved
    }

    /** Delete a note and create backup for undo. Returns true if deletion was successful. */
    suspend fun deleteNote(noteId: String): Boolean {
        return try {
            val note = _currentNote.value ?: return false
            reminderManager.cancelReminderIfExists(note)
            repository.deleteNote(note)
            // Set last deleted for undo snackbar
            _lastDeletedNote.value = note
            _currentNote.value = null
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete note: $noteId", e)
            false
        }
    }

    /** Undo the last deletion (restore from backup). */
    fun undoDelete() {
        val note = _lastDeletedNote.value ?: return
        viewModelScope.launch {
            try {
                repository.insertNote(note)
                _lastDeletedNote.value = null
            } catch (e: Exception) {
                // Undo is best-effort but we should still log failures
                Log.w(TAG, "Failed to undo delete for note: ${note.id}", e)
            }
        }
    }

    /** Clear the deleted note backup (called after snackbar timeout). */
    fun clearDeleteBackup() {
        _lastDeletedNote.value = null
    }

    /** Check alarm permission status. */
    fun checkAlarmPermission() {
        _hasAlarmPermission.value = reminderManager.hasAlarmPermission()
        // Observe encryption status
        viewModelScope.launch {
            databaseEncryptionManager.isEncrypted.collect { encrypted ->
                _isEncrypted.value = encrypted
            }
        }
    }

    /** Search notes by query. */
    fun searchNotes(query: String): Flow<List<Note>> {
        return repository.searchNotes("%$query%")
    }

    /** Import notes from Keep export. Returns count of notes processed. */
    fun importNotes(notes: List<Note>): Int {
        var processed = 0
        notes.forEach { note ->
            viewModelScope.launch {
                val existing = repository.getNoteById(note.id)
                if (existing != null) {
                    if (note.updatedAt > existing.updatedAt) {
                        // Incoming note is newer - update it
                        reminderManager.cancelReminderIfExists(existing)
                        val noteToUpdate = note.copy(position = existing.position)
                        repository.updateNote(noteToUpdate)
                        reminderManager.scheduleReminderIfNeeded(note)
                    }
                    // else: existing note is newer or same time - skip
                } else {
                    // New note - insert it
                    repository.insertNote(note)
                    reminderManager.scheduleReminderIfNeeded(note)
                }
            }
            processed++
        }
        return processed
    }

    /**
     * Backup notes to a local file.
     *
     * @param uri Destination file URI
     */
    suspend fun backupToLocalFile(uri: Uri): Result<String> {
        return try {
            val notes = repository.getAllNotesIncludingArchived()
            backupManager.backupToFile(notes, uri)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Restore notes from a local backup file.
     *
     * @param uri Source backup file URI
     */
    suspend fun restoreFromLocalFile(uri: Uri): Result<RestoreResult> {
        return try {
            val result = backupManager.restoreFromFile(uri)
            if (result.isSuccess) {
                val notes = result.getOrThrow()
                var inserted = 0
                var updated = 0
                var skipped = 0

                notes.forEach { backupNote ->
                    val existing = repository.getNoteById(backupNote.id)
                    when {
                        existing == null -> {
                            repository.insertNote(backupNote)
                            inserted++
                            reminderManager.scheduleReminderIfNeeded(backupNote)
                        }
                        backupNote.updatedAt > existing.updatedAt -> {
                            reminderManager.cancelReminderIfExists(existing)
                            repository.updateNote(backupNote)
                            updated++
                            reminderManager.scheduleReminderIfNeeded(backupNote)
                        }
                        else -> {
                            skipped++
                        }
                    }
                }

                Result.success(RestoreResult(notes, inserted, updated, skipped))
            } else {
                Result.failure(result.exceptionOrNull() ?: IOException("Restore failed"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    data class RestoreResult(
        val notes: List<Note>,
        val inserted: Int,
        val updated: Int,
        val skipped: Int,
    )

    fun reorderNotes(orderedNotes: List<Note>) {
        viewModelScope.launch {
            val updatedNotes = orderedNotes.mapIndexed { index, note ->
                note.copy(position = orderedNotes.size - index)
            }
            repository.updateNotes(updatedNotes)
        }
    }

    init {
        viewModelScope.launch {
            val all = repository.allNotes.first()
            if (all.isNotEmpty() && all.all { it.position == 0 }) {
                val sorted = all.sortedByDescending { it.updatedAt }
                val withPositions = sorted.mapIndexed { index, note ->
                    note.copy(position = sorted.size - index)
                }
                repository.updateNotes(withPositions)
            }
        }
    }

    /**
     * Toggles encryption state. Enables if currently disabled, disables if enabled. This operation
     * may take some time and will update the database instance.
     */
    suspend fun toggleEncryption() {
        if (_isEncrypted.value) {
            databaseEncryptionManager.disableEncryption().getOrThrow()
        } else {
            databaseEncryptionManager.enableEncryption().getOrThrow()
        }
    }

    /** Sets notification privacy level. */
    fun setNotificationsPublic(isPublic: Boolean) {
        viewModelScope.launch { notificationSettings.setNotificationsPublic(isPublic) }
    }
}
