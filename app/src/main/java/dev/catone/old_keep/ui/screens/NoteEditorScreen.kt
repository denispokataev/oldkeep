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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.catone.old_keep.services.RecurrenceUnit
import java.text.SimpleDateFormat
import java.util.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce

// ==================== Constants ====================
private const val ONE_HOUR_AHEAD_MS = 3600000L
private const val AUTO_SAVE_DEBOUNCE_MS = 1000L
private const val MAX_RECURRENCE_INTERVAL = 30
private const val DEFAULT_RECURRENCE_INTERVAL = 1

// Snapshot data class for debounced autosave
private data class EditorSnapshot(
    val title: String,
    val content: String,
    val reminderTime: Long?,
    val recurrence: Recurrence,
)

// ==================== Recurrence Model ====================
/**
 * Sealed class representing reminder recurrence patterns. Replaces string-based recurrence ("Once",
 * "Every").
 */
sealed class Recurrence {
    object Once : Recurrence()

    data class Every(val interval: Int, val unit: RecurrenceUnit) : Recurrence()

    companion object {
        fun fromDbValues(interval: Int?, unit: String?): Recurrence =
            when {
                interval == null || (interval == 1 && unit == null) -> Once
                else -> Every(interval, RecurrenceUnit.fromString(unit) ?: RecurrenceUnit.DAY)
            }

        fun toDbValues(recurrence: Recurrence): Pair<Int?, String?> =
            when (recurrence) {
                Once -> Pair(null, null)
                is Every -> Pair(recurrence.interval, RecurrenceUnit.toString(recurrence.unit))
            }
    }
}

// ==================== Editor State ====================
/**
 * Manages all state for the Note Editor screen. Encapsulates validation logic and state
 * transformations.
 */
class NoteEditorState(
    initialTitle: String = "",
    initialContent: String = "",
    initialReminderTime: Long? = null,
    initialRecurrenceInterval: Int? = null,
    initialRecurrenceUnit: String? = null,
) {
    val title = mutableStateOf(initialTitle)
    val content = mutableStateOf(initialContent)
    val reminderTime = mutableStateOf<Long?>(initialReminderTime)
    val recurrence =
        mutableStateOf(Recurrence.fromDbValues(initialRecurrenceInterval, initialRecurrenceUnit))
    val showDeleteDialog = mutableStateOf(false)
    val showDatePicker = mutableStateOf(false)
    val showTimePicker = mutableStateOf(false)
    val showPermissionDialog = mutableStateOf(false)
    val hasShownInitialPermissionCheck = mutableStateOf(false)
    val intervalInput = mutableStateOf(getIntervalString(recurrence.value))
    val tempDate = mutableStateOf(initializeTempDate(initialReminderTime))
    val isSaving = mutableStateOf(false)
    val lastSaved = mutableStateOf("")

    // Computed properties
    val hasReminder: Boolean
        get() = reminderTime.value != null

    val isRecurring: Boolean
        get() = recurrence.value is Recurrence.Every

    init {
        // Sync state when note data arrives (e.g., from notification tap)
        if (initialReminderTime != null || initialRecurrenceInterval != null) {
            syncWithNoteData(
                initialTitle,
                initialContent,
                initialReminderTime,
                initialRecurrenceInterval,
                initialRecurrenceUnit,
            )
        }
    }

    private fun initializeTempDate(reminderTime: Long?): Date {
        return if (reminderTime == null) {
            Date(System.currentTimeMillis() + ONE_HOUR_AHEAD_MS)
        } else {
            Date(reminderTime)
        }
    }

    fun syncWithNoteData(
        initialTitle: String,
        initialContent: String,
        initialReminderTime: Long?,
        initialRecurrenceInterval: Int?,
        initialRecurrenceUnit: String?,
    ) {
        title.value = initialTitle
        content.value = initialContent
        reminderTime.value = initialReminderTime
        recurrence.value = Recurrence.fromDbValues(initialRecurrenceInterval, initialRecurrenceUnit)
        intervalInput.value = getIntervalString(recurrence.value)
        initialReminderTime?.let { tempDate.value = Date(it) }
    }

    fun clearReminder() {
        reminderTime.value = null
        recurrence.value = Recurrence.Once
        intervalInput.value = DEFAULT_RECURRENCE_INTERVAL.toString()
        tempDate.value = Date()
    }

    fun setRecurrenceEvery() {
        if (recurrence.value !is Recurrence.Every) {
            recurrence.value = Recurrence.Every(DEFAULT_RECURRENCE_INTERVAL, RecurrenceUnit.DAY)
            intervalInput.value = DEFAULT_RECURRENCE_INTERVAL.toString()
        }
    }

    fun updateInterval(newValue: String) {
        val parsed = newValue.toIntOrNull()
        if (parsed != null && parsed in 1..MAX_RECURRENCE_INTERVAL) {
            intervalInput.value = parsed.toString()
            when (val r = recurrence.value) {
                is Recurrence.Every -> recurrence.value = r.copy(interval = parsed)
                else -> recurrence.value = Recurrence.Every(parsed, RecurrenceUnit.DAY)
            }
        } else if (newValue.isEmpty()) {
            intervalInput.value = ""
            when (val r = recurrence.value) {
                is Recurrence.Every ->
                    recurrence.value = r.copy(interval = DEFAULT_RECURRENCE_INTERVAL)
                else ->
                    recurrence.value =
                        Recurrence.Every(DEFAULT_RECURRENCE_INTERVAL, RecurrenceUnit.DAY)
            }
        }
    }

    fun updateRecurrenceUnit(unit: RecurrenceUnit) {
        when (val r = recurrence.value) {
            is Recurrence.Every -> recurrence.value = r.copy(unit = unit)
            else -> recurrence.value = Recurrence.Every(DEFAULT_RECURRENCE_INTERVAL, unit)
        }
    }

    fun getRecurrenceUnitString(): String? =
        when (val r = recurrence.value) {
            Recurrence.Once -> null
            is Recurrence.Every -> RecurrenceUnit.toString(r.unit)
        }

    fun getRecurrenceInterval(): Int? =
        when (val r = recurrence.value) {
            Recurrence.Once -> null
            is Recurrence.Every -> r.interval
        }

    private fun getIntervalString(recurrence: Recurrence): String =
        when (recurrence) {
            Recurrence.Once -> DEFAULT_RECURRENCE_INTERVAL.toString()
            is Recurrence.Every -> recurrence.interval.toString()
        }

    fun validateAndConvertForSave(): Triple<String, String, SaveParams?> {
        val titleStr = title.value.trim()
        val contentStr = content.value.trim()
        val saveParams =
            if (hasReminder) {
                val (interval, unit) = Recurrence.toDbValues(recurrence.value)
                SaveParams(
                    reminderTime = reminderTime.value!!,
                    recurrenceInterval = interval,
                    recurrenceUnit = unit,
                )
            } else {
                null
            }
        return Triple(titleStr, contentStr, saveParams)
    }

    data class SaveParams(
        val reminderTime: Long,
        val recurrenceInterval: Int?,
        val recurrenceUnit: String?,
    )
}

