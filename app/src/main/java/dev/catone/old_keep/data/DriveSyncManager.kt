package dev.catone.old_keep.data

import android.content.Context
import android.util.Log
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.model.File
import com.google.api.services.drive.model.FileList
import com.google.api.client.http.InputStreamContent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages backup and restore of notes to Google Drive.
 * Stores notes as JSON in the app's Drive folder.
 */
@Singleton
class DriveSyncManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val fileName = "old-keep-backup.json"
    private var driveFileId: String? = null

    /**
     * Backup notes to Google Drive.
     */
    suspend fun backup(notes: List<Note>, credential: GoogleAccountCredential): Result<String> = withContext(Dispatchers.IO) {
        try {
            val driveService = getDriveService(credential)
            val jsonContent = serializeNotes(notes)
            val existingFile = findBackupFile(driveService)

            if (existingFile != null) {
                driveService.files().delete(existingFile.id).execute()
                Log.d("DriveSync", "Deleted old backup file")
            }

            val fileMetadata = File().apply {
                name = fileName
                mimeType = "application/json"
                parents = listOf("app_data_directory")
            }

            val jsonString = jsonContent.toByteArray(Charsets.UTF_8)
            val inputStream = ByteArrayInputStream(jsonString)
            val mediaContent = InputStreamContent("application/json", inputStream)

            val createdFile = driveService.files().create(fileMetadata, mediaContent).execute()
            driveFileId = createdFile.id
            Log.d("DriveSync", "Created new backup file: ${createdFile.id}")
            Result.success("Backup created successfully")
        } catch (e: Exception) {
            Log.e("DriveSync", "Backup failed", e)
            Result.failure(e)
        }
    }

    /**
     * Restore notes from Google Drive.
     */
    suspend fun restore(credential: GoogleAccountCredential, noteIdsToSkip: Set<String>? = null): Result<List<Note>> = withContext(Dispatchers.IO) {
        try {
            val driveService = getDriveService(credential)
            val backupFile = findBackupFile(driveService)
            if (backupFile == null) {
                Log.d("DriveSync", "No backup file found on Drive")
                return@withContext Result.success(emptyList())
            }

            val outputStream = ByteArrayOutputStream()
            driveService.files().get(backupFile.id).executeMediaAndDownloadTo(outputStream)
            val jsonContent = outputStream.toString(Charsets.UTF_8.name())
            val notes = deserializeNotes(jsonContent)

            val filteredNotes = if (noteIdsToSkip != null) {
                notes.filter { note -> note.id !in noteIdsToSkip }
            } else {
                notes
            }

            Log.d("DriveSync", "Restored ${filteredNotes.size} notes from Drive")
            Result.success(filteredNotes)
        } catch (e: Exception) {
            Log.e("DriveSync", "Restore failed", e)
            Result.failure(e)
        }
    }

    fun isAuthenticated(): Boolean = GoogleDriveAuth.isSignedIn(context)

    private suspend fun getDriveService(credential: GoogleAccountCredential): Drive {
        return withContext(Dispatchers.IO) {
            Drive.Builder(
                com.google.api.client.googleapis.javanet.GoogleNetHttpTransport.newTrustedTransport(),
                GsonFactory.getDefaultInstance(),
                credential
            ).apply {
                applicationName = "OldKeep"
            }.build()
        }
    }

    private suspend fun findBackupFile(drive: Drive): File? = withContext(Dispatchers.IO) {
        try {
            val result: FileList = drive.files().list()
                .setQ("name='$fileName' and mimeType='application/json'")
                .setSpaces("drive")
                .execute()
            result.files?.firstOrNull()?.also { file ->
                driveFileId = file.id
            }
        } catch (e: Exception) {
            Log.e("DriveSync", "Error finding backup file", e)
            null
        }
    }

    private fun serializeNotes(notes: List<Note>): String {
        val notesJson = notes.joinToString(",\n") { note ->
            """
            {
            "id": "${escapeJson(note.id)}",
            "title": "${escapeJson(note.title)}",
            "content": "${escapeJson(note.content)}",
            "createdAt": ${note.createdAt},
            "updatedAt": ${note.updatedAt},
            "reminderTime": ${note.reminderTime},
            "reminderRecurrenceInterval": ${note.reminderRecurrenceInterval ?: "null"},
            "reminderRecurrenceUnit": ${note.reminderRecurrenceUnit?.let { "\"${escapeJson(it)}\"" } ?: "null"},
            "color": ${note.color?.let { "\"${escapeJson(it)}\"" } ?: "null"},
            "archived": ${note.archived}
            }
            """.trimIndent()
        }
        return "{\n \"notes\": [\n$notesJson\n ],\n \"backupDate\": ${System.currentTimeMillis()},\n \"version\": \"1.0\"\n}"
    }

    private fun deserializeNotes(json: String): List<Note> {
        val notes = mutableListOf<Note>()
        val notePattern = "\"id\":\\s*\"([^\"]+)\"".toRegex()
        val matches = notePattern.findAll(json)

        for (match in matches) {
            try {
                val noteId = match.groupValues[1]
                val noteStart = json.indexOf("\"id\": \"$noteId\"")
                    .takeIf { it > 0 }
                    ?: json.indexOf("\"id\":\"$noteId\"")
                    ?: continue

                val objStart = json.lastIndexOf("{", noteStart)
                if (objStart == -1) continue

                val objEnd = findMatchingBrace(json, objStart)
                if (objEnd == -1) continue

                val noteJson = json.substring(objStart, objEnd + 1)
                val title = extractStringValue(noteJson, "title")
                val content = extractStringValue(noteJson, "content")
                val createdAt = extractLongValue(noteJson, "createdAt") ?: System.currentTimeMillis()
                val updatedAt = extractLongValue(noteJson, "updatedAt") ?: System.currentTimeMillis()
                val reminderTime = extractLongValue(noteJson, "reminderTime")
                val reminderRecurrenceInterval = extractIntValue(noteJson, "reminderRecurrenceInterval")
                val reminderRecurrenceUnit = extractStringValue(noteJson, "reminderRecurrenceUnit")
                val color = extractStringValue(noteJson, "color")
                val archived = extractBooleanValue(noteJson, "archived")

                notes.add(Note(
                    id = noteId,
                    title = title,
                    content = content,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    reminderTime = reminderTime,
                    reminderRecurrenceInterval = reminderRecurrenceInterval,
                    reminderRecurrenceUnit = reminderRecurrenceUnit,
                    color = color,
                    archived = archived
                ))
            } catch (e: Exception) {
                Log.e("DriveSync", "Error parsing note", e)
            }
        }
        return notes
    }

    private fun extractStringValue(json: String, key: String): String {
        val pattern = "\"$key\":\\s*\"([^\"]*)\"".toRegex()
        return pattern.find(json)?.groupValues?.get(1) ?: ""
    }

    private fun extractLongValue(json: String, key: String): Long? {
        val pattern = "\"$key\":\\s*(\\d+)".toRegex()
        return pattern.find(json)?.groupValues?.get(1)?.toLongOrNull()
    }

    private fun extractIntValue(json: String, key: String): Int? {
        val pattern = "\"$key\":\\s*(\\d+)".toRegex()
        return pattern.find(json)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun extractBooleanValue(json: String, key: String): Boolean {
        val pattern = "\"$key\":\\s*(true|false)".toRegex()
        return pattern.find(json)?.groupValues?.get(1)?.toBoolean() ?: false
    }

    private fun findMatchingBrace(str: String, start: Int): Int {
        var depth = 0
        for (i in start until str.length) {
            when (str[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }

    private fun escapeJson(str: String): String {
        return str
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }
}
