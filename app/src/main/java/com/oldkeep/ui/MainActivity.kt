package com.oldkeep.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.oldkeep.data.NoteImportParser
import com.oldkeep.ui.screens.NoteEditorScreen
import com.oldkeep.ui.screens.NoteListScreen
import com.oldkeep.ui.screens.NoteUiModel
import com.oldkeep.ui.theme.OldKeepTheme
import com.oldkeep.ui.viewmodel.NoteViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    enum class Screen {
        LIST,
        EDIT
    }

    private var currentScreen: Screen = Screen.LIST
    private var currentNoteId: String? = null

    // Search state
    private var isSearching: Boolean = false
    private var searchQuery: String = ""

    // Import launcher
    private lateinit var importLauncher: ActivityResultLauncher<Intent>
    private var pendingViewModel: NoteViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // File picker launcher for import
        importLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data?.data?.let { uri ->
                    // Import will be handled when ViewModel is available
                    pendingViewModel?.let { vm ->
                        performImport(uri, vm)
                    }
                }
            }
        }

        setContent {
            val viewModel: NoteViewModel = hiltViewModel()
            pendingViewModel = viewModel

            OldKeepTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when (currentScreen) {
                        Screen.LIST -> {
                            val notesState = viewModel.allNotes.collectAsStateWithLifecycle(initialValue = emptyList())
                            val allNotes = notesState.value

                            // Filter notes based on search query
                            val filteredNotes = if (searchQuery.isEmpty()) {
                                allNotes
                            } else {
                                val lowerQuery = searchQuery.lowercase()
                                allNotes.filter { note ->
                                    note.title.lowercase().contains(lowerQuery) ||
                                    note.content.lowercase().contains(lowerQuery)
                                }
                            }

                            NoteListScreen(
                                notes = filteredNotes.map { note ->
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
                                isSearching = isSearching,
                                searchQuery = searchQuery,
                                searchResultCount = if (isSearching) filteredNotes.size else null,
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
                                onSearchToggle = {
                                    isSearching = !isSearching
                                    if (!isSearching) {
                                        searchQuery = ""
                                    }
                                },
                                onSearchQueryChange = { query ->
                                    searchQuery = query
                                },
                                onImportNotes = {
                                    openFilePicker()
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

    private fun openFilePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/html", "text/plain"))
        }
        importLauncher.launch(intent)
    }

    private fun performImport(uri: Uri, viewModel: NoteViewModel) {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                contentResolver.openInputStream(uri)?.use { inputStream ->
                    val parser = NoteImportParser()
                    val notes = parser.parse(inputStream)

                    if (notes.isEmpty()) {
                        Toast.makeText(
                            this@MainActivity,
                            "No valid notes found in import",
                            Toast.LENGTH_LONG
                        ).show()
                        return@launch
                    }

                    // Import each note
                    val imported = viewModel.importNotes(notes)

                    Toast.makeText(
                        this@MainActivity,
                        "Imported $imported note${if (imported > 1) "s" else ""}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    "Import failed: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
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