// ==================== Date Picker Dialog ====================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialog(initialDate: Date, onDateSelected: (Date) -> Unit, onDismiss: () -> Unit) {
    val cal = Calendar.getInstance().apply { timeInMillis = initialDate.time }
    val calendar =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(Calendar.YEAR, cal.get(Calendar.YEAR))
            set(Calendar.MONTH, cal.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, cal.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    val todayMillis =
        Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            .apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            .timeInMillis

    val datePickerState =
        rememberDatePickerState(
            initialSelectedDateMillis = calendar.timeInMillis,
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
                    datePickerState.selectedDateMillis?.let { millis ->
                        val selectedCal =
                            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = millis
                            }
                        val originalCal = Calendar.getInstance().apply { time = initialDate }
                        val selectedDate =
                            Calendar.getInstance()
                                .apply {
                                    set(Calendar.YEAR, selectedCal.get(Calendar.YEAR))
                                    set(Calendar.MONTH, selectedCal.get(Calendar.MONTH))
                                    set(
                                        Calendar.DAY_OF_MONTH,
                                        selectedCal.get(Calendar.DAY_OF_MONTH),
                                    )
                                    set(Calendar.HOUR_OF_DAY, originalCal.get(Calendar.HOUR_OF_DAY))
                                    set(Calendar.MINUTE, originalCal.get(Calendar.MINUTE))
                                    set(Calendar.SECOND, 0)
                                    set(Calendar.MILLISECOND, 0)
                                }
                                .time
                        onDateSelected(selectedDate)
                    }
                }
            ) {
                Text("Next")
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

// ==================== Time Picker Dialog ====================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(initialDate: Date, onTimeSelected: (Date) -> Unit, onDismiss: () -> Unit) {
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
                    Calendar.getInstance()
                        .apply {
                            timeInMillis = initialDate.time
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        .time
                        .let { finalDate -> onTimeSelected(finalDate) }
                }
            ) {
                Text("OK")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ==================== Extracted Composables ====================
@Composable
fun TitleField(
    title: State<String>,
    onTitleChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = title.value,
        onValueChange = onTitleChange,
        label = { Text("Title") },
        modifier = modifier.fillMaxWidth().padding(16.dp),
        maxLines = 1,
    )
}

