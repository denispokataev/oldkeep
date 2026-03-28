package dev.catone.old_keep.data

import androidx.room.Entity
import androidx.room.Fts4

/**
 * Room FTS virtual table for full-text search.
 * Mirrors the notes table for efficient text search.
 */
@Entity(tableName = "notes_fts")
@Fts4(contentEntity = Note::class)
data class NoteFts(
    val title: String = "",
    val content: String = ""
)
