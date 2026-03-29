package dev.catone.old_keep.ui.screens

import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import dev.catone.old_keep.data.Note
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * UI model for displaying note data in the list.
 */
data class NoteUiModel(
    val id: String,
    val title: String,
    val content: String,
    val hasReminder: Boolean,
    val formattedReminderTime: String,
    val reminderRecurrenceInterval: Int? = null,
    val reminderRecurrenceUnit: String? = null
)

private fun formatTimestamp(timestamp: Long): String {
    val date = Date(timestamp)
    val format = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())
    return format.format(date)
}

/**
 * Note List Screen - Main screen showing all notes in a sticky grid.
 */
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
    onRestoreFromLocalFile: () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // Reorderable state
    val notesState = remember { mutableStateListOf<Note>() }
    LaunchedEffect(notes) {
        notesState.clear()
        notesState.addAll(notes)
    }
    val lazyGridState = rememberLazyGridState()
    val reorderableState = rememberReorderableLazyGridState(lazyGridState) { from, to ->
        val item = notesState.removeAt(from.index)
        notesState.add(to.index, item)
        onNotesReordered(notesState.toList())
    }

    LaunchedEffect(lastDeletedNote) {
        lastDeletedNote?.let { note ->
            val result = snackbarHostState.showSnackbar(
                message = "Note deleted",
                actionLabel = "Undo",
                withDismissAction = true,
                duration = SnackbarDuration.Short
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
                    }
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
                        }
                    )
                },
                floatingActionButton = {
                    FloatingActionButton(onClick = onAddNote) {
                        Icon(Icons.Default.Add, contentDescription = "Add note")
                    }
                },
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { padding ->
                Column(modifier = Modifier.padding(padding)) {
                    if (isSearching) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search notes...") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null)
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true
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
                            contentPadding = PaddingValues(8.dp)
                        ) {
                            items(notesState, key = { it.id }) { note ->
                                val noteUiModel = NoteUiModel(
                                    id = note.id,
                                    title = note.title,
                                    content = note.content,
                                    hasReminder = note.reminderTime != null,
                                    formattedReminderTime = note.reminderTime?.let { formatTimestamp(it) } ?: "",
                                    reminderRecurrenceInterval = note.reminderRecurrenceInterval,
                                    reminderRecurrenceUnit = note.reminderRecurrenceUnit
                                )
                                ReorderableItem(
                                    state = reorderableState,
                                    key = note.id
                                ) {
                                    val interactionSource = remember { MutableInteractionSource() }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        NoteCard(
                                            note = noteUiModel,
                                            onClick = { onNoteClick(note.id) },
                                            modifier = Modifier.weight(1f),
                                            interactionSource = interactionSource
                                        )
                                        if (!isSearching) {
                                            IconButton(
                                                onClick = {},
                                                modifier = Modifier
                                                    .longPressDraggableHandle(
                                                        onDragStarted = {},
                                                        onDragStopped = {}
                                                    )
                                                    .clearAndSetSemantics { },
                                                interactionSource = interactionSource
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.DragHandle,
                                                    contentDescription = "Reorder note"
                                                )
                                            }
                                        }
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
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun DrawerContent(
    onImportFromKeep: () -> Unit,
    onBackupToLocalFile: () -> Unit,
    onRestoreFromLocalFile: () -> Unit
) {
    Column(modifier = Modifier.padding(16.dp)) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(vertical = 16.dp)
        )

        NavigationDrawerItem(
            label = { Text("Backup") },
            icon = { Icon(Icons.Filled.Upload, contentDescription = "Backup") },
            selected = false,
            onClick = onBackupToLocalFile
        )

        NavigationDrawerItem(
            label = { Text("Restore") },
            icon = { Icon(Icons.Filled.Download, contentDescription = "Restore") },
            selected = false,
            onClick = onRestoreFromLocalFile
        )

        NavigationDrawerItem(
            label = { Text("Import from Google Keep") },
            icon = { Icon(Icons.Default.Refresh, contentDescription = null) },
            selected = false,
            onClick = onImportFromKeep
        )
    }
}

@Composable
private fun EmptySearchState(searchQuery: String, onClearSearch: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "🔍",
            style = MaterialTheme.typography.displayLarge,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        Text(
            text = "No notes matching \"$searchQuery\"",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Try a different search term",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 24.dp)
        )
        OutlinedButton(onClick = { onClearSearch("") }) {
            Text("Clear search")
        }
    }
}

@Composable
private fun EmptyState(onAddNote: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "📝",
            style = MaterialTheme.typography.displayLarge,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        Text(
            text = "No notes yet",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Tap + to create your first note",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 24.dp)
        )
        Button(onClick = onAddNote) {
            Text("Create note")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteCard(
    note: NoteUiModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource? = null
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        onClick = onClick,
        interactionSource = interactionSource
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            if (note.title.isNotEmpty()) {
                Text(
                    text = note.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            Text(
                text = note.content.take(100),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
            if (note.hasReminder) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!note.formattedReminderTime.isNullOrEmpty()) {
                        Text(
                            text = "⏰ ${note.formattedReminderTime}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (note.reminderRecurrenceUnit != null && note.reminderRecurrenceInterval != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        val unitText = when (note.reminderRecurrenceUnit) {
                            "day" -> if (note.reminderRecurrenceInterval == 1) "daily" else "every ${note.reminderRecurrenceInterval} days"
                            "week" -> if (note.reminderRecurrenceInterval == 1) "weekly" else "every ${note.reminderRecurrenceInterval} weeks"
                            "month" -> if (note.reminderRecurrenceInterval == 1) "monthly" else "every ${note.reminderRecurrenceInterval} months"
                            else -> "recurring"
                        }
                        Text(
                            text = "($unitText)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}