@Composable
fun ContentField(
    content: State<String>,
    onContentChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = content.value,
        onValueChange = onContentChange,
        label = { Text("Content") },
        modifier = modifier.fillMaxWidth().padding(16.dp).heightIn(min = 300.dp),
        minLines = 10,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSection(
    state: NoteEditorState,
    hasAlarmPermission: Boolean,
    onPermissionRequested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = "Reminder", style = MaterialTheme.typography.titleMedium)

            Spacer(modifier = Modifier.height(16.dp))

            // Date row
            ReminderDateTimeRow(
                label = "Date",
                value = formatReminderDate(state.tempDate.value),
                onClick = {
                    if (!hasAlarmPermission) {
                        onPermissionRequested()
                    } else {
                        state.reminderTime.value?.let { state.tempDate.value = Date(it) }
                        state.showDatePicker.value = true
                    }
                },
                enabled = state.reminderTime.value == null || hasAlarmPermission,
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Time row
            ReminderDateTimeRow(
                label = "Time",
                value = formatReminderTimeOnly(state.tempDate.value),
                onClick = {
                    if (!hasAlarmPermission) {
                        onPermissionRequested()
                    } else {
                        state.reminderTime.value?.let { state.tempDate.value = Date(it) }
                        state.showTimePicker.value = true
                    }
                },
                enabled = state.reminderTime.value == null || hasAlarmPermission,
            )

            // Recurrence chips row - always visible
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // "Once" chip
                FilterChip(
                    selected = state.recurrence.value is Recurrence.Once,
                    onClick = { state.recurrence.value = Recurrence.Once },
                    label = { Text("Once") },
                )
                // "Every" chip
                FilterChip(
                    selected = state.recurrence.value is Recurrence.Every,
                    onClick = { state.setRecurrenceEvery() },
                    label = { Text("Every") },
                )

                // Interval input (only shown when "Every" is selected)
                if (state.recurrence.value is Recurrence.Every) {
                    OutlinedTextField(
                        value = state.intervalInput.value,
                        onValueChange = state::updateInterval,
                        modifier = Modifier.width(60.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        maxLines = 1,
                        singleLine = true,
                        placeholder = { Text(DEFAULT_RECURRENCE_INTERVAL.toString()) },
                    )

                    // Unit dropdown
                    var expanded by remember { mutableStateOf(false) }
                    val units =
                        listOf(RecurrenceUnit.DAY, RecurrenceUnit.WEEK, RecurrenceUnit.MONTH)

                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                    ) {
                        OutlinedTextField(
                            value =
                                RecurrenceUnit.toString(
                                        (state.recurrence.value as Recurrence.Every).unit
                                    )
                                    .replaceFirstChar { it.uppercase() },
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.menuAnchor().width(100.dp),
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                            },
                        )

                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                        ) {
                            units.forEach { unit ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            RecurrenceUnit.toString(unit).replaceFirstChar {
                                                it.uppercase()
                                            }
                                        )
                                    },
                                    onClick = {
                                        state.updateRecurrenceUnit(unit)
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
                    onClick = state::clearReminder,
                    modifier = Modifier.weight(1f),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                    enabled = state.hasReminder,
                ) {
                    Text("Remove")
                }
                Button(
                    onClick = {
                        state.showDatePicker.value = false
                        state.showTimePicker.value = false
                    },
                    modifier = Modifier.weight(1f),
                    enabled = state.hasReminder || state.isRecurring,
                ) {
                    Text("Set")
                }
            }
        }
    }
}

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

// ==================== Formatting Utils ====================
private fun formatReminderDate(date: Date): String {
    val format = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
    return format.format(date)
}

private fun formatReminderTimeOnly(date: Date): String {
    val format = SimpleDateFormat("HH:mm", Locale.getDefault())
    return format.format(date)
}

