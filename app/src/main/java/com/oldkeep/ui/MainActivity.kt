package com.oldkeep.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.oldkeep.ui.screens.NoteEditorScreen
import com.oldkeep.ui.screens.NoteListScreen
import com.oldkeep.ui.screens.NoteUiModel
import com.oldkeep.ui.theme.OldKeepTheme
import com.oldkeep.ui.viewmodel.NoteViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    enum class Screen {
        LIST,
        EDIT
    }

    private var currentScreen: Screen = Screen.LIST
    private var currentNoteId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val viewModel: NoteViewModel = hiltViewModel()

            OldKeepTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when (currentScreen) {
                        Screen.LIST -> {
                            val notesState = viewModel.allNotes.collectAsStateWithLifecycle(initialValue = emptyList())
                            val notes = notesState.value
                            NoteListScreen(
                                notes = notes.map { note ->
                                    NoteUiModel(
                                        id = note.id,
                                        title = note.title,
                                        content = note.content,
                                        hasReminder = note.reminderTime != null,
                                        formattedReminderTime = note.reminderTime?.let { ts ->
                                            formatTimestamp(ts)
                                        } ?: ""
                                    )
                                },
                                syncStatus = "Last synced: ${getCurrentTime()}",
                                onAddNote = {
                                    currentNoteId = null
                                    currentScreen = Screen.EDIT
                                    viewModel.createNote()
                                },
                                onNoteClick = { noteId ->
                                    currentNoteId = noteId
                                    currentScreen = Screen.EDIT
                                    viewModel.loadNote(noteId)
                                },
                                onRefresh = {
                                    viewModel.updateSyncStatus("Refreshing...")
                                }
                            )
                        }
                        Screen.EDIT -> {
                            val currentNoteState = viewModel.currentNote.collectAsStateWithLifecycle()
                            val currentNote = currentNoteState.value
                            NoteEditorScreen(
                                noteId = currentNoteId,
                                initialTitle = currentNote?.title ?: "",
                                initialContent = currentNote?.content ?: "",
                                initialReminderTime = currentNote?.reminderTime,
                                initialReminderRecurring = currentNote?.reminderRecurring,
                                onSave = { title, content, reminderTime, recurring ->
                                    viewModel.saveNote(title, content, reminderTime, recurring)
                                },
                                onDelete = {
                                    currentNoteId?.let { id ->
                                        viewModel.deleteNote(id)
                                    }
                                    currentScreen = Screen.LIST
                                },
                                onBack = {
                                    currentScreen = Screen.LIST
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun formatTimestamp(timestamp: Long): String {
        val date = java.util.Date(timestamp)
        val format = java.text.SimpleDateFormat("MMM dd, HH:mm", java.util.Locale.getDefault())
        return format.format(date)
    }

    private fun getCurrentTime(): String {
        return java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date())
    }
}
