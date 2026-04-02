package dev.catone.old_keep.ui.screens

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.catone.old_keep.data.Note
import dev.catone.old_keep.utils.TimestampFormatter
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyGridState

private const val TAG = "NoteListScreen"

private val PaddingSmall = 4.dp
private val PaddingMedium = 8.dp
private val PaddingLarge = 16.dp
private val PaddingXLarge = 24.dp
private val PaddingXXLarge = 32.dp

/** UI model for displaying note data in the list. */
data class NoteUiModel(
    val id: String,
    val title: String,
    val content: String,
    val hasReminder: Boolean,
    val formattedReminderTime: String,
    val reminderRecurrenceInterval: Int? = null,
    val reminderRecurrenceUnit: String? = null,
)

/** State holder for NoteListScreen to manage mutable state. */
private class NoteListScreenState(
    initialNotes: List<Note>,
    private val onNotesReordered: (List<Note>) -> Unit,
) {
    val notesState = mutableStateListOf<Note>().apply { addAll(initialNotes) }
    var showEncryptionDialog by mutableStateOf(false)
    var isEncrypting by mutableStateOf(false)
    var showImportDialog by mutableStateOf(false)

    fun updateNotes(notes: List<Note>) {
        notesState.clear()
        notesState.addAll(notes)
    }

    fun onNoteReordered(from: Int, to: Int) {
        val item = notesState.removeAt(from)
        notesState.add(to, item)
        onNotesReordered(notesState.toList())
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    isSearching: Boolean,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) {
        if (isSearching) {
            focusRequester.requestFocus()
        }
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Search notes...") },
        modifier = modifier.fillMaxWidth().padding(PaddingLarge).focusRequester(focusRequester),
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
            }
        },
        singleLine = true,
    )
}

