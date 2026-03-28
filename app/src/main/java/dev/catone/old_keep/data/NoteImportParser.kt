package dev.catone.old_keep.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * Parser for Google Keep Takeout exports (JSON and HTML formats).
 * Supports importing notes from Keep's Takeout format.
 */
class NoteImportParser {

    /**
     * Parse JSON format from Google Keep Takeout.
     * Returns list of parsed notes or empty list if parsing fails.
     */
    suspend fun parseJson(inputStream: InputStream): List<Note> = suspendCoroutine { cont ->
        try {
            val jsonString = inputStream.bufferedReader().use { it.readText() }
            val jsonObject = JSONObject(jsonString)
            val notesList = parseJsonNotes(jsonObject)
            cont.resume(notesList)
        } catch (e: Exception) {
            cont.resume(emptyList())
        }
    }

    /**
     * Parse HTML format from Google Keep Takeout.
     * Returns list of parsed notes or empty list if parsing fails.
     */
    suspend fun parseHtml(inputStream: InputStream): List<Note> = suspendCoroutine { cont ->
        try {
            val htmlString = inputStream.bufferedReader().use { it.readText() }
            val document = Jsoup.parse(htmlString)
            val notesList = parseHtmlNotes(document)
            cont.resume(notesList)
        } catch (e: Exception) {
            cont.resume(emptyList())
        }
    }

    /**
     * Parse JSON notes from Keep's format.
     * Each note has: title, text (content), createdTimestampUsec, updatedTimestampUsec
     */
    private fun parseJsonNotes(jsonObject: JSONObject): List<Note> {
        val notes = mutableListOf<Note>()
        val notesJsonArray = jsonObject.optJSONArray("notes") ?: return emptyList()

        for (i in 0 until notesJsonArray.length()) {
            val noteObj = notesJsonArray.getJSONObject(i)
            val title = noteObj.optString("title", "")
            val content = noteObj.optString("text", "")

            // Skip if both title and content are empty
            if (title.isBlank() && content.isBlank()) {
                continue
            }

            // Parse timestamps (microseconds since epoch)
            val createdAtUsec = noteObj.optLong("createdTimestampUsec", 0)
            val updatedAtUsec = noteObj.optLong("updatedTimestampUsec", System.currentTimeMillis() * 1000)

            // Convert microseconds to milliseconds
            val createdAt = if (createdAtUsec > 0) createdAtUsec / 1000 else System.currentTimeMillis()
            val updatedAt = if (updatedAtUsec > 0) updatedAtUsec / 1000 else System.currentTimeMillis()

            // Parse reminder if present
            val reminderTime = parseReminderTimestamp(noteObj)

            notes.add(
                Note(
                    id = UUID.randomUUID().toString(),
                    title = title.trim(),
                    content = content.trim(),
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    reminderTime = reminderTime,
                    reminderRecurring = null,
                    color = null,
                    archived = false
                )
            )
        }

        return notes
    }

    /**
     * Parse reminder timestamp from Keep's JSON format.
     * Format: "2024-01-15T10:30:00.000Z" or similar ISO 8601
     */
    private fun parseReminderTimestamp(noteObj: JSONObject): Long? {
        val reminderObj = noteObj.optJSONObject("reminder") ?: return null
        val timestampStr = reminderObj.optString("trigger_time") ?: return null

        return try {
            // Parse ISO 8601 timestamp
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.getDefault())
            format.parse(timestampStr)?.time
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Parse HTML notes from Keep's format.
     * HTML structure: <div class="note"> with <h1>title</h1> and <p>content</p>
     */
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
                    reminderRecurring = null,
                    color = null,
                    archived = false
                )
            )
        }

        return notes
    }

    /**
     * Detect format from first bytes of file.
     * Returns "json", "html", or "unknown"
     */
    fun detectFormat(inputStream: InputStream): String {
        val buffer = inputStream.buffered()
        buffer.mark(100)
        val firstBytes = buffer.reader().use { it.readText().take(100).trim() }
        buffer.reset()

        return when {
            firstBytes.startsWith("{") -> "json"
            firstBytes.startsWith("<") && firstBytes.lowercase().contains("html") -> "html"
            firstBytes.startsWith("<") -> "html"
            else -> "unknown"
        }
    }

    /**
     * Smart parse - auto-detects format and parses accordingly.
     */
    suspend fun parse(inputStream: InputStream): List<Note> {
        val format = detectFormat(inputStream)
        return when (format) {
            "json" -> parseJson(inputStream)
            "html" -> parseHtml(inputStream)
            else -> emptyList()
        }
    }
}