// ==================== Main Screen ====================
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
    val state = remember {
        NoteEditorState(
            initialTitle = initialTitle,
            initialContent = initialContent,
            initialReminderTime = initialReminderTime,
            initialRecurrenceInterval = initialRecurrenceInterval,
            initialRecurrenceUnit = initialRecurrenceUnit,
        )
    }

    // Sync state with note data when initial parameters change (e.g., after loading from DB)
    LaunchedEffect(
        noteId,
        initialTitle,
        initialContent,
        initialReminderTime,
        initialRecurrenceInterval,
        initialRecurrenceUnit,
    ) {
        if (noteId != null) {
            state.syncWithNoteData(
                initialTitle = initialTitle,
                initialContent = initialContent,
                initialReminderTime = initialReminderTime,
                initialRecurrenceInterval = initialRecurrenceInterval,
                initialRecurrenceUnit = initialRecurrenceUnit,
            )
        }
    }

    // Save on open (when screen first loads with existing note data)
    LaunchedEffect(noteId) {
        if (
            noteId != null && (state.title.value.isNotBlank() || state.content.value.isNotBlank())
        ) {
            state.isSaving.value = true
            val (interval, unit) = Recurrence.toDbValues(state.recurrence.value)
            onSave(state.title.value, state.content.value, state.reminderTime.value, interval, unit)
            state.isSaving.value = false
            state.lastSaved.value = "Just now"
        }
    }

    // Auto-save with debounce using snapshotFlow
    LaunchedEffect(Unit) {
        snapshotFlow {
                EditorSnapshot(
                    title = state.title.value,
                    content = state.content.value,
                    reminderTime = state.reminderTime.value,
                    recurrence = state.recurrence.value,
                )
            }
            .debounce(AUTO_SAVE_DEBOUNCE_MS)
            .collectLatest { snapshot ->
                state.isSaving.value = true
                val (interval, unit) = Recurrence.toDbValues(snapshot.recurrence)
                onSave(snapshot.title, snapshot.content, snapshot.reminderTime, interval, unit)
                state.isSaving.value = false
                state.lastSaved.value = "Just now"
            }
    }

    // Save on close
    DisposableEffect(Unit) {
        onDispose {
            val (title, content, reminderTime) =
                Triple(state.title.value, state.content.value, state.reminderTime.value)
            val (interval, unit) = Recurrence.toDbValues(state.recurrence.value)
            onSave(title, content, reminderTime, interval, unit)
        }
    }

    // Date picker dialog
    if (state.showDatePicker.value) {
        DatePickerDialog(
            initialDate = state.tempDate.value,
            onDateSelected = { date ->
                state.tempDate.value = date
                state.showDatePicker.value = false
                state.showTimePicker.value = true
            },
            onDismiss = { state.showDatePicker.value = false },
        )
    }

    // Time picker dialog
    if (state.showTimePicker.value) {
        TimePickerDialog(
            initialDate = state.tempDate.value,
            onTimeSelected = { dateTime ->
                state.tempDate.value = dateTime
                state.reminderTime.value = dateTime.time
                state.showTimePicker.value = false
            },
            onDismiss = { state.showTimePicker.value = false },
        )
    }

    // Permission dialog
    LaunchedEffect(state.reminderTime.value, hasAlarmPermission) {
        if (
            state.reminderTime.value != null &&
                !hasAlarmPermission &&
                !state.hasShownInitialPermissionCheck.value
        ) {
            state.showPermissionDialog.value = true
        }
    }

    if (state.showPermissionDialog.value) {
        AlertDialog(
            onDismissRequest = { state.showPermissionDialog.value = false },
            title = { Text("Permission Required") },
            text = {
                Text(
                    "To set reminders, you need to grant notification and alarm permissions. Would you like to open settings?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.showPermissionDialog.value = false
                        onOpenPermissionSettings()
                    }
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        state.showPermissionDialog.value = false
                        state.clearReminder()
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
                    if (noteId != null) {
                        IconButton(onClick = { state.showDeleteDialog.value = true }) {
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

            TitleField(title = state.title, onTitleChange = { state.title.value = it })
            ContentField(content = state.content, onContentChange = { state.content.value = it })

            ReminderSection(
                state = state,
                hasAlarmPermission = hasAlarmPermission,
                onPermissionRequested = onPermissionRequested,
            )

            // Last saved indicator
            if (state.isSaving.value) {
                Text(
                    text = "Saving...",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(16.dp),
                )
            } else if (state.lastSaved.value.isNotEmpty()) {
                Text(
                    text = "Last saved: ${state.lastSaved.value}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    // Delete confirmation dialog
    if (state.showDeleteDialog.value) {
        AlertDialog(
            onDismissRequest = { state.showDeleteDialog.value = false },
            title = { Text("Delete Note") },
            text = {
                Text("Are you sure you want to delete this note? This action cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete()
                        state.showDeleteDialog.value = false
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { state.showDeleteDialog.value = false }) { Text("Cancel") }
            },
        )
    }
}
