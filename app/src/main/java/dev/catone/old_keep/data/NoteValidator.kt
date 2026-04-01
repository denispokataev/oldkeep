package dev.catone.old_keep.data

/**
 * Shared validation logic for notes, used by backup/restore and import operations. Centralizes
 * security constraints and data integrity checks to ensure consistent validation across the
 * application.
 *
 * Key responsibilities:
 * - Validate note data integrity (title/content length, timestamp ranges)
 * - Enforce size limits for backups and import operations
 * - Provide consistent error messages for validation failures
 *
 * Timestamp validation strategy:
 * - createdAt/updatedAt: must be within 50 years ago to 1 year in the future
 * - reminderTime: must be within 50 years ago to 1 year in the future
 *
 * All time ranges are relative to current system time at validation.
 */
class NoteValidator {
    companion object {
        // Size limits
        const val MAX_TITLE_LENGTH = 10000
        const val MAX_CONTENT_LENGTH = 1000000 // 1MB
        const val MAX_BACKUP_SIZE_BYTES = 50L * 1024L * 1024L // 50MB
        const val MAX_ENTRY_SIZE_BYTES = 10L * 1024L * 1024L // 10MB (for individual ZIP entries)
        const val BUFFER_SIZE = 8192 // 8KB buffer for stream operations

        // Timestamp bounds - all values are in milliseconds since epoch
        // These are computed relative to current time when needed

        /**
         * Validates a note's data integrity.
         *
         * @param note The note to validate
         * @param lineNum Optional line/index number for error messages (used during batch imports)
         * @return ValidationResult containing success status and optional error message
         */
        fun validate(note: Note, lineNum: Int? = null): ValidationResult {
            // Validate title length
            if (note.title.length > MAX_TITLE_LENGTH) {
                return ValidationResult(
                    false,
                    "Note${lineNum?.let { " at index $it" } ?: ""}: title exceeds maximum length of $MAX_TITLE_LENGTH characters",
                )
            }

            // Validate content length
            if (note.content.length > MAX_CONTENT_LENGTH) {
                return ValidationResult(
                    false,
                    "Note${lineNum?.let { " at index $it" } ?: ""}: content exceeds maximum length of $MAX_CONTENT_LENGTH characters",
                )
            }

            val currentTime = System.currentTimeMillis()
            val oneYearAhead = currentTime + 365L * 24 * 60 * 60 * 1000
            val fiftyYearsAgo = currentTime - 50L * 365 * 24 * 60 * 60 * 1000

            // Validate createdAt
            if (note.createdAt < fiftyYearsAgo || note.createdAt > oneYearAhead) {
                return ValidationResult(
                    false,
                    "Note${lineNum?.let { " at index $it" } ?: ""}: createdAt is out of reasonable range (must be within 50 years ago to 1 year in future)",
                )
            }

            // Validate updatedAt
            if (note.updatedAt < fiftyYearsAgo || note.updatedAt > oneYearAhead) {
                return ValidationResult(
                    false,
                    "Note${lineNum?.let { " at index $it" } ?: ""}: updatedAt is out of reasonable range (must be within 50 years ago to 1 year in future)",
                )
            }

            // Validate reminderTime if present
            note.reminderTime?.let { reminder ->
                if (reminder < fiftyYearsAgo || reminder > oneYearAhead) {
                    return ValidationResult(
                        false,
                        "Note${lineNum?.let { " at index $it" } ?: ""}: reminderTime is out of reasonable range (must be within 50 years ago to 1 year in future)",
                    )
                }
            }

            return ValidationResult(true)
        }

        /**
         * Quick boolean check for note validity (used in filter operations). More efficient than
         * validate() when only passing/failing matters.
         */
        fun isNoteValid(note: Note): Boolean {
            val currentTime = System.currentTimeMillis()
            val oneYearAhead = currentTime + 365L * 24 * 60 * 60 * 1000
            val fiftyYearsAgo = currentTime - 50L * 365 * 24 * 60 * 60 * 1000

            if (note.title.length > MAX_TITLE_LENGTH) return false
            if (note.content.length > MAX_CONTENT_LENGTH) return false
            if (note.createdAt < fiftyYearsAgo || note.createdAt > oneYearAhead) return false
            if (note.updatedAt < fiftyYearsAgo || note.updatedAt > oneYearAhead) return false
            note.reminderTime?.let { reminder ->
                if (reminder < fiftyYearsAgo || reminder > oneYearAhead) return false
            }
            return true
        }
    }

    /**
     * Result of a validation operation.
     *
     * @param isValid true if the note passed all validation checks
     * @param errorMessage Detailed error message if validation failed, null if successful
     */
    data class ValidationResult(val isValid: Boolean, val errorMessage: String? = null)
}
