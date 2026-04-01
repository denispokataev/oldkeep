package dev.catone.old_keep.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Note data model. All fields optional except id - empty note is valid. */
@Entity(
    tableName = "notes",
    indices =
        [
            Index(value = ["position"], name = "idx_notes_position"),
            Index(value = ["updatedAt"], name = "idx_notes_updatedAt"),
            Index(value = ["reminderTime"], name = "idx_notes_reminderTime"),
            Index(
                value = ["archived", "position", "updatedAt"],
                name = "idx_notes_archived_position_updatedAt",
            ),
        ],
)
@Serializable
data class Note(
    @PrimaryKey val id: String,
    val title: String = "",
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val reminderTime: Long? = null,
    val reminderRecurrenceInterval: Int? =
        null, // Interval value for custom recurrence (e.g., 1, 2, 3...)
    val reminderRecurrenceUnit: String? =
        null, // "day", "week", "month" - unit for custom recurrence
    val color: String? = null,
    val archived: Boolean = false,
    val position: Int = 0, // Manual ordering: higher value = higher position (top), lower = bottom
)
