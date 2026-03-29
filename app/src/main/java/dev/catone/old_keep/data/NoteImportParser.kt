package dev.catone.old_keep.data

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
            jsonObject.getJSONArray("notes")
        } catch (e: Exception) {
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
            val notesJsonArray = jsonObject.getJSONArray("notes")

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
            }
        } catch (e: Exception) {
            // Return partial list or empty on error
        }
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
     * Value: RecurrenceSchedule
     */
    private fun parseTasksJson(data: ByteArray): Map<String, RecurrenceSchedule> {
        val recurrenceMap = mutableMapOf<String, RecurrenceSchedule>()
        try {
            val jsonString = String(data, Charsets.UTF_8)
            val jsonObject = JSONObject(jsonString)
            val items = jsonObject.optJSONArray("items") ?: return emptyMap()

            for (i in 0 until items.length()) {
                val item = items.getJSONObject(i)
                val recurrences = item.optJSONArray("recurrences") ?: continue

                for (j in 0 until recurrences.length()) {
                    val recurrence = recurrences.getJSONObject(j)
                    val externalId = if (recurrence.has("external_reference_task_id")) recurrence.getString("external_reference_task_id") else continue
                    val scheduleObj = recurrence.optJSONObject("schedule") ?: continue

                    val firstInstanceDateStr = scheduleObj.optString("first_instance_date", "") ?: continue
                    val firstInstanceDate = parseIso8601Timestamp(firstInstanceDateStr) ?: continue

                    val intervalObj = scheduleObj.optJSONObject("interval") ?: continue
                    // Determine unit: one of "daily", "weekly", "monthly" will be present as a key with empty object
                    val unit = when {
                        intervalObj.has("daily") -> "day"
                        intervalObj.has("weekly") -> "week"
                        intervalObj.has("monthly") -> "month"
                        else -> null
                    } ?: continue

                    val intervalMultiplier = intervalObj.optInt("interval_multiplier", 1)

                    recurrenceMap[externalId] = RecurrenceSchedule(
                        firstInstanceDate = firstInstanceDate,
                        intervalMultiplier = intervalMultiplier,
                        intervalUnit = unit
                    )
                }
            }
        } catch (e: Exception) {
            // Return empty map on any error
        }
        return recurrenceMap
    }

    /**
     * Detect format from first bytes of file.
     * Returns "zip", "json", "html", or "unknown"
     */
    fun detectFormat(inputStream: InputStream): String {
        // Ensure the stream supports mark; if not, wrap in BufferedInputStream
        val stream = if (inputStream.markSupported()) inputStream else BufferedInputStream(inputStream)
        stream.mark(100)
        val firstBytes = ByteArray(100)
        val bytesRead = stream.read(firstBytes)
        stream.reset()

        // Check for ZIP magic bytes: PK\x03\x04
        if (bytesRead >= 4 && firstBytes[0].toInt() == 0x50 && firstBytes[1].toInt() == 0x4B &&
            ((firstBytes[2] == 0x03.toByte()) && (firstBytes[3] == 0x04.toByte()))) {
            return "zip"
        }

        // Convert bytes to string for text format detection
        val textStart = String(firstBytes, 0, bytesRead, Charsets.UTF_8).trim()

        return when {
            textStart.startsWith("{") -> "json"
            textStart.startsWith("<") && textStart.lowercase().contains("html") -> "html"
            textStart.startsWith("<") -> "html"
            else -> "unknown"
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
            // First pass: collect all entries and group by base name (filename without extension)
            val jsonEntries = mutableMapOf<String, ByteArray>() // baseName -> file data
            val htmlEntries = mutableMapOf<String, ByteArray>() // baseName -> file data
            var tasksJsonData: ByteArray? = null

            ZipInputStream(inputStream).use { zipInputStream ->
                var entry: ZipEntry? = zipInputStream.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val entryName = entry.name
                        val baseName = getBaseName(entryName)

                        // Check for Tasks.json
                        if (entryName.endsWith("Tasks/Tasks.json", ignoreCase = true) ||
                            entryName.endsWith("tasks.json", ignoreCase = true)) {
                            tasksJsonData = zipInputStream.readBytes()
                        } else when {
                            entryName.endsWith(".json", ignoreCase = true) -> {
                                jsonEntries[baseName] = zipInputStream.readBytes()
                            }
                            entryName.endsWith(".html", ignoreCase = true) || entryName.endsWith(".htm", ignoreCase = true) -> {
                                // Only store HTML if we don't already have JSON for this base name
                                if (!jsonEntries.containsKey(baseName)) {
                                    htmlEntries[baseName] = zipInputStream.readBytes()
                                } else {
                                    // JSON exists for this note, skip HTML but must consume bytes
                                    zipInputStream.readBytes()
                                }
                            }
                            else -> {
                                // Ignore other file types, but must consume bytes to move to next entry
                                zipInputStream.readBytes()
                            }
                        }
                    }
                    zipInputStream.closeEntry()
                    entry = zipInputStream.nextEntry
                }
            }

            // Build recurrence map from Tasks.json if present
            val recurrenceMap = tasksJsonData?.let { parseTasksJson(it) } ?: emptyMap()

            // Filter out HTML entries that have corresponding JSON (JSON takes priority)
            val htmlToParse = htmlEntries.filterKeys { !jsonEntries.containsKey(it) }

            // Second pass: parse Keep JSON entries with task ID extraction
            val parsedNotes = mutableListOf<Pair<Note, String?>>()
            for ((_, data) in jsonEntries) {
                parsedNotes.addAll(parseKeepJsonWithTaskId(data))
            }

            // Apply recurrence resolution from Tasks.json to notes that have task IDs
            for ((note, rawTaskId) in parsedNotes) {
                val finalNote = if (rawTaskId != null) {
                    val encodedTaskId = Base64.getEncoder().withoutPadding().encodeToString(rawTaskId.toByteArray(Charsets.UTF_8))
                    recurrenceMap[encodedTaskId]?.let { schedule ->
                        note.copy(
                            reminderTime = schedule.firstInstanceDate,
                            reminderRecurrenceInterval = schedule.intervalMultiplier,
                            reminderRecurrenceUnit = schedule.intervalUnit
                        )
                    } ?: note
                } else {
                    note
                }
                notes.add(finalNote)
            }

            // Then parse HTML entries that don't have corresponding JSON
            for ((_, data) in htmlToParse) {
                notes.addAll(parseHtml(data.inputStream()))
            }

        } catch (e: Exception) {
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
        // Buffer the stream to support mark/reset and efficient reading
        val buffered = inputStream.buffered()
        val format = detectFormat(buffered)
        return when (format) {
            "zip" -> parseZip(buffered)
            "json" -> parseJson(buffered)
            "html" -> parseHtml(buffered)
            else -> emptyList()
        }
    }
}
