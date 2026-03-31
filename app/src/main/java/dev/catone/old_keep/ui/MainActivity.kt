package dev.catone.old_keep.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dev.catone.old_keep.data.NoteImportParser
import dev.catone.old_keep.data.NotificationSettings
import dev.catone.old_keep.receivers.ReminderReceiver
import dev.catone.old_keep.ui.screens.NoteEditorScreen
import dev.catone.old_keep.ui.screens.NoteListScreen
import dev.catone.old_keep.ui.screens.NoteUiModel
import dev.catone.old_keep.ui.theme.OldKeepTheme
import dev.catone.old_keep.ui.viewmodel.NoteViewModel
import dev.catone.old_keep.utils.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    companion object {
        private const val TAG = "MainActivity"
    }

    enum class Screen {
        LIST,
        EDIT,
    }

    private var currentScreen: Screen by mutableStateOf(Screen.LIST)
    private var currentNoteId: String? by mutableStateOf(null)

    // Search state
    private var isSearching: Boolean by mutableStateOf(false)
    private var searchQuery: String by mutableStateOf("")

    // Import launcher
    private lateinit var importLauncher: ActivityResultLauncher<Intent>
    private var pendingViewModel: NoteViewModel? = null

    // Permission request launcher
    private lateinit var permissionLauncher: ActivityResultLauncher<Array<String>>

    // Local backup/restore launchers
    private lateinit var backupLauncher: ActivityResultLauncher<Intent>
    private lateinit var restoreLauncher: ActivityResultLauncher<Intent>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Permission request launcher
        permissionLauncher =
            registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
                pendingViewModel?.checkAlarmPermission()
            }

        // Backup launcher (create file)
        backupLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    result.data?.data?.let { uri ->
                        lifecycleScope.launch {
                            pendingViewModel
                                ?.backupToLocalFile(uri)
                                ?.fold(
                                    onSuccess = { message ->
                                        Toast.makeText(
                                                this@MainActivity,
                                                message,
                                                Toast.LENGTH_LONG,
                                            )
                                            .show()
                                    },
                                    onFailure = { error ->
                                        Log.e(TAG, "Backup failed", error)
                                        Toast.makeText(
                                                this@MainActivity,
                                                "Backup failed. Please try again.",
                                                Toast.LENGTH_LONG,
                                            )
                                            .show()
                                    },
                                )
                        }
                    }
                }
            }

        // Restore launcher (open file)
        restoreLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    result.data?.data?.let { uri ->
                        lifecycleScope.launch {
                            pendingViewModel
                                ?.restoreFromLocalFile(uri)
                                ?.fold(
                                    onSuccess = { result ->
                                        val message =
                                            "Restored ${result.notes.size} notes: ${result.inserted} inserted, ${result.updated} updated, ${result.skipped} skipped"
                                        Toast.makeText(
                                                this@MainActivity,
                                                message,
                                                Toast.LENGTH_LONG,
                                            )
                                            .show()
                                    },
                                    onFailure = { error ->
                                        Log.e(TAG, "Restore failed", error)
                                        Toast.makeText(
                                                this@MainActivity,
                                                "Restore failed. Please try again.",
                                                Toast.LENGTH_LONG,
                                            )
                                            .show()
                                    },
                                )
                        }
                    }
                }
            }

        // Request permissions on first launch
        requestPermissionsIfNeeded()

        // File picker launcher for import
        importLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == Activity.RESULT_OK) {
                    result.data?.data?.let { uri ->
                        pendingViewModel?.let { vm -> performImport(uri, vm) }
                    }
                }
            }

        // Check if launched from notification - if so, navigate to note edit
        intent.getStringExtra("note_id")?.let { noteId ->
            currentNoteId = noteId
            currentScreen = Screen.EDIT
        }

        setContent {
            val viewModel: NoteViewModel = hiltViewModel()
            pendingViewModel = viewModel

            // Initialize ReminderReceiver with notification settings
            ReminderReceiver.setNotificationSettings(NotificationSettings(application))

            val lastDeletedNote = viewModel.lastDeletedNote.collectAsStateWithLifecycle()
            val isEncrypted by
                viewModel.isEncrypted.collectAsStateWithLifecycle(initialValue = false)

            OldKeepTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    when (currentScreen) {
                        Screen.LIST -> {
                            val notesState =
                                viewModel.allNotes.collectAsStateWithLifecycle(
                                    initialValue = emptyList()
                                )
                            val allNotes = notesState.value

                            val filteredNotes =
                                if (searchQuery.isEmpty()) {
                                    allNotes
                                } else {
                                    val lowerQuery = searchQuery.lowercase()
                                    allNotes.filter { note ->
                                        note.title.lowercase().contains(lowerQuery) ||
                                            note.content.lowercase().contains(lowerQuery)
                                    }
                                }

                            NoteListScreen(
                                notes = filteredNotes,
                                isSearching = isSearching,
                                searchQuery = searchQuery,
                                searchResultCount = if (isSearching) filteredNotes.size else null,
                                onAddNote = {
                                    viewModel.createNote()
                                    currentNoteId = null
                                    currentScreen = Screen.EDIT
                                },
                                onNoteClick = { noteId ->
                                    currentNoteId = noteId
                                    currentScreen = Screen.EDIT
                                    viewModel.loadNote(noteId)
                                },
                                onNotesReordered = { reorderedNotes ->
                                    viewModel.reorderNotes(reorderedNotes)
                                },
                                onSearchToggle = {
                                    isSearching = !isSearching
                                    if (!isSearching) {
                                        searchQuery = ""
                                    }
                                },
                                onSearchQueryChange = { query -> searchQuery = query },
                                onImportNotes = { openFilePicker() },
                                onBackupToLocalFile = { openBackupFilePicker() },
                                onRestoreFromLocalFile = { openRestoreFilePicker() },
                                lastDeletedNote =
                                    lastDeletedNote.value?.let { note ->
                                        NoteUiModel(
                                            id = note.id,
                                            title = note.title,
                                            content = note.content,
                                            hasReminder = note.reminderTime != null,
                                            formattedReminderTime =
                                                note.reminderTime?.let { ts -> formatTimestamp(ts) }
                                                    ?: "",
                                            reminderRecurrenceInterval =
                                                note.reminderRecurrenceInterval,
                                            reminderRecurrenceUnit = note.reminderRecurrenceUnit,
                                        )
                                    },
                                onUndoDelete = { viewModel.undoDelete() },
                                onClearDeleteBackup = { viewModel.clearDeleteBackup() },
                                isEncrypted = isEncrypted,
                                onToggleEncryption = suspend { viewModel.toggleEncryption() },
                                areNotificationsPublic =
                                    viewModel.areNotificationsPublic
                                        .collectAsStateWithLifecycle(initialValue = false)
                                        .value,
                                onNotificationPrivacyChange = { isPublic ->
                                    viewModel.setNotificationsPublic(isPublic)
                                },
                            )
                        }
                        Screen.EDIT -> {
                            val currentNoteState =
                                viewModel.currentNote.collectAsStateWithLifecycle()
                            val currentNote = currentNoteState.value
                            val hasAlarmPermissionState =
                                viewModel.hasAlarmPermission.collectAsStateWithLifecycle()

                            // Load note when currentNoteId is set (including from notification)
                            LaunchedEffect(currentNoteId) {
                                currentNoteId?.let { noteId -> viewModel.loadNote(noteId) }
                            }

                            NoteEditorScreen(
                                noteId = currentNoteId,
                                initialTitle = currentNote?.title ?: "",
                                initialContent = currentNote?.content ?: "",
                                initialReminderTime = currentNote?.reminderTime,
                                // initialReminderRecurring is deprecated, using recurrence fields
                                // instead
                                initialRecurrenceInterval = currentNote?.reminderRecurrenceInterval,
                                initialRecurrenceUnit = currentNote?.reminderRecurrenceUnit,
                                hasAlarmPermission = hasAlarmPermissionState.value,
                                onOpenPermissionSettings = {
                                    PermissionHelper.openAppSettings(this@MainActivity)
                                },
                                onPermissionRequested = { this.requestReminderPermissions() },
                                onSave = { title, content, reminderTime, interval, unit ->
                                    viewModel.saveNote(title, content, reminderTime, interval, unit)
                                },
                                onDelete = {
                                    CoroutineScope(Dispatchers.Main).launch {
                                        currentNoteId?.let { id -> viewModel.deleteNote(id) }
                                        currentScreen = Screen.LIST
                                    }
                                },
                                onBack = { currentScreen = Screen.LIST },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun openFilePicker() {
        val intent =
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
        importLauncher.launch(intent)
    }

    private fun openBackupFilePicker() {
        val timestamp =
            java.text
                .SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)
                .format(java.util.Date())
        val fileName = "oldkeep_backup_$timestamp.json"
        val intent =
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, fileName)
            }
        backupLauncher.launch(intent)
    }

    private fun openRestoreFilePicker() {
        val intent =
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
            }
        restoreLauncher.launch(intent)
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
                                Toast.LENGTH_LONG,
                            )
                            .show()
                        return@launch
                    }

                    val imported = viewModel.importNotes(notes)

                    Toast.makeText(
                            this@MainActivity,
                            "Imported $imported note${if (imported > 1) "s" else ""}",
                            Toast.LENGTH_LONG,
                        )
                        .show()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Import failed", e)
                Toast.makeText(
                        this@MainActivity,
                        "Import failed. Please try again.",
                        Toast.LENGTH_LONG,
                    )
                    .show()
            }
        }
    }

    private fun formatTimestamp(timestamp: Long): String {
        val date = java.util.Date(timestamp)
        val format = java.text.SimpleDateFormat("MMM dd, HH:mm", java.util.Locale.getDefault())
        return format.format(date)
    }

    private fun getCurrentTime(): String {
        return java.text
            .SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date())
    }

    fun requestReminderPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.SCHEDULE_EXACT_ALARM,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }

    private fun requestPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.SCHEDULE_EXACT_ALARM,
                    Manifest.permission.POST_NOTIFICATIONS,
                )
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }
}