@Composable
private fun EncryptionDialogs(
    showDialog: Boolean,
    isEncrypted: Boolean,
    isEncrypting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (showDialog) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(if (isEncrypted) "Decrypt notes?" else "Encrypt notes?") },
            text = {
                if (isEncrypted) {
                    Text(
                        "Decrypting will remove encryption and notes will be stored unencrypted on this device."
                    )
                } else {
                    Text(
                        "Encrypted notes will not be backed up to cloud and will not be restored on new device."
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismiss()
                        onConfirm()
                    }
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
    }

    if (isEncrypting) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = false),
        ) {
            Box(
                modifier =
                    Modifier.size(100.dp)
                        .background(
                            MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(PaddingLarge))
                    Text(
                        text = if (isEncrypted) "Encrypting..." else "Decrypting...",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportConfirmationDialog(
    showDialog: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (showDialog) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Import from Google Keep") },
            text = {
                Text(
                    "Please select a zip archive generated by Google Takeout with at least Keep and Tasks data"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDismiss()
                        onConfirm()
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
    }
}

@Composable
private fun NotesGrid(
    notes: List<Note>,
    isSearching: Boolean,
    onNoteClick: (String) -> Unit,
    lazyGridState: LazyGridState,
    reorderableState: ReorderableLazyGridState,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 200.dp),
        state = lazyGridState,
        contentPadding = PaddingValues(PaddingMedium),
        modifier = modifier,
    ) {
        items(notes, key = { it.id }) { note ->
            val noteUiModel =
                NoteUiModel(
                    id = note.id,
                    title = note.title,
                    content = note.content,
                    hasReminder = note.reminderTime != null,
                    formattedReminderTime =
                        note.reminderTime?.let { TimestampFormatter.format(it) } ?: "",
                    reminderRecurrenceInterval = note.reminderRecurrenceInterval,
                    reminderRecurrenceUnit = note.reminderRecurrenceUnit,
                )
            ReorderableItem(state = reorderableState, key = note.id) {
                val interactionSource = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PaddingSmall),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    NoteCard(
                        note = noteUiModel,
                        onClick = { onNoteClick(note.id) },
                        modifier =
                            if (isSearching) Modifier.weight(1f)
                            else
                                Modifier.weight(1f)
                                    .longPressDraggableHandle(
                                        onDragStarted = {},
                                        onDragStopped = {},
                                    )
                                    .clearAndSetSemantics {},
                        interactionSource = interactionSource,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListScreen(
    notes: List<Note>,
    isSearching: Boolean = false,
    searchQuery: String = "",
    searchResultCount: Int? = null,
    onSearchQueryChange: (String) -> Unit = {},
    onSearchToggle: () -> Unit = {},
    onNoteClick: (String) -> Unit = {},
    onAddNote: () -> Unit = {},
    onImportNotes: () -> Unit = {},
    onNotesReordered: (List<Note>) -> Unit = {},
    lastDeletedNote: NoteUiModel? = null,
    onUndoDelete: () -> Unit = {},
    onClearDeleteBackup: () -> Unit = {},
    onBackupToLocalFile: () -> Unit = {},
    onRestoreFromLocalFile: () -> Unit = {},
    isEncrypted: Boolean = false,
    onToggleEncryption: suspend () -> Unit = {},
    areNotificationsPublic: Boolean = false,
    onNotificationPrivacyChange: (Boolean) -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // State holder
    val state = remember(/* no key */ ) { NoteListScreenState(notes, onNotesReordered) }
    LaunchedEffect(notes) { state.updateNotes(notes) }

    val lazyGridState = rememberLazyGridState()
    val reorderableState =
        rememberReorderableLazyGridState(lazyGridState) { from, to ->
            state.onNoteReordered(from.index, to.index)
        }

    LaunchedEffect(lastDeletedNote) {
        lastDeletedNote?.let { _ ->
            val result =
                snackbarHostState.showSnackbar(
                    message = "Note deleted",
                    actionLabel = "Undo",
                    withDismissAction = true,
                    duration = SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) {
                onUndoDelete()
            }
            onClearDeleteBackup()
        }
    }

    ModalNavigationDrawer(
        drawerContent = {
            ModalDrawerSheet {
                DrawerContent(
                    onImportFromKeep = { state.showImportDialog = true },
                    onBackupToLocalFile = {
                        onBackupToLocalFile()
                        scope.launch { drawerState.close() }
                    },
                    onRestoreFromLocalFile = {
                        onRestoreFromLocalFile()
                        scope.launch { drawerState.close() }
                    },
                    isEncrypted = isEncrypted,
                    onToggleEncryption = { state.showEncryptionDialog = true },
                    areNotificationsPublic = areNotificationsPublic,
                    onNotificationPrivacyChange = { isPublic ->
                        onNotificationPrivacyChange(isPublic)
                        scope.launch { drawerState.close() }
                    },
                )
            }
        },
        drawerState = drawerState,
        content = {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Old Keep") },
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "Open menu")
                            }
                        },
                        actions = {
                            IconButton(onClick = onSearchToggle) {
                                Icon(Icons.Default.Search, contentDescription = "Search")
                            }
                        },
                    )
                },
                floatingActionButton = {
                    FloatingActionButton(onClick = onAddNote) {
                        Icon(Icons.Default.Add, contentDescription = "Add note")
                    }
                },
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { padding ->
                Column(modifier = Modifier.padding(padding)) {
                    if (isSearching) {
                        SearchBar(
                            query = searchQuery,
                            onQueryChange = onSearchQueryChange,
                            isSearching = isSearching,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    val isEmptySearch = isSearching && searchQuery.isNotEmpty() && notes.isEmpty()
                    val isEmptyNotes = notes.isEmpty()

                    if (isEmptySearch) {
                        EmptySearchState(searchQuery, onClearSearch = onSearchQueryChange)
                    } else if (isEmptyNotes) {
                        EmptyState(onAddNote)
                    } else {
                        NotesGrid(
                            notes = state.notesState,
                            isSearching = isSearching,
                            onNoteClick = onNoteClick,
                            lazyGridState = lazyGridState,
                            reorderableState = reorderableState,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (isSearching && searchResultCount != null) {
                        Text(
                            text = "Found $searchResultCount note(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier =
                                Modifier.padding(horizontal = PaddingLarge, vertical = PaddingSmall),
                        )
                    }
                }
            }
        },
    )

    // Encryption handling
    val onEncryptionConfirm: () -> Unit = {
        scope.launch {
            state.isEncrypting = true
            try {
                onToggleEncryption()
                snackbarHostState.showSnackbar(
                    message =
                        "Encryption ${if (isEncrypted) "removed" else "enabled"} successfully. Please restart the app for changes to take effect."
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to toggle encryption", e)
                snackbarHostState.showSnackbar("Failed: ${e.message ?: "Unknown error"}")
            } finally {
                state.isEncrypting = false
            }
        }
    }

    EncryptionDialogs(
        showDialog = state.showEncryptionDialog,
        isEncrypted = isEncrypted,
        isEncrypting = state.isEncrypting,
        onDismiss = { state.showEncryptionDialog = false },
        onConfirm = onEncryptionConfirm,
    )

    ImportConfirmationDialog(
        showDialog = state.showImportDialog,
        onDismiss = { state.showImportDialog = false },
        onConfirm = {
            state.showImportDialog = false
            onImportNotes()
            scope.launch { drawerState.close() }
        },
    )
}

@Composable
private fun DrawerContent(
    onImportFromKeep: () -> Unit,
    onBackupToLocalFile: () -> Unit,
    onRestoreFromLocalFile: () -> Unit,
    isEncrypted: Boolean,
    onToggleEncryption: () -> Unit,
    areNotificationsPublic: Boolean,
    onNotificationPrivacyChange: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.padding(PaddingLarge)) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(vertical = PaddingLarge),
        )

        NavigationDrawerItem(
            label = { Text("Backup") },
            icon = { Icon(Icons.Filled.Upload, contentDescription = "Backup") },
            selected = false,
            onClick = onBackupToLocalFile,
        )

        NavigationDrawerItem(
            label = { Text("Restore") },
            icon = { Icon(Icons.Filled.Download, contentDescription = "Restore") },
            selected = false,
            onClick = onRestoreFromLocalFile,
        )

        NavigationDrawerItem(
            label = { Text("Import from Google Keep") },
            icon = { Icon(Icons.Default.Refresh, contentDescription = null) },
            selected = false,
            onClick = onImportFromKeep,
        )

        NavigationDrawerItem(
            label = {
                Text(if (isEncrypted) "Decrypt notes on device" else "Encrypt notes on device")
            },
            icon = {
                if (isEncrypted) {
                    Icon(Icons.Filled.LockOpen, contentDescription = "Decrypt")
                } else {
                    Icon(Icons.Filled.Lock, contentDescription = "Encrypt")
                }
            },
            selected = false,
            onClick = onToggleEncryption,
        )

        NavigationDrawerItem(
            label = {
                Text(
                    if (areNotificationsPublic) "Make notifications private"
                    else "Make notifications public"
                )
            },
            icon = {
                if (areNotificationsPublic) {
                    Icon(Icons.Filled.Visibility, contentDescription = "Public notifications")
                } else {
                    Icon(Icons.Filled.VisibilityOff, contentDescription = "Private notifications")
                }
            },
            selected = false,
            onClick = { onNotificationPrivacyChange(!areNotificationsPublic) },
        )
    }
}

@Composable
private fun EmptySearchState(searchQuery: String, onClearSearch: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(PaddingXXLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "🔍",
            style = MaterialTheme.typography.displayLarge,
            modifier = Modifier.padding(bottom = PaddingLarge),
        )
        Text(
            text = "No notes matching \"$searchQuery\"",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Try a different search term",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = PaddingXLarge),
        )
        OutlinedButton(onClick = { onClearSearch("") }) { Text("Clear search") }
    }
}

@Composable
private fun EmptyState(onAddNote: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(PaddingXXLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "📝",
            style = MaterialTheme.typography.displayLarge,
            modifier = Modifier.padding(bottom = PaddingLarge),
        )
        Text(
            text = "No notes yet",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Tap + to create your first note",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = PaddingXLarge),
        )
        Button(onClick = onAddNote) { Text("Create note") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteCard(
    note: NoteUiModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null,
) {
    Card(
        modifier = modifier.fillMaxWidth().padding(PaddingMedium),
        onClick = onClick,
        interactionSource = interactionSource,
    ) {
        Column(modifier = Modifier.padding(PaddingLarge)) {
            if (note.title.isNotEmpty()) {
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(PaddingMedium))
            }
            Text(
                text = note.content.take(100),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
            if (note.hasReminder) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = PaddingMedium),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!note.formattedReminderTime.isNullOrEmpty()) {
                        Text(
                            text = "⏰ ${note.formattedReminderTime}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (
                        note.reminderRecurrenceUnit != null &&
                            note.reminderRecurrenceInterval != null
                    ) {
                        Spacer(modifier = Modifier.width(PaddingMedium))
                        val unitText =
                            when (note.reminderRecurrenceUnit) {
                                "day" ->
                                    if (note.reminderRecurrenceInterval == 1) "daily"
                                    else "every ${note.reminderRecurrenceInterval} days"
                                "week" ->
                                    if (note.reminderRecurrenceInterval == 1) "weekly"
                                    else "every ${note.reminderRecurrenceInterval} weeks"
                                "month" ->
                                    if (note.reminderRecurrenceInterval == 1) "monthly"
                                    else "every ${note.reminderRecurrenceInterval} months"
                                else -> "recurring"
                            }
                        Text(
                            text = "($unitText)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        }
    }
}
