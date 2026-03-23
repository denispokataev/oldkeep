package com.oldkeep.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.oldkeep.data.Note
import com.oldkeep.data.NoteRepository
import com.oldkeep.services.ReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val reminderScheduler: ReminderScheduler
) : AndroidViewModel(application) {

    // Current note being edited
    private val _currentNote = MutableStateFlow<Note?>(null)
    val currentNote: StateFlow<Note?> = _currentNote.asStateFlow()

    // Sync status
    private val _syncStatus = MutableStateFlow("")
    val syncStatus: StateFlow<String> = _syncStatus.asStateFlow()

    // All notes (for list screen)
    val allNotes: Flow<List<Note>> = repository.allNotes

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
     */
    fun saveNote(
        title: String,
        content: String,
        reminderTime: Long? = null,
        reminderRecurring: String? = null
    ) {
        viewModelScope.launch {
            val current = _currentNote.value
            val note = current?.copy(
                title = title,
                content = content,
                reminderTime = reminderTime,
                reminderRecurring = reminderRecurring,
                updatedAt = System.currentTimeMillis()
            ) ?: return@launch

            repository.insertNote(note)
            _syncStatus.value = "Saved ${java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))}"

            // Schedule reminder if needed
            if (reminderTime != null) {
                reminderScheduler.schedule(note.id, reminderTime)
            }
        }
    }

    /**
     * Delete a note.
     */
    fun deleteNote(noteId: String) {
        viewModelScope.launch {
            val note = _currentNote.value ?: return@launch
            reminderScheduler.cancel(noteId)
            repository.deleteNote(note)
            _currentNote.value = null
        }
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
}
