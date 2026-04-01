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
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream

/**
 * Manages backup and restore operations for notes. Uses JSON format with database version for
 * compatibility.
 */
@OptIn(ExperimentalSerializationApi::class)
@Singleton
class BackupManager @Inject constructor(@ApplicationContext private val context: Context) {

    companion object {
        private const val TAG = "BackupManager"

        // Database version for compatibility checking - must match AppDatabase version
        val DATABASE_VERSION = 3

        // JSON configuration with lenient parsing and unknown key handling for backwards
        // compatibility
        private val Json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            prettyPrint = true
            prettyPrintIndent = "  "
        }
    }

    // Backup data structure matching the JSON format
    @Serializable
    private data class BackupData(
        val version: Int,
        val exportTimestamp: Long,
        val notes: List<Note>,
    )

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
                val backupData =
                    BackupData(
                        version = DATABASE_VERSION,
                        exportTimestamp = System.currentTimeMillis(),
                        notes = notes,
                    )

                context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                    Json.encodeToStream(backupData, outputStream)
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
                            if (size > NoteValidator.MAX_BACKUP_SIZE_BYTES) {
                                return@withContext Result.failure(
                                    IOException(
                                        "Backup file too large. Maximum allowed size is ${NoteValidator.MAX_BACKUP_SIZE_BYTES / (1024 * 1024)}MB"
                                    )
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    // If size check fails, continue anyway (it's just a safeguard)
                    Log.w(TAG, "Could not check backup file size", e)
                }

                inputStream.use { stream ->
                    val backupData = Json.decodeFromStream<BackupData>(stream)

                    // Validate database version
                    if (backupData.version != DATABASE_VERSION) {
                        return@withContext Result.failure(
                            IOException(
                                "Incompatible backup version. Expected: $DATABASE_VERSION, Found: ${backupData.version}"
                            )
                        )
                    }

                    val notes = mutableListOf<Note>()
                    val validationErrors = mutableListOf<String>()

                    for ((index, note) in backupData.notes.withIndex()) {
                        // Validate note data
                        val validationError = validateNote(note, index + 1)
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
                        Log.w(TAG, "Validation warnings: $warningMessage")
                    }

                    Result.success(notes)
                }
            } catch (e: SerializationException) {
                Result.failure(IOException("Invalid backup file format: ${e.message}", e))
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
            Log.w(TAG, "Failed to extract filename from URI: $uri", e)
            "backup"
        }
    }

    /** Validate a note's data. Returns null if valid, error message if invalid. */
    private fun validateNote(note: Note, lineNum: Int): String? {
        val result = NoteValidator.validate(note, lineNum)
        return result.takeIf { !it.isValid }?.errorMessage
    }
}
