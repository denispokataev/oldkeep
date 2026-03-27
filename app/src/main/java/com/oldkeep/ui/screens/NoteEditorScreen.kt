package com.oldkeep.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

/**
 * Note Editor Screen - Create and edit notes with optional reminders.
 *
 * Features:
 * - Auto-save with debounce
 * - Add/remove reminders with time picker
 * - Plain text editing
 * - Delete with confirmation
 * - Alarm permission warning
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    noteId: String? = null,
    initialTitle: String = "",
    initialContent: String = "",
    initialReminderTime: Long? = null,
    initialReminderRecurring: String? = null,
    onSave: (String, String, Long?, String?) -> Unit = { _, _, _, _ -> },
    onDelete: () -> Unit = {},
    onBack: () -> Unit = {},
    hasAlarmPermission: Boolean = true,
    onOpenPermissionSettings: () -> Unit = {},
    
    onPermissionRequested: () -> Unit = {}
) {
    var title by remember { mutableStateOf(initialTitle) }
    var content by remember { mutableStateOf(initialContent) }
    var reminderTime by remember { mutableStateOf<Long?>(initialReminderTime) }
    var reminderRecurring by remember { mutableStateOf<String?>(initialReminderRecurring) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var tempDate by remember { mutableStateOf<Date>(Date(reminderTime ?: System.currentTimeMillis())) }
    var lastSaved by remember { mutableStateOf<String>("") }
    var isSaving by remember { mutableStateOf(false) }

    // Auto-save with 5-second debounce
    LaunchedEffect(title, content, reminderTime, reminderRecurring) {
        // Show saving indicator
        isSaving = true
        // Wait 5 seconds after last change before saving
        delay(5000L)
        onSave(title, content, reminderTime, reminderRecurring)
        isSaving = false
        lastSaved = "Just now"
    }

    // Date picker dialog
    if (showDatePicker) {
        AlertDialog(
            onDismissRequest = { showDatePicker = false },
            title = { Text("Select Date") },
            text = {
                // Simple date picker using TextField for now
                // Full implementation would use DatePickerDialog
                Text("Use time picker below")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDatePicker = false
                        showTimePicker = true
                    }
                ) {
                    Text("Set Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Time picker dialog - using Material 3 TimePicker
    if (showTimePicker) {
        val calendar = Calendar.getInstance()
        calendar.time = tempDate
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        val timePickerState = rememberTimePickerState(
            initialHour = hour,
            initialMinute = minute,
            is24Hour = true
        )

        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Set Reminder Time") },
            text = {
                Column {
                    Text("Current: ${formatReminderTime(tempDate.time)}")
                    Spacer(modifier = Modifier.height(16.dp))
                    // Material 3 TimePicker
                    androidx.compose.material3.TimePicker(
                        state = timePickerState
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        calendar.set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                        calendar.set(Calendar.MINUTE, timePickerState.minute)
                        reminderTime = calendar.time.time
                        showTimePicker = false
                    }
                ) {
                    Text("Set")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (noteId == null) "New Note" else "Edit Note") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    // Delete button (only for existing notes)
                    if (noteId != null) {
                        IconButton(onClick = { showDeleteDialog = true }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            // Alarm permission warning
            if (!hasAlarmPermission) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Reminder permission denied",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Enable exact alarm permission to schedule reminders",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                        TextButton(onClick = onOpenPermissionSettings) {
                            Text("Open Settings")
                        }
                    }
                }
            }

            // Title field
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                maxLines = 1
            )

            // Content field
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("Content") },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .heightIn(min = 300.dp),
                minLines = 10
            )

            // Reminder section
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Reminder",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Row {
                            if (reminderTime != null) {
                                Text(
                                    text = formatReminderTime(reminderTime!!),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(end = 16.dp)
                                )
                                IconButton(onClick = { reminderTime = null }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove reminder")
                                }
                            }
                            IconButton(
                                onClick = {
                                    // Request permission if not granted, otherwise open time picker
                                    if (!hasAlarmPermission) {
                                        onPermissionRequested()
                                    } else {
                                        tempDate = Date(reminderTime ?: System.currentTimeMillis())
                                        showTimePicker = true
                                    }
                                },
                                enabled = reminderTime == null
                            ) {
                                Icon(Icons.Default.Notifications, contentDescription = "Add reminder")
                            }
                        }
                    }

                    // Recurring options (only if reminder is set)
                    if (reminderTime != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = reminderRecurring == null,
                                onClick = { reminderRecurring = null },
                                label = { Text("Once") }
                            )
                            FilterChip(
                                selected = reminderRecurring == "daily",
                                onClick = { reminderRecurring = "daily" },
                                label = { Text("Daily") }
                            )
                            FilterChip(
                                selected = reminderRecurring == "weekly",
                                onClick = { reminderRecurring = "weekly" },
                                label = { Text("Weekly") }
                            )
                            FilterChip(
                                selected = reminderRecurring == "monthly",
                                onClick = { reminderRecurring = "monthly" },
                                label = { Text("Monthly") }
                            )
                        }
                    }
                }
            }

            // Last saved indicator
            if (isSaving) {
                Text(
                    text = "Saving...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(16.dp)
                )
            } else if (lastSaved.isNotEmpty()) {
                Text(
                    text = "Last saved: $lastSaved",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    // Delete confirmation dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Note") },
            text = { Text("Are you sure you want to delete this note? This action cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete()
                        showDeleteDialog = false
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun formatReminderTime(timestamp: Long): String {
    val date = Date(timestamp)
    val format = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
    return format.format(date)
}

// UI model is defined in NoteListScreen.kt to avoid duplication
