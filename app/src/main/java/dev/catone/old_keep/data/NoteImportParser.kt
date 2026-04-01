package dev.catone.old_keep.data

import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.*
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Parser for Google Keep Takeout exports (JSON and HTML formats). Supports importing notes from
 * Keep's Takeout format.
 */
class NoteImportParser {
    companion object {
        private const val TAG = "NoteImportParser"

        // Buffer size for reading streams (8KB) - must be Int for ByteArray
        // Reusing NoteValidator.BUFFER_SIZE which is also 8192
        const val BUFFER_SIZE = NoteValidator.BUFFER_SIZE
    }

    // Data class for recurrence schedule from Tasks.json
    private data class RecurrenceSchedule(
        val firstInstanceDate: Long,
        val intervalMultiplier: Int,
        val intervalUnit: String, // "day", "week", "month"
    )

    /**
     * Parse JSON format from Google Keep Takeout. Returns list of parsed notes or empty list if
     * parsing fails.
     */
    fun parseJson(inputStream: InputStream): List<Note> {
        val jsonString = inputStream.bufferedReader().use { it.readText() }
        val jsonObject = JSONObject(jsonString)
        return parseJsonNotes(jsonObject).filter { isNoteValid(it) }
    }

    /**
     * Parse HTML format from Google Keep Takeout. Returns list of parsed notes or empty list if
     * parsing fails.
     */
    fun parseHtml(inputStream: InputStream, baseName: String? = null): List<Note> =
        try {
            val htmlString = inputStream.bufferedReader().use { it.readText() }
            val document = Jsoup.parse(htmlString)
            parseHtmlNotes(document, baseName).filter { isNoteValid(it) }
        } catch (e: Exception) {
            Log.w(
                TAG,
                "Failed to parse HTML input${if (baseName != null) " for baseName: $baseName" else ""}",
                e,
            )
            emptyList()
        }

