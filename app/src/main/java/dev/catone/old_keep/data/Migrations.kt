package dev.catone.old_keep.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migration from version 1 to 2.
 * Version 2 adds the notes_fts table for full-text search.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Create the FTS4 virtual table for full-text search
        // This mirrors the NoteFts entity definition
        db.execSQL("""
            CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts4(
                title TEXT,
                content TEXT,
                content=`notes`
            )
        """)

        // Populate FTS table with existing notes
        db.execSQL("""
            INSERT INTO notes_fts(title, content)
            SELECT title, content FROM notes
        """)
    }
}
