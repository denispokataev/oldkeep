package dev.catone.old_keep.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Note data model.
 * All fields optional except id - empty note is valid.
 */
@Entity(tableName = "notes")
data class Note(
    @PrimaryKey
    val id: String,
    val title: String = "",
    val content: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val reminderTime: Long? = null,
    val reminderRecurring: String? = null, // "daily", "weekly", "monthly", or null
    val color: String? = null,
    val archived: Boolean = false
)
