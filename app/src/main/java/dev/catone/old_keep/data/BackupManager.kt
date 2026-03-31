package dev.catone.old_keep.data

import android.content.Context
import android.net.Uri
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Manages backup and restore operations for notes. Uses JSON format with database version for
 * compatibility.
 */
@Singleton
class BackupManager @Inject constructor(@ApplicationContext private val context: Context) {

    companion object {
        const val BACKUP_FILE_PREFIX = "oldkeep_backup_"
        const val BACKUP_FILE_EXTENSION = ".json"
        const val MIME_TYPE = "application/json"

        // Database version for compatibility checking - must match AppDatabase version
        val DATABASE_VERSION = 3

        // Security: Maximum backup file size (50MB)
        const val MAX_BACKUP_SIZE_BYTES = 50L * 1024L * 1024L // 50MB

        // Validation limits
        const val MAX_TITLE_LENGTH = 10000
        const val MAX_CONTENT_LENGTH = 1000000 // 1MB
        const val MIN_TIMESTAMP_YEAR = 1970
        const val MAX_TIMESTAMP_YEAR = 2100
    }

    /**
     * Backup notes to a file.
     *
     * @param notes All notes to backup
     * @param uri Destination file URI (using SAF)
     * @return Result with success message or error
     */
    suspend fun backupToFile(notes: List<Note>, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val backupJson =
                    JSONObject().apply {
                        put("version", DATABASE_VERSION)
                        put("exportTimestamp", System.currentTimeMillis())
                        val notesArray = JSONArray()
                        notes.forEach { note ->
                            val noteObj =
                                JSONObject().apply {
                                    put("id", note.id)
                                    put("title", note.title)
                                    put("content", note.content)
                                    put("createdAt", note.createdAt)
                                    put("updatedAt", note.updatedAt)
                                    // Handle nullable fields
                                    if (note.reminderTime != null)
                                        put("reminderTime", note.reminderTime)
                                    else put("reminderTime", JSONObject.NULL)
                                    if (note.reminderRecurrenceInterval != null)
                                        put(
                                            "reminderRecurrenceInterval",
                                            note.reminderRecurrenceInterval,
                                        )
                                    else put("reminderRecurrenceInterval", JSONObject.NULL)
                                    if (note.reminderRecurrenceUnit != null)
                                        put("reminderRecurrenceUnit", note.reminderRecurrenceUnit)
                                    else put("reminderRecurrenceUnit", JSONObject.NULL)
                                    if (note.color != null) put("color", note.color)
                                    else put("color", JSONObject.NULL)
                                    put("archived", note.archived)
                                }
                            notesArray.put(noteObj)
                        }
                        put("notes", notesArray)
                    }

                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    outputStream.write(backupJson.toString(2).toByteArray(Charsets.UTF_8))
                    outputStream.flush()
                } ?: throw IOException("Failed to open output stream")

