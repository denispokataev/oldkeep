package dev.catone.old_keep.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Note Editor Screen - Create and edit notes with optional reminders.
 *
 * Features:
 * - Auto-save with 1-second debounce using single shared timer
 * - Save on open for existing notes
 * - Add/remove reminders with separate date and time pickers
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
    initialRecurrenceInterval: Int? = 1,
    initialRecurrenceUnit: String? = "day",
    onSave: (String, String, Long?, Int?, String?) -> Unit = { _, _, _, _, _ -> },
    onDelete: () -> Unit = {},
    onBack: () -> Unit = {},
    hasAlarmPermission: Boolean = true,
    onOpenPermissionSettings: () -> Unit = {},
    onPermissionRequested: () -> Unit = {},
) {
    var title by remember { mutableStateOf(initialTitle) }
    var content by remember { mutableStateOf(initialContent) }
    var reminderTime by remember { mutableStateOf<Long?>(initialReminderTime) }
    var recurrenceType by remember {
        mutableStateOf<String?>(
            if (
                initialRecurrenceInterval == null ||
                    initialRecurrenceInterval == 1 && initialRecurrenceUnit == null
            )
                "Once"
            else "Every"
        )
    }
    var recurrenceInterval by remember { mutableStateOf<Int>(initialRecurrenceInterval ?: 1) }
    var recurrenceUnit by remember { mutableStateOf<String>(initialRecurrenceUnit ?: "day") }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showPermissionDialog by remember { mutableStateOf(false) }
    var hasShownInitialPermissionCheck by remember { mutableStateOf(false) }
    var intervalInput by remember { mutableStateOf(recurrenceInterval.toString()) }

    // Default to 1 hour ahead for new notes, otherwise use existing reminder time
    val defaultDate = remember {
        if (initialReminderTime == null) {
            Date(System.currentTimeMillis() + 3600000) // 1 hour ahead
        } else {
            Date(reminderTime ?: System.currentTimeMillis())
        }
    }
    var tempDate by remember { mutableStateOf<Date>(defaultDate) }

    // Sync mutable state with note data when it arrives (e.g., from notification tap)
    LaunchedEffect(
        noteId,
        initialTitle,
        initialContent,
        initialReminderTime,
        initialRecurrenceInterval,
        initialRecurrenceUnit,
    ) {
        if (noteId != null) {
            title = initialTitle
            content = initialContent
            reminderTime = initialReminderTime
            // Sync tempDate with reminder time to display correct date/time in UI
            initialReminderTime?.let { tempDate = Date(it) }
            recurrenceInterval = initialRecurrenceInterval ?: 1
            recurrenceUnit = initialRecurrenceUnit ?: "day"
            recurrenceType =
                if (
                    initialRecurrenceInterval == null ||
                        initialRecurrenceInterval == 1 && initialRecurrenceUnit == null
                )
                    "Once"
                else "Every"
            intervalInput = recurrenceInterval.toString()
        }
    }
    var lastSaved by remember { mutableStateOf<String>("") }
    var isSaving by remember { mutableStateOf(false) }
    // Single timer job for debounced save - reuses same timer instead of creating new ones
    var saveJob by remember { mutableStateOf<Job?>(null) }

    // Check permission when reminder is set and show dialog if needed
    LaunchedEffect(reminderTime, hasAlarmPermission) {
        if (reminderTime != null && !hasAlarmPermission && !hasShownInitialPermissionCheck) {
            showPermissionDialog = true
        }
    }

    // Update interval input when recurrenceType changes
    LaunchedEffect(recurrenceType) { if (recurrenceType == "Once") {} }

    // Save on open (when screen first loads with existing note data)
    LaunchedEffect(noteId) {
        if (noteId != null && (initialTitle.isNotBlank() || initialContent.isNotBlank())) {
            isSaving = true
            val finalRecurrenceUnit = if (recurrenceType == "Once") null else recurrenceUnit
            onSave(
                initialTitle,
                initialContent,
                initialReminderTime,
                initialRecurrenceInterval,
                finalRecurrenceUnit,
            )
            isSaving = false
            lastSaved = "Just now"
        }
    }

    // Auto-save with 1-second debounce - uses single shared timer (cancels previous job on each
    // change)
    LaunchedEffect(title, content, reminderTime, recurrenceInterval, recurrenceUnit) {
        // Cancel any pending save job
        saveJob?.cancel()

        // Schedule new save after 1 second using the Job for cancellation
        saveJob = launch {
            delay(1000L)
            isSaving = true
            val finalRecurrenceUnit = if (recurrenceType == "Once") null else recurrenceUnit
            onSave(title, content, reminderTime, recurrenceInterval, finalRecurrenceUnit)
            isSaving = false
            lastSaved = "Just now"
        }
    }

    // Save on close (when navigating back)
    DisposableEffect(Unit) {
        onDispose {
            // Final save when leaving the screen
            val finalRecurrenceUnit = if (recurrenceType == "Once") null else recurrenceUnit
            onSave(title, content, reminderTime, recurrenceInterval, finalRecurrenceUnit)
        }
    }

    // Date picker dialog
    if (showDatePicker) {
        DatePickerDialog(
            initialDate = tempDate,
            onDateSelected = { selectedDate ->
                tempDate = selectedDate
                showDatePicker = false
                showTimePicker = true
            },
            onDismiss = { showDatePicker = false },
        )
    }

    // Time picker dialog
    if (showTimePicker) {
        TimePickerDialog(
            initialDate = tempDate,
            onDateTimeSelected = { finalDateTime ->
                reminderTime = finalDateTime.time
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
        )
    }

    // Permission dialog - shown when trying to set reminder without permission
    if (showPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionDialog = false },
            title = { Text("Permission Required") },
            text = {
                Text(
                    "To set reminders, you need to grant notification and alarm permissions. Would you like to open settings?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermissionDialog = false
                        onOpenPermissionSettings()
                    }
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPermissionDialog = false
                        // Clear the reminder if user doesn't want to grant permission
                        reminderTime = null
                    }
                ) {
                    Text("Cancel")
                }
            },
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
                },
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
        ) {
            // Alarm permission warning
            if (!hasAlarmPermission) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Reminder permission denied",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = "Enable exact alarm permissions to schedule reminders",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        TextButton(onClick = onOpenPermissionSettings) { Text("Open Settings") }
                    }
                }
            }

            // Title field
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                maxLines = 1,
            )

            // Content field
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("Content") },
                modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 300.dp),
                minLines = 10,
            )

            // Reminder section
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = "Reminder", style = MaterialTheme.typography.titleMedium)

                    Spacer(modifier = Modifier.height(16.dp))

                    // Date row
                    ReminderDateTimeRow(
                        label = "Date",
                        value = formatReminderDate(tempDate),
                        onClick = {
                            if (!hasAlarmPermission) {
                                onPermissionRequested()
                            } else {
                                val currentTime = reminderTime
                                if (currentTime != null) {
                                    tempDate = Date(currentTime)
                                }
                                showDatePicker = true
                            }
                        },
                        enabled = reminderTime == null || hasAlarmPermission,
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Time row
                    ReminderDateTimeRow(
                        label = "Time",
                        value = formatReminderTimeOnly(tempDate),
                        onClick = {
                            if (!hasAlarmPermission) {
                                onPermissionRequested()
                            } else {
                                val currentTime = reminderTime
                                if (currentTime != null) {
                                    tempDate = Date(currentTime)
                                }
                                showTimePicker = true
                            }
                        },
                        enabled = reminderTime == null || hasAlarmPermission,
                    )

                    // Recurrence chips row - always visible
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // "Once" chip
                        FilterChip(
                            selected = recurrenceType == "Once",
                            onClick = { recurrenceType = "Once" },
                            label = { Text("Once") },
                        )
                        // "Every" chip
                        FilterChip(
                            selected = recurrenceType == "Every",
                            onClick = {
                                recurrenceType = "Every"
                                // Set default recurrence pattern when switching to Every
                                if (recurrenceUnit == null) {
                                    recurrenceUnit = "day"
                                }
                            },
                            label = { Text("Every") },
                        )

                        // Interval input (only shown when "Every" is selected)
                        if (recurrenceType == "Every") {
                            OutlinedTextField(
                                value = intervalInput,
                                onValueChange = { newValue ->
                                    // Only allow positive integers, max 30
                                    val parsed = newValue.toIntOrNull()
                                    if (parsed != null && parsed in 1..30) {
                                        intervalInput = parsed.toString()
                                        recurrenceInterval = parsed
                                    } else if (newValue.isEmpty()) {
                                        intervalInput = ""
                                        recurrenceInterval = 1
                                    }
                                },
                                modifier = Modifier.width(60.dp),
                                keyboardOptions =
                                    KeyboardOptions(keyboardType = KeyboardType.Number),
                                maxLines = 1,
                                singleLine = true,
                                placeholder = { Text("1") },
                            )

                            // Unit dropdown (only shown when "Every" is selected)
                            var expanded by remember { mutableStateOf(false) }
                            val units = listOf("day", "week", "month")

                            ExposedDropdownMenuBox(
                                expanded = expanded,
                                onExpandedChange = { expanded = it },
                            ) {
                                OutlinedTextField(
                                    value = recurrenceUnit.replaceFirstChar { it.uppercase() },
                                    onValueChange = {},
                                    readOnly = true,
                                    modifier = Modifier.menuAnchor().width(100.dp),
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(
                                            expanded = expanded
                                        )
                                    },
                                )

                                ExposedDropdownMenu(
                                    expanded = expanded,
                                    onDismissRequest = { expanded = false },
                                ) {
                                    units.forEach { unit ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(unit.replaceFirstChar { it.uppercase() })
                                            },
                                            onClick = {
                                                recurrenceUnit = unit
                                                expanded = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                reminderTime = null
                                recurrenceType = "Once"
                                recurrenceInterval = 1
                                recurrenceUnit = "day"
                                intervalInput = "1"
                                tempDate = Date()
                            },
                            modifier = Modifier.weight(1f),
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error
                                ),
                            enabled = reminderTime != null,
                        ) {
                            Text("Remove")
                        }
                        Button(
                            onClick = {
                                // Save and close dialog if open
                                showDatePicker = false
                                showTimePicker = false
                            },
                            modifier = Modifier.weight(1f),
                            enabled = reminderTime != null || recurrenceType == "Every",
                        ) {
                            Text("Set")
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
                    modifier = Modifier.padding(16.dp),
                )
            } else if (lastSaved.isNotEmpty()) {
                Text(
                    text = "Last saved: $lastSaved",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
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
            text = {
                Text("Are you sure you want to delete this note? This action cannot be undone.")
            },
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
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            },
        )
    }
}

