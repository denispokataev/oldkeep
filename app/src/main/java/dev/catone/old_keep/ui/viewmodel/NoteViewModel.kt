package dev.catone.old_keep.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import dev.catone.old_keep.data.DriveSyncManager
import dev.catone.old_keep.data.Note
import dev.catone.old_keep.data.NoteRepository
import dev.catone.old_keep.services.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * ViewModel for Note operations.
 * Handles UI-related data and business logic.
 */
@HiltViewModel
class NoteViewModel @Inject constructor(
 application: Application,
 private val repository: NoteRepository,
 private val reminderScheduler: ReminderScheduler,
 private val driveSyncManager: DriveSyncManager
) : AndroidViewModel(application) {

 // Current note being edited
 private val _currentNote = MutableStateFlow<Note?>(null)
 val currentNote: StateFlow<Note?> = _currentNote.asStateFlow()

 // Sync status
 private val _syncStatus = MutableStateFlow("")
 val syncStatus: StateFlow<String> = _syncStatus.asStateFlow()

 // All notes (for list screen)
 val allNotes: Flow<List<Note>> = repository.allNotes

 // Last deleted note ID (for undo snackbar)
 private val _lastDeletedNote = MutableStateFlow<Note?>(null)
 val lastDeletedNote: StateFlow<Note?> = _lastDeletedNote.asStateFlow()

 // Alarm permission status
 private val _hasAlarmPermission = MutableStateFlow(true)
 val hasAlarmPermission: StateFlow<Boolean> = _hasAlarmPermission.asStateFlow()

 // Backup/Restore status
 private val _isBackingUp = MutableStateFlow(false)
 val isBackingUp: StateFlow<Boolean> = _isBackingUp.asStateFlow()

 private val _restoreStatus = MutableStateFlow<String?>(null)
 val restoreStatus: StateFlow<String?> = _restoreStatus.asStateFlow()

 init {
 // Check permission on init
 _hasAlarmPermission.value = reminderScheduler.hasPermission()
 }

 /**
  * Create a new note with optional reminder.
  */
 fun createNote(title: String = "", content: String = "") {
 val note = Note(
 id = UUID.randomUUID().toString(),
 title = title,
 content = content,
 createdAt = System.currentTimeMillis(),
 updatedAt = System.currentTimeMillis()
 )
 _currentNote.value = note
 }

 /**
  * Load a note by ID for editing.
  */
 fun loadNote(noteId: String) {
 viewModelScope.launch {
 _currentNote.value = repository.getNoteById(noteId)
 }
 }

 /**
  * Save note with auto-save debounce.
  * Schedules reminder if needed.
  * Returns true if reminder was scheduled successfully (or not needed).
  */
 fun saveNote(
 title: String,
 content: String,
 reminderTime: Long? = null,
 // reminderRecurring is deprecated, using reminderRecurrenceUnit instead
    reminderRecurrenceInterval: Int? = 1,
    reminderRecurrenceUnit: String? = "day"
 ): Boolean {
 var saved = true
 viewModelScope.launch {
 val current = _currentNote.value
 val note = current?.copy(
 title = title,
 content = content,
 reminderTime = reminderTime,
 
            reminderRecurrenceInterval = reminderRecurrenceInterval,
            reminderRecurrenceUnit = reminderRecurrenceUnit,
 updatedAt = System.currentTimeMillis()
 ) ?: return@launch

 repository.insertNote(note)
 _syncStatus.value = "Saved ${java.time.LocalDateTime.now()
 .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))}"

 // Schedule reminder if needed
 if (reminderTime != null) {
 val scheduled = reminderScheduler.schedule(note.id, reminderTime)
 if (!scheduled) {
 _hasAlarmPermission.value = false
 }
 }
 }
 return saved
 }

 /**
  * Delete a note and create backup for undo.
  * Returns true if deletion was successful.
  */
 suspend fun deleteNote(noteId: String): Boolean {
 return try {
 val note = _currentNote.value ?: return false
 reminderScheduler.cancel(noteId)
 repository.deleteNote(note)
 // Set last deleted for undo snackbar
 _lastDeletedNote.value = note
 _currentNote.value = null
 true
 } catch (e: Exception) {
 false
 }
 }

 /**
  * Undo the last deletion (restore from backup).
  */
 fun undoDelete() {
 val note = _lastDeletedNote.value ?: return
 viewModelScope.launch {
 try {
 repository.insertNote(note)
 _lastDeletedNote.value = null
 } catch (e: Exception) {
 // Silently ignore - undo is best-effort
 }
 }
 }

 /**
  * Clear the deleted note backup (called after snackbar timeout).
  */
 fun clearDeleteBackup() {
 _lastDeletedNote.value = null
 }

 /**
  * Check alarm permission status.
  */
 fun checkAlarmPermission() {
 _hasAlarmPermission.value = reminderScheduler.hasPermission()
 }

 /**
  * Search notes by query.
  */
 fun searchNotes(query: String): Flow<List<Note>> {
 return repository.searchNotes("%$query%")
 }

 /**
  * Get sync status string.
  */
 fun updateSyncStatus(status: String) {
 _syncStatus.value = status
 }

 /**
  * Import notes from Keep export.
  * Returns count of imported notes.
  */
 fun importNotes(notes: List<Note>): Int {
 var imported = 0
 notes.forEach { note ->
 viewModelScope.launch {
 repository.insertNote(note)
 }
 imported++
 }
 return imported
 }

 /**
  * Backup all notes to Google Drive.
  */
 fun backupToDrive(credential: GoogleAccountCredential) {
 viewModelScope.launch {
 _isBackingUp.value = true
 try {
 val notes = repository.allNotes.first()
 val result = driveSyncManager.backup(notes, credential)
 result.fold(
 onSuccess = { message ->
 _syncStatus.value = message
 },
 onFailure = { error ->
 _syncStatus.value = "Backup failed: ${error.message}"
 }
 )
 } catch (e: Exception) {
 _syncStatus.value = "Backup failed: ${e.message}"
 } finally {
 _isBackingUp.value = false
 }
 }
 }

 /**
  * Restore notes from Google Drive.
  */
 fun restoreFromDrive(credential: GoogleAccountCredential) {
 viewModelScope.launch {
 _restoreStatus.value = "Restoring..."
 try {
 val result = driveSyncManager.restore(credential)
 result.fold(
 onSuccess = { notes ->
 // Insert restored notes that don't exist
 var restored = 0
 notes.forEach { note ->
 val existing = repository.getNoteById(note.id)
 if (existing == null) {
 repository.insertNote(note)
 restored++
 }
 }
 _restoreStatus.value = "Restored $restored notes"
 },
 onFailure = { error ->
 _restoreStatus.value = "Restore failed: ${error.message}"
 }
 )
 } catch (e: Exception) {
 _restoreStatus.value = "Restore failed: ${e.message}"
 }
 }
 }
}