                Result.success("Backup successful: ${getFileName(uri)}")
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Restore notes from a backup file.
     *
     * @param uri Source backup file URI (using SAF)
     * @return Result with list of restored notes or error
     */
    suspend fun restoreFromFile(uri: Uri): Result<List<Note>> =
        withContext(Dispatchers.IO) {
            try {
                // Check file size before processing (if available)
                val inputStream =
                    context.contentResolver.openInputStream(uri)
                        ?: throw IOException("Failed to open input stream")

                // Try to get file size for validation
                try {
                    val cursor = context.contentResolver.query(uri, null, null, null, null)
                    cursor?.use { cur ->
                        val sizeIndex = cur.getColumnIndex("_size")
                        if (sizeIndex >= 0 && cur.moveToFirst()) {
                            val size = cur.getLong(sizeIndex)
                            if (size > MAX_BACKUP_SIZE_BYTES) {
                                return@withContext Result.failure(
                                    IOException(
                                        "Backup file too large. Maximum allowed size is ${MAX_BACKUP_SIZE_BYTES / (1024 * 1024)}MB"
                                    )
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    // If size check fails, continue anyway (it's just a safeguard)
                    Log.w("BackupManager", "Could not check backup file size: ${e.message}")
                }

                inputStream.use { stream ->
                    val jsonString = stream.bufferedReader().use { it.readText() }
                    val rootObj = JSONObject(jsonString)

                    // Validate database version
                    val version = rootObj.optInt("version", -1)
                    if (version != DATABASE_VERSION) {
                        return@withContext Result.failure(
                            IOException(
                                "Incompatible backup version. Expected: $DATABASE_VERSION, Found: $version"
                            )
                        )
                    }

                    val notesArray = rootObj.getJSONArray("notes")
                    val notes = mutableListOf<Note>()
                    val validationErrors = mutableListOf<String>()

                    for (i in 0 until notesArray.length()) {
                        val noteObj = notesArray.getJSONObject(i)
                        val note =
                            Note(
                                id = noteObj.getString("id"),
                                title = noteObj.optString("title", ""),
                                content = noteObj.optString("content", ""),
                                createdAt =
                                    noteObj.optLong("createdAt", System.currentTimeMillis()),
                                updatedAt =
                                    noteObj.optLong("updatedAt", System.currentTimeMillis()),
                                reminderTime =
                                    if (noteObj.isNull("reminderTime")) null
                                    else noteObj.getLong("reminderTime"),
                                reminderRecurrenceInterval =
                                    if (noteObj.isNull("reminderRecurrenceInterval")) null
                                    else noteObj.getInt("reminderRecurrenceInterval"),
                                reminderRecurrenceUnit =
                                    if (noteObj.isNull("reminderRecurrenceUnit")) null
                                    else noteObj.getString("reminderRecurrenceUnit"),
                                color =
                                    if (noteObj.isNull("color")) null
                                    else noteObj.getString("color"),
                                archived = noteObj.optBoolean("archived", false),
                            )

                        // Validate note data
                        val validationError = validateNote(note, i + 1)
                        if (validationError != null) {
                            validationErrors.add(validationError)
                            // Skip this note but continue processing others
                            continue
                        }

                        notes.add(note)
                    }

                    // Return warnings if some notes were skipped due to validation
                    if (validationErrors.isNotEmpty()) {
                        val warningMessage = validationErrors.joinToString("; ")
                        Log.w("BackupManager", "Validation warnings: $warningMessage")
                        // We could consider returning a partial success with warnings
                        // For now, still succeed but filtered notes
                    }

                    Result.success(notes)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** Helper to extract filename from URI. */
    private fun getFileName(uri: Uri): String {
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex("_display_name")
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    cursor.getString(nameIndex) ?: uri.lastPathSegment ?: "backup"
                } else {
                    uri.lastPathSegment ?: "backup"
                }
            } ?: uri.lastPathSegment ?: "backup"
        } catch (e: Exception) {
            "backup"
        }
    }

    /** Validate a note's data. Returns null if valid, error message if invalid. */
    private fun validateNote(note: Note, lineNum: Int): String? {
        // Validate title length
        if (note.title.length > MAX_TITLE_LENGTH) {
            return "Note at index $lineNum: title exceeds maximum length of $MAX_TITLE_LENGTH characters"
        }

        // Validate content length
        if (note.content.length > MAX_CONTENT_LENGTH) {
            return "Note at index $lineNum: content exceeds maximum length of $MAX_CONTENT_LENGTH characters"
        }

        // Validate timestamps
        val currentTime = System.currentTimeMillis()
        val oneYearAhead = currentTime + 365L * 24 * 60 * 60 * 1000
        val fiftyYearsAgo = currentTime - 50L * 365 * 24 * 60 * 60 * 1000

        // Check createdAt (allow some reasonable range)
        if (note.createdAt < fiftyYearsAgo || note.createdAt > oneYearAhead) {
            return "Note at index $lineNum: createdAt is out of reasonable range"
        }

        // Check updatedAt
        if (note.updatedAt < fiftyYearsAgo || note.updatedAt > oneYearAhead) {
            return "Note at index $lineNum: updatedAt is out of reasonable range"
        }

        // Check reminderTime if present
        note.reminderTime?.let { reminder ->
            if (reminder < currentTime - 24L * 60 * 60 * 1000 || reminder > oneYearAhead) {
                return "Note at index $lineNum: reminderTime is out of reasonable range"
            }
        }

        return null
    }
}
