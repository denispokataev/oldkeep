package dev.catone.old_keep.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Note data model. All fields optional except id - empty note is valid. */
@Entity(tableName = "notes")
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