/** A clickable row displaying a date or time value. */
@Composable
private fun ReminderDateTimeRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (enabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.Default.ArrowForward,
                contentDescription = "Select $label",
                modifier = Modifier.size(20.dp),
                tint =
                    if (enabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Date Picker Dialog */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DatePickerDialog(
    initialDate: Date,
    onDateSelected: (Date) -> Unit,
    onDismiss: () -> Unit,
) {
    val calendar =
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    val todayMillis = calendar.timeInMillis
    val datePickerState =
        rememberDatePickerState(
            initialSelectedDateMillis = initialDate.time,
            selectableDates =
                object : SelectableDates {
                    override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                        return utcTimeMillis >= todayMillis
                    }
                },
        )

    androidx.compose.material3.DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val selectedMillis =
                        datePickerState.selectedDateMillis ?: System.currentTimeMillis()
                    val newDate = Date(selectedMillis)
                    onDateSelected(newDate)
                }
            ) {
                Text("OK")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        androidx.compose.material3.DatePicker(
            state = datePickerState,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Time Picker Dialog */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    initialDate: Date,
    onDateTimeSelected: (Date) -> Unit,
    onDismiss: () -> Unit,
) {
    val calendar = Calendar.getInstance().apply { time = initialDate }
    val timePickerState =
        rememberTimePickerState(
            initialHour = calendar.get(Calendar.HOUR_OF_DAY),
            initialMinute = calendar.get(Calendar.MINUTE),
            is24Hour = true,
        )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Time") },
        text = {
            Column {
                Text("Selected date: ${formatReminderDate(initialDate)}")
                Spacer(modifier = Modifier.height(16.dp))
                androidx.compose.material3.TimePicker(state = timePickerState)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val finalCalendar =
                        Calendar.getInstance().apply {
                            timeInMillis = initialDate.time
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                    onDateTimeSelected(finalCalendar.time)
                }
            ) {
                Text("OK")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun formatReminderDate(date: Date): String {
    val format = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    return format.format(date)
}

private fun formatReminderTime(timestamp: Long): String {
    val date = Date(timestamp)
    val format = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault())
    return format.format(date)
}

private fun formatReminderTimeOnly(date: Date): String {
    val format = SimpleDateFormat("HH:mm", Locale.getDefault())
    return format.format(date)
}

private fun formatDateOnly(timestamp: Long): String {
    val date = Date(timestamp)
    val format = SimpleDateFormat("EEEE, MMM dd, yyyy", Locale.getDefault())
    return format.format(date)
}

// UI model is defined in NoteListScreen.kt to avoid duplication
