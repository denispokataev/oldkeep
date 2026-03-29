package dev.catone.old_keep.data

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Parser for Google Keep Takeout exports (JSON and HTML formats).
 * Supports importing notes from Keep's Takeout format.
 */
class NoteImportParser {
    companion object {
        private const val TAG = "NoteImportParser"
    }

    // Data class for recurrence schedule from Tasks.json
    private data class RecurrenceSchedule(
        val firstInstanceDate: Long,
        val intervalMultiplier: Int,
        val intervalUnit: String // "day", "week", "month"
    )

    /**
     * Parse JSON format from Google Keep Takeout.
     * Returns list of parsed notes or empty list if parsing fails.
     */
    fun parseJson(inputStream: InputStream): List<Note> {
        val jsonString = inputStream.bufferedReader().use { it.readText() }
        val jsonObject = JSONObject(jsonString)
        return parseJsonNotes(jsonObject)
    }

    /**
     * Parse HTML format from Google Keep Takeout.
     * Returns list of parsed notes or empty list if parsing fails.
     */
    fun parseHtml(inputStream: InputStream): List<Note> = try {
        val htmlString = inputStream.bufferedReader().use { it.readText() }
        val document = Jsoup.parse(htmlString)
        parseHtmlNotes(document)
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Parse JSON notes from Keep's format.
     * Each note has: title, text (content), createdTimestampUsec, updatedTimestampUsec
     */
    private fun parseJsonNotes(jsonObject: JSONObject): List<Note> {
        val notes = mutableListOf<Note>()
        val notesJsonArray = try {
            if (jsonObject.has("notes")) {
                jsonObject.getJSONArray("notes")
            } else {
                // Single note object: wrap it in an array
                val arr = JSONArray()
                arr.put(jsonObject)
                arr
            }
        } catch (e: Exception) {
            Log.e(TAG, "parseJsonNotes: Failed to get notes array", e)
            return emptyList()
        }

        for (i in 0 until notesJsonArray.length()) {
            val noteObj = notesJsonArray.getJSONObject(i)
            val title = noteObj.optString("title", "")

            // Parse content: prioritize listContent, fall back to textContent/text
            val content = when {
                noteObj.has("listContent") -> {
                    parseListContent(noteObj.getJSONArray("listContent"))
                }
                noteObj.has("textContent") -> {
                    noteObj.optString("textContent", "")
                }
                else -> {
                    noteObj.optString("text", "")
                }
            }

            // Skip if both title and content are empty
            if (title.isBlank() && content.isBlank()) {
                continue
            }

            // Parse timestamps (microseconds since epoch)
            val createdAtUsec = noteObj.optLong("createdTimestampUsec", 0)
            val updatedAtUsec = noteObj.optLong("userEditedTimestampUsec", System.currentTimeMillis() * 1000)

            // Convert microseconds to milliseconds
            val createdAt = if (createdAtUsec > 0) createdAtUsec / 1000 else System.currentTimeMillis()
            val updatedAt = if (updatedAtUsec > 0) updatedAtUsec / 1000 else System.currentTimeMillis()

            // Parse reminder if present (including recurrence)
            val (reminderTime, recurrenceInterval, recurrenceUnit) = parseReminder(noteObj)

            // Parse color if present (e.g., "DEFAULT", "RED", "BLUE", etc.)
            val color = noteObj.optString("color", "").takeIf { it.isNotEmpty() && it != "DEFAULT" }

            // Parse archived status
            val archived = noteObj.optBoolean("isArchived", false)

            notes.add(
                Note(
                    id = UUID.randomUUID().toString(),
                    title = title.trim(),
                    content = content.trim(),
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    reminderTime = reminderTime,
                    reminderRecurrenceInterval = recurrenceInterval,
                    reminderRecurrenceUnit = recurrenceUnit,
                    color = color,
                    archived = archived
                )
            )
        }

        return notes
    }

    /**
     * Parse reminder from Keep's JSON format, including recurrence.
     * Returns Triple of (timestamp, recurrenceInterval, recurrenceUnit)
     */
    private fun parseReminder(noteObj: JSONObject): Triple<Long?, Int?, String?> {
        val reminderObj = noteObj.optJSONObject("reminder") ?: return Triple(null, null, null)

        // Parse trigger time
        val timestampStr = reminderObj.optString("trigger_time", "")
        if (timestampStr.isEmpty()) {
            return Triple(null, null, null)
        }
        val timestamp = parseIso8601Timestamp(timestampStr)

        // Parse recurrence if present (recurrence is in the reminder object)
        if (reminderObj.has("recurrence")) {
            val recurrenceStr = reminderObj.getString("recurrence")
            val (interval, unit) = parseRecurrence(recurrenceStr)
            return Triple(timestamp, interval, unit)
        }

        return Triple(timestamp, null, null)
    }

    /**
     * Parse ISO 8601 timestamp string to milliseconds since epoch.
     * Supports formats with/without milliseconds, always assumes UTC.
     */
    private fun parseIso8601Timestamp(timestampStr: String): Long? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'"
        )
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.getDefault())
                format.timeZone = TimeZone.getTimeZone("UTC")
                return format.parse(timestampStr)?.time
            } catch (e: Exception) {
                // try next pattern
            }
        }
        return null
    }

    /**
     * Parse recurrence string from Keep (iCalendar RRULE format).
     * Supports: RRULE:FREQ=DAILY;INTERVAL=N, RRULE:FREQ=WEEKLY;INTERVAL=N, RRULE:FREQ=MONTHLY;INTERVAL=N
     * Returns Pair of (interval, unit)
     */
    private fun parseRecurrence(recurrence: String): Pair<Int?, String?> {
        try {
            // Extract the rule part after "RRULE:" if present
            val rrule = if (recurrence.startsWith("RRULE:")) {
                recurrence.substringAfter("RRULE:")
            } else {
                recurrence
            }

            if (rrule.isBlank()) return Pair(null, null)

            val parts = rrule.split(";")
            var interval: Int? = null
            var frequency: String? = null

            for (part in parts) {
                when {
                    part.startsWith("FREQ=") -> {
                        frequency = part.substringAfter("FREQ=").uppercase(Locale.getDefault())
                    }
                    part.startsWith("INTERVAL=") -> {
                        interval = part.substringAfter("INTERVAL=").toIntOrNull()
                    }
                }
            }

            // If no frequency found, invalid recurrence
            if (frequency == null) return Pair(null, null)

            // Map frequency to our unit format
            val unit = when (frequency) {
                "DAILY" -> "day"
                "WEEKLY" -> "week"
                "MONTHLY" -> "month"
                else -> return Pair(null, null) // Unsupported frequency
            }

            // Default interval is 1 if not specified
            val finalInterval = interval ?: 1

            return Pair(finalInterval, unit)
        } catch (e: Exception) {
            return Pair(null, null)
        }
    }

    /**
     * Parse listContent from Keep's JSON format.
     * Each item has "text" (the plain text), "textHtml" (HTML version), and "isChecked" (checkbox state).
     * Creates a markdown-style list using only the "text" fields.
     */
    private fun parseListContent(listArray: JSONArray): String {
        if (listArray.length() == 0) return ""

        val sb = StringBuilder()
        for (i in 0 until listArray.length()) {
            val item = listArray.getJSONObject(i)
            val text = item.optString("text", "").trim()
            if (text.isNotEmpty()) {
                // Add markdown list item with hyphen
                sb.append("- ").append(text).append("\n")
            }
        }
        return sb.toString().trimEnd() // Remove trailing newline
    }

    /**
     * Parse HTML notes from Keep's format.
     * HTML structure: <div class="note"> with <h1>title</h1> and <p>content</p>
     */
    /**
     * Parse Keep JSON format and also extract the raw task ID (if any) from the "tasks" field.
     * Returns list of pairs: (Note, rawTaskId?) where rawTaskId is the first task's id if present.
     */
    private fun parseKeepJsonWithTaskId(data: ByteArray): List<Pair<Note, String?>> {
        val notes = mutableListOf<Pair<Note, String?>>()
        try {
            val jsonString = String(data, Charsets.UTF_8)
            val jsonObject = JSONObject(jsonString)
            val notesJsonArray = if (jsonObject.has("notes")) {
                jsonObject.getJSONArray("notes")
            } else {
                // Single note object: wrap it in an array
                val arr = JSONArray()
                arr.put(jsonObject)
                arr
            }
            Log.d(TAG, "parseKeepJsonWithTaskId: Parsing ${notesJsonArray.length()} notes from JSON")

            for (i in 0 until notesJsonArray.length()) {
                val noteObj = notesJsonArray.getJSONObject(i)

                // Extract raw task ID if present (from tasks[0].id)
                var rawTaskId: String? = null
                val tasksArray = noteObj.optJSONArray("tasks")
                if (tasksArray != null && tasksArray.length() > 0) {
                    val taskObj = tasksArray.getJSONObject(0)
                    rawTaskId = if (taskObj.has("id")) taskObj.getString("id") else null
                    Log.d(TAG, "parseKeepJsonWithTaskId: Found task ID: $rawTaskId")
                } else {
                    Log.d(TAG, "parseKeepJsonWithTaskId: No tasks array found")
                }

                // Parse note fields (same as original parseJsonNotes logic)
                val title = noteObj.optString("title", "")
                Log.d(TAG, "parseKeepJsonWithTaskId: Note title: '$title'")

                // Parse content: prioritize listContent, fall back to textContent/text
                val content = when {
                    noteObj.has("listContent") -> {
                        parseListContent(noteObj.getJSONArray("listContent"))
                    }
                    noteObj.has("textContent") -> {
                        noteObj.optString("textContent", "")
                    }
                    else -> {
                        noteObj.optString("text", "")
                    }
                }

                // Skip if both title and content are empty
                if (title.isBlank() && content.isBlank()) {
                    Log.d(TAG, "parseKeepJsonWithTaskId: Skipping blank note")
                    continue
                }

                // Parse timestamps (microseconds since epoch)
                val createdAtUsec = noteObj.optLong("createdTimestampUsec", 0)
                val updatedAtUsec = noteObj.optLong("userEditedTimestampUsec", System.currentTimeMillis() * 1000)

                // Convert microseconds to milliseconds
                val createdAt = if (createdAtUsec > 0) createdAtUsec / 1000 else System.currentTimeMillis()
                val updatedAt = if (updatedAtUsec > 0) updatedAtUsec / 1000 else System.currentTimeMillis()

                // Parse reminder if present (including recurrence)
                val (reminderTime, recurrenceInterval, recurrenceUnit) = parseReminder(noteObj)

                // Parse color if present (e.g., "DEFAULT", "RED", "BLUE", etc.)
                val color = noteObj.optString("color", "").takeIf { it.isNotEmpty() && it != "DEFAULT" }

                // Parse archived status
                val archived = noteObj.optBoolean("isArchived", false)

                val note = Note(
                    id = UUID.randomUUID().toString(),
                    title = title.trim(),
                    content = content.trim(),
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    reminderTime = reminderTime,
                    reminderRecurrenceInterval = recurrenceInterval,
                    reminderRecurrenceUnit = recurrenceUnit,
                    color = color,
                    archived = archived
                )
                notes.add(Pair(note, rawTaskId))
                Log.d(TAG, "parseKeepJsonWithTaskId: Created note with taskId=$rawTaskId")
            }
        } catch (e: Exception) {
            Log.e(TAG, "parseKeepJsonWithTaskId: Exception parsing Keep JSON", e)
            // Return partial list or empty on error
        }
        Log.d(TAG, "parseKeepJsonWithTaskId: Returning ${notes.size} notes")
        return notes
    }

    private fun parseHtmlNotes(document: Document): List<Note> {
        val notes = mutableListOf<Note>()

        // Look for note containers
        val noteElements = document.select("div.note, div.content")

        for (noteEl in noteElements) {
            val title = noteEl.select("h1, .title").first()?.text() ?: ""
            val content = noteEl.select("p, .text, .content").first()?.text() ?: ""

            if (title.isBlank() && content.isBlank()) {
                continue
            }

            notes.add(
                Note(
                    id = UUID.randomUUID().toString(),
                    title = title.trim(),
                    content = content.trim(),
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                    reminderTime = null,
                    color = null,
                    archived = false
                )
            )
        }

        return notes
    }

    /**
     * Parse the Tasks.json from Google Takeout and build a map of recurrence schedules.
     * Key: external_reference_task_id (string)
     * Value: RecurrenceSchedule (with actual reminder time from task items)
     *
     * The actual reminder date for a recurring task instance is found in the items[].items[] array,
     * not in the recurrence's schedule.first_instance_date.
     *
     * Steps:
     * 1. Build recurrence map from recurrences (interval info)
     * 2. Process items[].items[] to get actual scheduled_time.start for each task instance
     * 3. Update recurrenceMap's firstInstanceDate with the actual scheduled time
     *    (skip items with visibility = "PAST_HIDDEN")
     */
    private fun parseTasksJson(data: ByteArray): Map<String, RecurrenceSchedule> {
        val recurrenceMap = mutableMapOf<String, RecurrenceSchedule>()
        try {
            val jsonString = String(data, Charsets.UTF_8)
            val jsonObject = JSONObject(jsonString)
            val items = jsonObject.optJSONArray("items") ?: return emptyMap()

            Log.d(TAG, "parseTasksJson: Found ${items.length()} task list items")

            // Step 1: Build initial recurrence map from recurrence definitions
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val recurrences = item.optJSONArray("recurrences") ?: continue

                for (j in 0 until recurrences.length()) {
                    val recurrence = recurrences.getJSONObject(j)
                    val externalId = if (recurrence.has("external_reference_task_id")) recurrence.getString("external_reference_task_id") else continue
                    val scheduleObj = recurrence.optJSONObject("schedule") ?: continue

                    // Parse interval info from schedule
                    val intervalObj = scheduleObj.optJSONObject("interval") ?: continue
                    val unit = when {
                        intervalObj.has("daily") -> "day"
                        intervalObj.has("weekly") -> "week"
                        intervalObj.has("monthly") -> "month"
                        else -> null
                    } ?: continue

                    val intervalMultiplier = intervalObj.optInt("interval_multiplier", 1)

                    // Parse first_instance_date from recurrence schedule as initial value (may be overwritten later)
                    val firstInstanceDateStr = scheduleObj.optString("first_instance_date", "")
                    val firstInstanceDate = if (firstInstanceDateStr.isNotEmpty()) {
                        parseIso8601Timestamp(firstInstanceDateStr) ?: 0L
                    } else {
                        0L
                    }

                    Log.d(TAG, "parseTasksJson: Stored recurrence: externalId=$externalId -> initialDate=$firstInstanceDate, interval=$intervalMultiplier, unit=$unit")
                    recurrenceMap[externalId] = RecurrenceSchedule(
                        firstInstanceDate = firstInstanceDate,
                        intervalMultiplier = intervalMultiplier,
                        intervalUnit = unit
                    )
                }
            }

            Log.d(TAG, "parseTasksJson: Recurrence map initialized with ${recurrenceMap.size} entries")

            // Step 2: Process items[].items[] to get actual reminder dates
            var taskItemsProcessed = 0
            var taskItemsUpdated = 0
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val taskItems = item.optJSONArray("items") ?: continue

                for (j in 0 until taskItems.length()) {
                    taskItemsProcessed++
                    val taskItem = taskItems.getJSONObject(j)

                    // Skip if visibility is PAST_HIDDEN
                    // val visibility = taskItem.optString("visibility", "")
                    // if (visibility == "PAST_HIDDEN") {
                    //     Log.d(TAG, "parseTasksJson: Skipping task instance with PAST_HIDDEN visibility")
                    //     continue
                    // }

                    // Get task_recurrence_id (links to recurrence's external_reference_task_id)
                    val taskRecurrenceId = taskItem.optString("id", "") // taskItem.optString("task_recurrence_id", "")
                    if (taskRecurrenceId.isEmpty()) {
                        continue
                    }

                    // Get scheduled_time[0].start
                    val scheduledTimeArray = taskItem.optJSONArray("scheduled_time")
                    if (scheduledTimeArray == null || scheduledTimeArray.length() == 0) {
                        Log.d(TAG, "parseTasksJson: Task instance $taskRecurrenceId has no scheduled_time")
                        continue
                    }

                    val scheduledTimeObj = scheduledTimeArray.getJSONObject(0)
                    val startTimeStr = scheduledTimeObj.optString("start", "")
                    if (startTimeStr.isEmpty()) {
                        continue
                    }

                    val startTime = parseIso8601Timestamp(startTimeStr)
                    if (startTime == null) {
                        Log.w(TAG, "parseTasksJson: Failed to parse scheduled start time: $startTimeStr")
                        continue
                    }

                    // Update recurrence map entry if it exists
                    recurrenceMap[taskRecurrenceId]?.let { existing ->
                        recurrenceMap[taskRecurrenceId] = existing.copy(firstInstanceDate = startTime)
                        taskItemsUpdated++
                        Log.d(TAG, "parseTasksJson: Updated $taskRecurrenceId -> reminderTime=$startTime")
                    } ?: run {
                        // No recurrence info - skip (could be one-off task not linked to a recurrence)
                        Log.d(TAG, "parseTasksJson: Task $taskRecurrenceId has scheduled time but no recurrence definition (skipping)")
                    }
                }
            }

            Log.d(TAG, "parseTasksJson: Processed $taskItemsProcessed task instances, updated $taskItemsUpdated recurrence entries")
            Log.d(TAG, "parseTasksJson: Final recurrence map has ${recurrenceMap.size} entries")

        } catch (e: Exception) {
            Log.e(TAG, "parseTasksJson: Exception parsing Tasks.json", e)
            // Return empty map on any error
        }
        return recurrenceMap
    }

    /**
     * Detect format from first bytes of file.
     * Returns "zip", "json", "html", or "unknown"
     */
    fun detectFormat(inputStream: InputStream): String {
        Log.d(TAG, "detectFormat: Starting format detection")
        // Ensure the stream supports mark; if not, wrap in BufferedInputStream
        val stream = if (inputStream.markSupported()) inputStream else BufferedInputStream(inputStream)
        stream.mark(100)
        val firstBytes = ByteArray(100)
        val bytesRead = stream.read(firstBytes)
        stream.reset()

        Log.d(TAG, "detectFormat: Read $bytesRead bytes")
        if (bytesRead >= 4) {
            Log.d(TAG, "detectFormat: First 4 bytes: ${firstBytes[0].toInt() and 0xFF}, ${firstBytes[1].toInt() and 0xFF}, ${firstBytes[2].toInt() and 0xFF}, ${firstBytes[3].toInt() and 0xFF}")
        }

        // Check for ZIP magic bytes: PK\x03\x04
        if (bytesRead >= 4 && firstBytes[0].toInt() == 0x50 && firstBytes[1].toInt() == 0x4B &&
            ((firstBytes[2] == 0x03.toByte()) && (firstBytes[3] == 0x04.toByte()))) {
            Log.d(TAG, "detectFormat: ZIP magic bytes detected")
            return "zip"
        }

        // Convert bytes to string for text format detection
        val textStart = String(firstBytes, 0, bytesRead, Charsets.UTF_8).trim()
        Log.d(TAG, "detectFormat: Text start preview: ${textStart.take(50)}")

        return when {
            textStart.startsWith("{") -> {
                Log.d(TAG, "detectFormat: JSON detected")
                "json"
            }
            textStart.startsWith("<") && textStart.lowercase().contains("html") -> {
                Log.d(TAG, "detectFormat: HTML detected (contains 'html')")
                "html"
            }
            textStart.startsWith("<") -> {
                Log.d(TAG, "detectFormat: HTML detected (starts with <)")
                "html"
            }
            else -> {
                Log.w(TAG, "detectFormat: Unknown format")
                "unknown"
            }
        }
    }

    /**
     * Parse ZIP file containing JSON/HTML exports from Google Takeout.
     * Extracts all JSON/HTML files and parses them, grouping by base filename.
     * For each note (identified by base name), prioritizes JSON over HTML.
     * Additionally, processes Takeout/Tasks/Tasks.json to resolve recurrence schedules
     * linked via note tasks field.
     */
    private fun parseZip(inputStream: InputStream): List<Note> {
        val notes = mutableListOf<Note>()
        try {
            Log.d(TAG, "parseZip: Starting ZIP parsing")
            // First pass: collect all entries and group by base name (filename without extension)
            val jsonEntries = mutableMapOf<String, ByteArray>() // baseName -> file data
            val htmlEntries = mutableMapOf<String, ByteArray>() // baseName -> file data
            var tasksJsonData: ByteArray? = null
            var entryCount = 0

            ZipInputStream(inputStream).use { zipInputStream ->
                var entry: ZipEntry? = zipInputStream.nextEntry
                while (entry != null) {
                    entryCount++
                    if (!entry.isDirectory) {
                        val entryName = entry.name
                        val baseName = getBaseName(entryName)

                        Log.d(TAG, "parseZip: Processing entry: $entryName, base: $baseName")

                        // Check for Tasks.json
                        if (entryName.endsWith("Tasks/Tasks.json", ignoreCase = true)) {
                            Log.d(TAG, "parseZip: Found Tasks.json")
                            tasksJsonData = zipInputStream.readBytes()
                            Log.d(TAG, "parseZip: Read ${tasksJsonData?.size} bytes from Tasks.json")
                        } else when {
                            !entryName.lowercase().startsWith("takeout/keep/") -> {
                                // Ignore other directories, but must consume bytes to move to next entry
                                val skippedSize = zipInputStream.readBytes().size
                                Log.d(TAG, "parseZip: Skipped non-Keep entry: $entryName ($skippedSize bytes)")
                            }
                            entryName.endsWith(".json", ignoreCase = true) -> {
                                jsonEntries[baseName] = zipInputStream.readBytes()
                                Log.d(TAG, "parseZip: Stored JSON entry: $baseName (${jsonEntries[baseName]?.size} bytes)")
                            }
                            entryName.endsWith(".html", ignoreCase = true) || entryName.endsWith(".htm", ignoreCase = true) -> {
                                // Only store HTML if we don't already have JSON for this base name
                                if (!jsonEntries.containsKey(baseName)) {
                                    htmlEntries[baseName] = zipInputStream.readBytes()
                                    Log.d(TAG, "parseZip: Stored HTML entry: $baseName (${htmlEntries[baseName]?.size} bytes)")
                                } else {
                                    // JSON exists for this note, skip HTML but must consume bytes
                                    val skippedSize = zipInputStream.readBytes().size
                                    Log.d(TAG, "parseZip: Skipped HTML (JSON exists for same base): $baseName ($skippedSize bytes)")
                                }
                            }
                            else -> {
                                // Ignore other file types, but must consume bytes to move to next entry
                                val skippedSize = zipInputStream.readBytes().size
                                Log.d(TAG, "parseZip: Skipped unknown file type: $entryName ($skippedSize bytes)")
                            }
                        }
                    }
                    zipInputStream.closeEntry()
                    entry = zipInputStream.nextEntry
                }
            }

            Log.d(TAG, "parseZip: ZIP processed: $entryCount total entries, ${jsonEntries.size} JSON files, ${htmlEntries.size} HTML files")
            if (tasksJsonData != null) {
                Log.d(TAG, "parseZip: Tasks.json is present")
            } else {
                Log.w(TAG, "parseZip: Tasks.json NOT found!")
            }

            // Build recurrence map from Tasks.json if present
            Log.d(TAG, "parseZip: Building recurrence map from Tasks.json")
            val recurrenceMap = tasksJsonData?.let { parseTasksJson(it) } ?: emptyMap()
            Log.d(TAG, "parseZip: Recurrence map size: ${recurrenceMap.size}")
            recurrenceMap.keys.forEach { key ->
                Log.d(TAG, "parseZip: Recurrence map key: $key")
            }

            // Filter out HTML entries that have corresponding JSON (JSON takes priority)
            val htmlToParse = htmlEntries.filterKeys { !jsonEntries.containsKey(it) }
            Log.d(TAG, "parseZip: After filtering, will parse ${jsonEntries.size} JSON entries and ${htmlToParse.size} HTML entries")

            // Second pass: parse Keep JSON entries with task ID extraction
            Log.d(TAG, "parseZip: Parsing JSON entries with task ID extraction")
            val parsedNotes = mutableListOf<Pair<Note, String?>>()
            for ((baseName, data) in jsonEntries) {
                Log.d(TAG, "parseZip: Parsing JSON for base: $baseName, size: ${data.size} bytes")
                val notePairs = parseKeepJsonWithTaskId(data)
                Log.d(TAG, "parseZip: Extracted ${notePairs.size} note(s) from $baseName")
                parsedNotes.addAll(notePairs)
            }

            Log.d(TAG, "parseZip: Total parsed note pairs: ${parsedNotes.size}")

            // Apply recurrence resolution from Tasks.json to notes that have task IDs
            Log.d(TAG, "parseZip: Applying recurrence resolution")
            for ((note, rawTaskId) in parsedNotes) {
                Log.d(TAG, "parseZip: Processing note: title='${note.title}', rawTaskId=$rawTaskId")
                val finalNote = if (rawTaskId != null) {
                    val encodedTaskId = Base64.getEncoder().withoutPadding().encodeToString(rawTaskId.toByteArray(Charsets.UTF_8))
                    Log.d(TAG, "parseZip: Encoded task ID: '$rawTaskId' -> '$encodedTaskId'")
                    recurrenceMap[encodedTaskId]?.let { schedule ->
                        Log.d(TAG, "parseZip: FOUND recurrence match! Schedule: firstInstanceDate=${schedule.firstInstanceDate}, interval=${schedule.intervalMultiplier}, unit=${schedule.intervalUnit}")
                        note.copy(
                            reminderTime = schedule.firstInstanceDate,
                            reminderRecurrenceInterval = schedule.intervalMultiplier,
                            reminderRecurrenceUnit = schedule.intervalUnit
                        )
                    } ?: run {
                        Log.d(TAG, "parseZip: NO recurrence match for encoded ID: $encodedTaskId")
                        note
                    }
                } else {
                    Log.d(TAG, "parseZip: Note has no task ID")
                    note
                }
                notes.add(finalNote)
            }

            Log.d(TAG, "parseZip: After recurrence resolution, have ${notes.size} notes")

            // Then parse HTML entries that don't have corresponding JSON
            Log.d(TAG, "parseZip: Parsing HTML entries")
            for ((baseName, data) in htmlToParse) {
                Log.d(TAG, "parseZip: Parsing HTML for base: $baseName")
                val htmlNotes = parseHtml(data.inputStream())
                Log.d(TAG, "parseZip: HTML parsing yielded ${htmlNotes.size} notes")
                notes.addAll(htmlNotes)
            }

            Log.d(TAG, "parseZip: Total notes after all parsing: ${notes.size}")
            // Ensure output appears in test logs
            println("NoteImportParser: TOTAL_NOTES=${notes.size}")
            if (notes.isNotEmpty()) {
                notes.take(5).forEach { note ->
                    println("NoteImportParser:   - '${note.title}' contentLen=${note.content.length} reminder=${note.reminderTime != null}")
                }
            }

        } catch (e: Exception) {
            Log.e(TAG, "parseZip: Exception during parsing", e)
            return emptyList()
        }
        return notes
    }

    /**
     * Extract base filename without extension from a path.
     * e.g., "Takeout/Keep/2025-04-28T17_40_43.772-04_00.html" -> "Takeout/Keep/2025-04-28T17_40_43.772-04_00"
     */
    private fun getBaseName(path: String): String {
        val lastDot = path.lastIndexOf('.')
        return if (lastDot != -1) {
            path.substring(0, lastDot)
        } else {
            path
        }
    }

    /**
     * Smart parse - auto-detects format and parses accordingly.
     */
    suspend fun parse(inputStream: InputStream): List<Note> {
        Log.d(TAG, "parse: Starting parse")
        // Buffer the stream to support mark/reset and efficient reading
        val buffered = inputStream.buffered()
        val format = detectFormat(buffered)
        Log.d(TAG, "parse: Detected format: $format")
        return when (format) {
            "zip" -> {
                Log.d(TAG, "parse: Calling parseZip")
                val notes = parseZip(buffered)
                Log.d(TAG, "parse: parseZip returned ${notes.size} notes")
                notes
            }
            "json" -> {
                Log.d(TAG, "parse: Calling parseJson")
                val notes = parseJson(buffered)
                Log.d(TAG, "parse: parseJson returned ${notes.size} notes")
                notes
            }
            "html" -> {
                Log.d(TAG, "parse: Calling parseHtml")
                val notes = parseHtml(buffered)
                Log.d(TAG, "parse: parseHtml returned ${notes.size} notes")
                notes
            }
            else -> {
                Log.w(TAG, "parse: Unknown format detected")
                emptyList()
            }
        }
    }
}
