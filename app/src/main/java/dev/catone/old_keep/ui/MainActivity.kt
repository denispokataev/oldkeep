package dev.catone.old_keep.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import dev.catone.old_keep.data.GoogleDriveAuth
import dev.catone.old_keep.data.NoteImportParser
import dev.catone.old_keep.utils.PermissionHelper
import dev.catone.old_keep.ui.screens.NoteEditorScreen
import dev.catone.old_keep.ui.screens.NoteListScreen
import dev.catone.old_keep.ui.screens.NoteUiModel
import dev.catone.old_keep.ui.theme.OldKeepTheme
import dev.catone.old_keep.ui.viewmodel.NoteViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.BufferedReader
import java.io.InputStreamReader

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    enum class Screen {
        LIST,
        EDIT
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

    // Google Sign-In launcher for Drive backup/restore
    private lateinit var googleSignInLauncher: ActivityResultLauncher<Intent>
    private var pendingCredential: GoogleAccountCredential? = null

    // Action to perform after sign-in (backup or restore)
    private var pendingAction: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Permission request launcher
        permissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { _ ->
            pendingViewModel?.checkAlarmPermission()
        }

        // Google Sign-In launcher
        googleSignInLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val account = GoogleSignIn.getLastSignedInAccount(this)
                account?.let {
                    val credential = GoogleDriveAuth.createCredential(this)
                    if (credential != null) {
                        pendingCredential = credential
                        when (pendingAction) {
                            "backup" -> {
                                pendingViewModel?.backupToDrive(credential)
                                Toast.makeText(this, "Backing up to Drive...", Toast.LENGTH_SHORT).show()
                            }
                            "restore" -> {
                                pendingViewModel?.restoreFromDrive(credential)
                                Toast.makeText(this, "Restoring from Drive...", Toast.LENGTH_SHORT).show()
                            }
                            "setup" -> {
                                Toast.makeText(this, "Google Drive connected", Toast.LENGTH_SHORT).show()
                            }
                        }
                        pendingAction = null
                    } else {
                        Toast.makeText(this, "Failed to get Drive credential", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                Toast.makeText(this, "Sign in cancelled", Toast.LENGTH_SHORT).show()
            }
        }

        // Request permissions on first launch
        requestPermissionsIfNeeded()

        // File picker launcher for import
        importLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data?.data?.let { uri ->
                    pendingViewModel?.let { vm ->
                        performImport(uri, vm)
                    }
                }
            }
        }

        setContent {
            val viewModel: NoteViewModel = hiltViewModel()
            pendingViewModel = viewModel

            val lastDeletedNote = viewModel.lastDeletedNote.collectAsStateWithLifecycle()

            OldKeepTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when (currentScreen) {
                        Screen.LIST -> {
                            val notesState = viewModel.allNotes.collectAsStateWithLifecycle(initialValue = emptyList())
                            val allNotes = notesState.value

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
                                        } ?: "",
                                        reminderRecurrenceInterval = note.reminderRecurrenceInterval,
reminderRecurrenceUnit = note.reminderRecurrenceUnit
                                    )
                                },
                                isSearching = isSearching,
                                searchQuery = searchQuery,
                                searchResultCount = if (isSearching) filteredNotes.size else null,
                                syncStatus = "Last synced: ${getCurrentTime()}",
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
                                },
                                onBackupToDrive = {
                                    startBackupFlow()
                                },
                                onRestoreFromDrive = {
                                    startRestoreFlow()
                                },
                                onGoogleDriveSetup = {
                                    onGoogleDriveSetup()
                                },
                                lastDeletedNote = lastDeletedNote.value?.let { note ->
                                    NoteUiModel(
                                        id = note.id,
                                        title = note.title,
                                        content = note.content,
                                        hasReminder = note.reminderTime != null,
                                        formattedReminderTime = note.reminderTime?.let { ts -> formatTimestamp(ts) } ?: "",
                                        reminderRecurrenceInterval = note.reminderRecurrenceInterval,
reminderRecurrenceUnit = note.reminderRecurrenceUnit,
                                    )
                                },
                                onUndoDelete = {
                                    viewModel.undoDelete()
                                },
                                onClearDeleteBackup = {
                                    viewModel.clearDeleteBackup()
                                }
                            )
                        }
                        Screen.EDIT -> {
                            val currentNoteState = viewModel.currentNote.collectAsStateWithLifecycle()
                            val currentNote = currentNoteState.value
                            val hasAlarmPermissionState = viewModel.hasAlarmPermission.collectAsStateWithLifecycle()

                            NoteEditorScreen(
                                noteId = currentNoteId,
                                initialTitle = currentNote?.title ?: "",
                                initialContent = currentNote?.content ?: "",
                                initialReminderTime = currentNote?.reminderTime,
                                // initialReminderRecurring is deprecated, using recurrence fields instead
                                initialRecurrenceInterval = currentNote?.reminderRecurrenceInterval,
                                initialRecurrenceUnit = currentNote?.reminderRecurrenceUnit,
                                hasAlarmPermission = hasAlarmPermissionState.value,
                                onOpenPermissionSettings = {
                                    PermissionHelper.openAppSettings(this@MainActivity)
                                },
                                onPermissionRequested = {
                                    this.requestReminderPermissions()
                                },
                                onSave = { title, content, reminderTime, interval, unit ->
                                    viewModel.saveNote(title, content, reminderTime, interval, unit)
                                },
                                onDelete = {
                                    CoroutineScope(Dispatchers.Main).launch {
                                        currentNoteId?.let { id ->
                                            viewModel.deleteNote(id)
                                        }
                                        currentScreen = Screen.LIST
                                    }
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

    private fun startBackupFlow() {
        if (GoogleDriveAuth.isSignedIn(this)) {
            val credential = GoogleDriveAuth.createCredential(this)
            if (credential != null) {
                pendingViewModel?.backupToDrive(credential)
            }
        } else {
            pendingAction = "backup"
            val signInIntent = GoogleDriveAuth.getSignInIntent(this)
            googleSignInLauncher.launch(signInIntent)
        }
    }

    private fun startRestoreFlow() {
        if (GoogleDriveAuth.isSignedIn(this)) {
            val credential = GoogleDriveAuth.createCredential(this)
            if (credential != null) {
                pendingViewModel?.restoreFromDrive(credential)
            }
        } else {
            pendingAction = "restore"
            val signInIntent = GoogleDriveAuth.getSignInIntent(this)
            googleSignInLauncher.launch(signInIntent)
        }
    }

    fun onGoogleDriveSetup() {
        if (GoogleDriveAuth.isSignedIn(this)) {
            Toast.makeText(this, "Already connected to Google Drive", Toast.LENGTH_SHORT).show()
        } else {
            pendingAction = "setup"
            val signInIntent = GoogleDriveAuth.getSignInIntent(this)
            googleSignInLauncher.launch(signInIntent)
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

    fun requestReminderPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.SCHEDULE_EXACT_ALARM,
                    Manifest.permission.POST_NOTIFICATIONS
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
                    Manifest.permission.POST_NOTIFICATIONS
                )
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
    }
}
