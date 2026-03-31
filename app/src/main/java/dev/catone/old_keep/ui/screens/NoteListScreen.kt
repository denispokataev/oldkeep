package dev.catone.old_keep.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState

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

private fun formatTimestamp(timestamp: Long): String {
    val date = Date(timestamp)
    val format = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
    return format.format(date)
}

/** Note List Screen - Main screen showing all notes in a sticky grid. */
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
    onEncryptionActionRequest: () -> Unit = {},
    onToggleEncryption: suspend () -> Unit = {},
    areNotificationsPublic: Boolean = false,
    onNotificationPrivacyChange: (Boolean) -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    // Encryption UI state
    var showEncryptionDialog by remember { mutableStateOf(false) }
    var isEncrypting by remember { mutableStateOf(false) }

    // Reorderable state
    val notesState = remember { mutableStateListOf<Note>() }
    LaunchedEffect(notes) {
        notesState.clear()
        notesState.addAll(notes)
    }
    val lazyGridState = rememberLazyGridState()
    val reorderableState =
        rememberReorderableLazyGridState(lazyGridState) { from, to ->
            val item = notesState.removeAt(from.index)
            notesState.add(to.index, item)
            onNotesReordered(notesState.toList())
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
                    onImportFromKeep = {
                        onImportNotes()
                        scope.launch { drawerState.close() }
                    },
                    onBackupToLocalFile = {
                        onBackupToLocalFile()
                        scope.launch { drawerState.close() }
                    },
                    onRestoreFromLocalFile = {
                        onRestoreFromLocalFile()
                        scope.launch { drawerState.close() }
                    },
                    isEncrypted = isEncrypted,
                    onToggleEncryption = { showEncryptionDialog = true },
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
                        LaunchedEffect(isSearching) {
                            if (isSearching) {
                                focusRequester.requestFocus()
                            }
                        }
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search notes...") },
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(16.dp)
                                    .focusRequester(focusRequester),
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Clear search",
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                        )
                    }

                    val isEmptySearch = isSearching && searchQuery.isNotEmpty() && notes.isEmpty()
                    val isEmptyNotes = notes.isEmpty()

                    if (isEmptySearch) {
                        EmptySearchState(searchQuery, onClearSearch = onSearchQueryChange)
                    } else if (isEmptyNotes) {
                        EmptyState(onAddNote)
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 200.dp),
                            state = lazyGridState,
                            contentPadding = PaddingValues(8.dp),
                        ) {
                            items(notesState, key = { it.id }) { note ->
                                val noteUiModel =
                                    NoteUiModel(
                                        id = note.id,
                                        title = note.title,
                                        content = note.content,
                                        hasReminder = note.reminderTime != null,
                                        formattedReminderTime =
                                            note.reminderTime?.let { formatTimestamp(it) } ?: "",
                                        reminderRecurrenceInterval =
                                            note.reminderRecurrenceInterval,
                                        reminderRecurrenceUnit = note.reminderRecurrenceUnit,
                                    )
                                ReorderableItem(state = reorderableState, key = note.id) {
                                    val interactionSource = remember { MutableInteractionSource() }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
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

                    if (isSearching && searchResultCount != null) {
                        Text(
                            text = "Found $searchResultCount note(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        },
    )
    // Encryption confirmation dialog
    if (showEncryptionDialog) {
        AlertDialog(
            onDismissRequest = { showEncryptionDialog = false },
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
                        showEncryptionDialog = false
                        isEncrypting = true
                        scope.launch {
                            try {
                                onToggleEncryption()
                                snackbarHostState.showSnackbar(
                                    message =
                                        "Encryption ${if (isEncrypted) "removed" else "enabled"} successfully. Please restart the app for changes to take effect."
                                )
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar(
                                    "Failed: ${e.message ?: "Unknown error"}"
                                )
                            } finally {
                                isEncrypting = false
                            }
                        }
                    }
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEncryptionDialog = false }) { Text("Cancel") }
            },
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
                    Spacer(modifier = Modifier.height(16.dp))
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
private fun DrawerContent(
    onImportFromKeep: () -> Unit,
    onBackupToLocalFile: () -> Unit,
    onRestoreFromLocalFile: () -> Unit,
    isEncrypted: Boolean,
    onToggleEncryption: () -> Unit,
    areNotificationsPublic: Boolean,
    onNotificationPrivacyChange: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.padding(16.dp)) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(vertical = 16.dp),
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
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "🔍",
            style = MaterialTheme.typography.displayLarge,
            modifier = Modifier.padding(bottom = 16.dp),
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
            modifier = Modifier.padding(bottom = 24.dp),
        )
        OutlinedButton(onClick = { onClearSearch("") }) { Text("Clear search") }
    }
}

@Composable
private fun EmptyState(onAddNote: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "📝",
            style = MaterialTheme.typography.displayLarge,
            modifier = Modifier.padding(bottom = 16.dp),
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
            modifier = Modifier.padding(bottom = 24.dp),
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
        modifier = modifier.fillMaxWidth().padding(8.dp),
        onClick = onClick,
        interactionSource = interactionSource,
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (note.title.isNotEmpty()) {
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            Text(
                text = note.content.take(100),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
            if (note.hasReminder) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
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
                        Spacer(modifier = Modifier.width(8.dp))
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