    /**
     * Parse JSON notes from Keep's format. Each note has: title, text (content),
     * createdTimestampUsec, updatedTimestampUsec
     */
    private fun parseJsonNotes(jsonObject: JSONObject): List<Note> {
        val notes = mutableListOf<Note>()
        val notesJsonArray =
            try {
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
            val content =
                when {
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
            val updatedAtUsec =
                noteObj.optLong("userEditedTimestampUsec", System.currentTimeMillis() * 1000)

            // Convert microseconds to milliseconds
            val createdAt =
                if (createdAtUsec > 0) createdAtUsec / 1000 else System.currentTimeMillis()
            val updatedAt =
                if (updatedAtUsec > 0) updatedAtUsec / 1000 else System.currentTimeMillis()

            // Parse reminder if present (including recurrence)
            val (reminderTime, recurrenceInterval, recurrenceUnit) = parseReminder(noteObj)

            // Parse color if present (e.g., "DEFAULT", "RED", "BLUE", etc.)
            val color = noteObj.optString("color", "").takeIf { it.isNotEmpty() && it != "DEFAULT" }

            // Parse archived status
            val archived = noteObj.optBoolean("isArchived", false)

            // Generate stable ID: prefer rawTaskId, else createdAtUsec, else random UUID
            val noteId =
                if (createdAtUsec > 0) {
                    "keep_" + createdAtUsec.toString()
                } else {
                    UUID.randomUUID().toString()
                }

            notes.add(
                Note(
                    id = noteId,
                    title = title.trim(),
                    content = content.trim(),
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    reminderTime = reminderTime,
                    reminderRecurrenceInterval = recurrenceInterval,
                    reminderRecurrenceUnit = recurrenceUnit,
                    color = color,
                    archived = archived,
                )
            )
        }

        return notes
    }

    /**
     * Parse reminder from Keep's JSON format, including recurrence. Returns Triple of (timestamp,
     * recurrenceInterval, recurrenceUnit)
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
     * Parse ISO 8601 timestamp string to milliseconds since epoch. Supports formats with/without
     * milliseconds, always assumes UTC.
     */
    private fun parseIso8601Timestamp(timestampStr: String): Long? {
        val patterns = listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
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
     * Parse recurrence string from Keep (iCalendar RRULE format). Supports:
     * RRULE:FREQ=DAILY;INTERVAL=N, RRULE:FREQ=WEEKLY;INTERVAL=N, RRULE:FREQ=MONTHLY;INTERVAL=N
     * Returns Pair of (interval, unit)
     */
    private fun parseRecurrence(recurrence: String): Pair<Int?, String?> {
        try {
            // Extract the rule part after "RRULE:" if present
            val rrule =
                if (recurrence.startsWith("RRULE:")) {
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
            val unit =
                when (frequency) {
                    "DAILY" -> "day"
                    "WEEKLY" -> "week"
                    "MONTHLY" -> "month"
                    else -> return Pair(null, null) // Unsupported frequency
                }

            // Default interval is 1 if not specified
            val finalInterval = interval ?: 1

            return Pair(finalInterval, unit)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse recurrence string: $recurrence", e)
            return Pair(null, null)
        }
    }

    /**
     * Parse listContent from Keep's JSON format. Each item has "text" (the plain text), "textHtml"
     * (HTML version), and "isChecked" (checkbox state). Creates a markdown-style list using only
     * the "text" fields.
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
     * Parse HTML notes from Keep's format. HTML structure: <div class="note"> with <h1>title</h1>
     * and <p>content</p>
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
            val notesJsonArray =
                if (jsonObject.has("notes")) {
                    jsonObject.getJSONArray("notes")
                } else {
                    // Single note object: wrap it in an array
                    val arr = JSONArray()
                    arr.put(jsonObject)
                    arr
                }

            for (i in 0 until notesJsonArray.length()) {
                val noteObj = notesJsonArray.getJSONObject(i)

                // Extract raw task ID if present (from tasks[0].id)
                var rawTaskId: String? = null
                val tasksArray = noteObj.optJSONArray("tasks")
                if (tasksArray != null && tasksArray.length() > 0) {
                    val taskObj = tasksArray.getJSONObject(0)
                    rawTaskId = if (taskObj.has("id")) taskObj.getString("id") else null
                }

                // Parse note fields (same as original parseJsonNotes logic)
                val title = noteObj.optString("title", "")

                // Parse content: prioritize listContent, fall back to textContent/text
                val content =
                    when {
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
                val updatedAtUsec =
                    noteObj.optLong("userEditedTimestampUsec", System.currentTimeMillis() * 1000)

                // Convert microseconds to milliseconds
                val createdAt =
                    if (createdAtUsec > 0) createdAtUsec / 1000 else System.currentTimeMillis()
                val updatedAt =
                    if (updatedAtUsec > 0) updatedAtUsec / 1000 else System.currentTimeMillis()

                // Parse reminder if present (including recurrence)
                val (reminderTime, recurrenceInterval, recurrenceUnit) = parseReminder(noteObj)

                // Parse color if present (e.g., "DEFAULT", "RED", "BLUE", etc.)
                val color =
                    noteObj.optString("color", "").takeIf { it.isNotEmpty() && it != "DEFAULT" }

                // Parse archived status
                val archived = noteObj.optBoolean("isArchived", false)

                // Generate stable ID: prefer rawTaskId, else createdAtUsec, else random UUID
                val noteId =
                    if (createdAtUsec > 0) {
                        "keep_" + createdAtUsec.toString()
                    } else {
                        UUID.randomUUID().toString()
                    }

                val note =
                    Note(
                        id = noteId,
                        title = title.trim(),
                        content = content.trim(),
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        reminderTime = reminderTime,
                        reminderRecurrenceInterval = recurrenceInterval,
                        reminderRecurrenceUnit = recurrenceUnit,
                        color = color,
                        archived = archived,
                    )
                notes.add(Pair(note, rawTaskId))
            }
        } catch (e: Exception) {
            Log.e(TAG, "parseKeepJsonWithTaskId: Exception parsing Keep JSON", e)
            // Return partial list or empty on error
        }
        return notes
    }

    private fun parseHtmlNotes(document: Document, baseName: String? = null): List<Note> {
        val notes = mutableListOf<Note>()

        // Look for note containers
        val noteElements = document.select("div.note, div.content")

        for (noteEl in noteElements) {
            val title = noteEl.select("h1, .title").first()?.text() ?: ""
            val content = noteEl.select("p, .text, .content").first()?.text() ?: ""

            if (title.isBlank() && content.isBlank()) {
                continue
            }

            // Generate stable ID if baseName is available, else random
            val id = baseName?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()

            notes.add(
                Note(
                    id = id,
                    title = title.trim(),
                    content = content.trim(),
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis(),
                    reminderTime = null,
                    color = null,
                    archived = false,
                )
            )
        }

        return notes
    }

    /**
     * Parse the Tasks.json from Google Takeout and build a map of recurrence schedules. Key:
     * external_reference_task_id (string) Value: RecurrenceSchedule (with actual reminder time from
     * task items)
     *
     * The actual reminder date for a recurring task instance is found in the items[].items[] array,
     * not in the recurrence's schedule.first_instance_date.
     *
     * Steps:
     * 1. Build recurrence map from recurrences (interval info)
     * 2. Process items[].items[] to get actual scheduled_time.start for each task instance
     * 3. Update recurrenceMap's firstInstanceDate with the actual scheduled time (skip items with
     *    visibility = "PAST_HIDDEN")
     */
    private fun parseTasksJson(data: ByteArray): Map<String, RecurrenceSchedule> {
        val recurrenceMap = mutableMapOf<String, RecurrenceSchedule>()
        try {
            val jsonString = String(data, Charsets.UTF_8)
            val jsonObject = JSONObject(jsonString)
            val items = jsonObject.optJSONArray("items") ?: return emptyMap()

            // Step 1: Build initial recurrence map from recurrence definitions
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val recurrences = item.optJSONArray("recurrences") ?: continue

                for (j in 0 until recurrences.length()) {
                    val recurrence = recurrences.getJSONObject(j)
                    val externalId =
                        if (recurrence.has("external_reference_task_id"))
                            recurrence.getString("external_reference_task_id")
                        else continue
                    val scheduleObj = recurrence.optJSONObject("schedule") ?: continue

                    // Parse interval info from schedule
                    val intervalObj = scheduleObj.optJSONObject("interval") ?: continue
                    val unit =
                        when {
                            intervalObj.has("daily") -> "day"
                            intervalObj.has("weekly") -> "week"
                            intervalObj.has("monthly") -> "month"
                            else -> null
                        } ?: continue

                    val intervalMultiplier = intervalObj.optInt("interval_multiplier", 1)

                    // Parse first_instance_date from recurrence schedule as initial value (may be
                    // overwritten later)
                    val firstInstanceDateStr = scheduleObj.optString("first_instance_date", "")
                    val firstInstanceDate =
                        if (firstInstanceDateStr.isNotEmpty()) {
                            parseIso8601Timestamp(firstInstanceDateStr) ?: 0L
                        } else {
                            0L
                        }

                    recurrenceMap[externalId] =
                        RecurrenceSchedule(
                            firstInstanceDate = firstInstanceDate,
                            intervalMultiplier = intervalMultiplier,
                            intervalUnit = unit,
                        )
                }
            }

            // Step 2: Process items[].items[] to get actual reminder dates
            var taskItemsProcessed = 0
            var taskItemsUpdated = 0
            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val taskItems = item.optJSONArray("items") ?: continue

                for (j in 0 until taskItems.length()) {
                    taskItemsProcessed++
                    val taskItem = taskItems.getJSONObject(j)

                    // Get id (same as recurrence's external_reference_task_id)
                    val taskRecurrenceId = taskItem.optString("id", "")
                    if (taskRecurrenceId.isEmpty()) {
                        continue
                    }

                    // Get scheduled_time[0].start
                    val scheduledTimeArray = taskItem.optJSONArray("scheduled_time")
                    if (scheduledTimeArray == null || scheduledTimeArray.length() == 0) {
                        continue
                    }

                    val scheduledTimeObj = scheduledTimeArray.getJSONObject(0)
                    val startTimeStr = scheduledTimeObj.optString("start", "")
                    if (startTimeStr.isEmpty()) {
                        continue
                    }

                    val startTime = parseIso8601Timestamp(startTimeStr)
                    if (startTime == null) {
                        Log.w(
                            TAG,
                            "parseTasksJson: Failed to parse scheduled start time: $startTimeStr",
                        )
                        continue
                    }

                    // Update recurrence map entry if it exists
                    recurrenceMap[taskRecurrenceId]?.let { existing ->
                        recurrenceMap[taskRecurrenceId] =
                            existing.copy(firstInstanceDate = startTime)
                        taskItemsUpdated++
                    }
                        ?: run {
                            // No recurrence info - skip (could be one-off task not linked to a
                            // recurrence)
                            Log.d(
                                TAG,
                                "parseTasksJson: Task $taskRecurrenceId has scheduled time but no recurrence definition (skipping)",
                            )
                        }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "parseTasksJson: Exception parsing Tasks.json", e)
            // Return empty map on any error
        }
        return recurrenceMap
    }

    /** Detect format from first bytes of file. Returns "zip", "json", "html", or "unknown" */
    fun detectFormat(inputStream: InputStream): String {
        // Ensure the stream supports mark; if not, wrap in BufferedInputStream
        val stream =
            if (inputStream.markSupported()) inputStream else BufferedInputStream(inputStream)
        stream.mark(100)
        val firstBytes = ByteArray(100)
        val bytesRead = stream.read(firstBytes)
        stream.reset()

        // Check for ZIP magic bytes: PK\x03\x04
        if (
            bytesRead >= 4 &&
                firstBytes[0].toInt() == 0x50 &&
                firstBytes[1].toInt() == 0x4B &&
                ((firstBytes[2] == 0x03.toByte()) && (firstBytes[3] == 0x04.toByte()))
        ) {
            return "zip"
        }

        // Convert bytes to string for text format detection
        val textStart = String(firstBytes, 0, bytesRead, Charsets.UTF_8).trim()

        return when {
            textStart.startsWith("{") -> {
                "json"
            }
            textStart.startsWith("<") && textStart.lowercase().contains("html") -> {
                "html"
            }
            textStart.startsWith("<") -> {
                "html"
            }
            else -> {
                Log.w(TAG, "detectFormat: Unknown format")
                "unknown"
            }
        }
    }

    /**
     * Parse ZIP file containing JSON/HTML exports from Google Takeout. Extracts all JSON/HTML files
     * and parses them, grouping by base filename. For each note (identified by base name),
     * prioritizes JSON over HTML. Additionally, processes Takeout/Tasks/Tasks.json to resolve
     * recurrence schedules linked via note tasks field.
     *
     * @throws IOException if the backup exceeds size limits or contains suspiciously large entries
     */
    private fun parseZip(inputStream: InputStream): List<Note> {
        val notes = mutableListOf<Note>()
        try {
            // Track total uncompressed size for security
            var totalUncompressedSize = 0L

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

                        // Check entry size if available (uncompressed size)
                        val entrySize = entry.size
                        if (entrySize > 0 && entrySize > NoteValidator.MAX_ENTRY_SIZE_BYTES) {
                            Log.w(
                                TAG,
                                "Skipping entry ${entry.name}: too large (${entrySize} bytes)",
                            )
                            // Must still consume bytes to move to next entry
                            consumeStreamSafely(zipInputStream, NoteValidator.MAX_ENTRY_SIZE_BYTES)
                            zipInputStream.closeEntry()
                            entry = zipInputStream.nextEntry
                            continue
                        }

                        // Check total size before adding
                        if (
                            totalUncompressedSize +
                                (entrySize.takeIf { it > 0 } ?: BUFFER_SIZE.toLong()) >
                                NoteValidator.MAX_BACKUP_SIZE_BYTES
                        ) {
                            Log.w(TAG, "Backup exceeds total size limit at entry ${entry.name}")
                            throw IOException(
                                "Backup file too large (exceeds ${NoteValidator.MAX_BACKUP_SIZE_BYTES / (1024 * 1024)}MB)"
                            )
                        }

                        // Check for Tasks.json
                        if (entryName.endsWith("Tasks/Tasks.json", ignoreCase = true)) {
                            tasksJsonData =
                                readEntryWithLimit(
                                    zipInputStream,
                                    NoteValidator.MAX_ENTRY_SIZE_BYTES,
                                )
                            totalUncompressedSize += tasksJsonData?.size ?: 0
                        } else {
                            when {
                                !entryName.lowercase().startsWith("takeout/keep/") -> {
                                    // Ignore other directories, but must consume bytes to move to
                                    // next entry
                                    totalUncompressedSize +=
                                        consumeStreamSafely(
                                            zipInputStream,
                                            NoteValidator.MAX_ENTRY_SIZE_BYTES,
                                        )
                                }
                                entryName.endsWith(".json", ignoreCase = true) -> {
                                    val data =
                                        readEntryWithLimit(
                                            zipInputStream,
                                            NoteValidator.MAX_ENTRY_SIZE_BYTES,
                                        )
                                    totalUncompressedSize += data.size
                                    jsonEntries[baseName] = data
                                }
                                entryName.endsWith(".html", ignoreCase = true) ||
                                    entryName.endsWith(".htm", ignoreCase = true) -> {
                                    // Only store HTML if we don't already have JSON for this base
                                    // name
                                    if (!jsonEntries.containsKey(baseName)) {
                                        val data =
                                            readEntryWithLimit(
                                                zipInputStream,
                                                NoteValidator.MAX_ENTRY_SIZE_BYTES,
                                            )
                                        totalUncompressedSize += data.size
                                        htmlEntries[baseName] = data
                                    } else {
                                        // JSON exists for this note, skip HTML but must consume
                                        // bytes
                                        totalUncompressedSize +=
                                            consumeStreamSafely(
                                                zipInputStream,
                                                NoteValidator.MAX_ENTRY_SIZE_BYTES,
                                            )
                                    }
                                }
                                else -> {
                                    // Ignore other file types, but must consume bytes to move to
                                    // next entry
                                    totalUncompressedSize +=
                                        consumeStreamSafely(
                                            zipInputStream,
                                            NoteValidator.MAX_ENTRY_SIZE_BYTES,
                                        )
                                }
                            }
                        }
                    }
                    zipInputStream.closeEntry()
                    entry = zipInputStream.nextEntry
                }
            }

            if (tasksJsonData == null) {
                Log.w(TAG, "parseZip: Tasks.json NOT found!")
            }

            // Build recurrence map from Tasks.json if present
            val recurrenceMap = tasksJsonData?.let { parseTasksJson(it) } ?: emptyMap()

            // Filter out HTML entries that have corresponding JSON (JSON takes priority)
            val htmlToParse = htmlEntries.filterKeys { !jsonEntries.containsKey(it) }

            // Second pass: parse Keep JSON entries with task ID extraction
            val parsedNotes = mutableListOf<Pair<Note, String?>>()
            for ((_, data) in jsonEntries) {
                val notePairs = parseKeepJsonWithTaskId(data)
                parsedNotes.addAll(notePairs)
            }

            // Apply recurrence resolution from Tasks.json to notes that have task IDs
            for ((note, rawTaskId) in parsedNotes) {
                val finalNote =
                    if (rawTaskId != null) {
                        val encodedTaskId =
                            Base64.getEncoder()
                                .withoutPadding()
                                .encodeToString(rawTaskId.toByteArray(Charsets.UTF_8))
                        recurrenceMap[encodedTaskId]?.let { schedule ->
                            note.copy(
                                reminderTime = schedule.firstInstanceDate,
                                reminderRecurrenceInterval = schedule.intervalMultiplier,
                                reminderRecurrenceUnit = schedule.intervalUnit,
                            )
                        } ?: run { note }
                    } else {
                        note
                    }
                notes.add(finalNote)
            }

            // Then parse HTML entries that don't have corresponding JSON
            for ((baseName, data) in htmlToParse) {
                val htmlNotes = parseHtml(data.inputStream(), baseName = baseName)
                notes.addAll(htmlNotes)
            }
        } catch (e: IOException) {
            // Re-throw size limit violations
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "parseZip: Exception during parsing", e)
            return emptyList()
        }
        return notes.filter { isNoteValid(it) }
    }

    /**
     * Read an entry from the ZIP stream with a size limit. Throws IOException if the entry exceeds
     * the limit. Returns the read bytes.
     */
    @Throws(IOException::class)
    private fun readEntryWithLimit(zipInputStream: ZipInputStream, maxSize: Long): ByteArray {
        val buffer = ByteArray(BUFFER_SIZE)
        val output = ByteArrayOutputStream()
        var totalRead = 0L

        while (true) {
            if (totalRead >= maxSize) {
                throw IOException("Entry exceeds maximum size of ${maxSize / (1024 * 1024)}MB")
            }
            val bytesRead = zipInputStream.read(buffer)
            if (bytesRead == -1) break
            output.write(buffer, 0, bytesRead)
            totalRead += bytesRead
        }

        return output.toByteArray()
    }

    /**
     * Consume and discard bytes from the stream to safely move to the next entry. Returns the
     * number of bytes consumed (capped at maxSize).
     */
    private fun consumeStreamSafely(zipInputStream: ZipInputStream, maxSize: Long): Long {
        val buffer = ByteArray(BUFFER_SIZE)
        var totalConsumed = 0L

        try {
            while (totalConsumed < maxSize) {
                val bytesRead = zipInputStream.read(buffer)
                if (bytesRead == -1) break
                totalConsumed += bytesRead
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error while consuming stream (ignoring)", e)
        }

        return totalConsumed
    }

    /**
     * Extract base filename without extension from a path. e.g.,
     * "Takeout/Keep/2025-04-28T17_40_43.772-04_00.html" ->
     * "Takeout/Keep/2025-04-28T17_40_43.772-04_00"
     */
    private fun getBaseName(path: String): String {
        val lastDot = path.lastIndexOf('.')
        return if (lastDot != -1) {
            path.substring(0, lastDot)
        } else {
            path
        }
    }

    /** Validate a note's data against security constraints. Returns true if the note is valid. */
    private fun isNoteValid(note: Note): Boolean {
        return NoteValidator.isNoteValid(note)
    }

    /** Smart parse - auto-detects format and parses accordingly. */
    suspend fun parse(inputStream: InputStream): List<Note> {
        // Buffer the stream to support mark/reset and efficient reading
        val buffered = inputStream.buffered()
        val format = detectFormat(buffered)
        return when (format) {
            "zip" -> {
                val notes = parseZip(buffered)
                notes
            }
            "json" -> {
                val notes = parseJson(buffered)
                notes
            }
            "html" -> {
                val notes = parseHtml(buffered)
                notes
            }
            else -> {
                Log.w(TAG, "parse: Unknown format detected")
                emptyList()
            }
        }
    }
}
