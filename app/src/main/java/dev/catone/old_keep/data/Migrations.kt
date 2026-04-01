package dev.catone.old_keep.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Migration from version 1 to 2. Version 2 adds the notes_fts table for full-text search. */
val MIGRATION_1_2 =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Create the FTS4 virtual table for full-text search
            // This mirrors the NoteFts entity definition
            db.execSQL(
                """
        CREATE VIRTUAL TABLE IF NOT EXISTS notes_fts USING fts4(
          title TEXT,
          content TEXT,
          content=`notes`
        )
        """
            )

            // Populate FTS table with existing notes
            db.execSQL(
                """
        INSERT INTO notes_fts(title, content)
        SELECT title, content FROM notes
        """
            )
        }
    }

/**
 * Migration from version 2 to 3. Version 3 adds reminder_recurrence_interval and
 * reminder_recurrence_unit columns for customizable recurrence patterns (e.g., every 2 days, every
 * 3 weeks).
 */
val MIGRATION_2_3 =
    object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "ALTER TABLE notes ADD COLUMN reminder_recurrence_interval INTEGER DEFAULT 1"
            )
            db.execSQL("ALTER TABLE notes ADD COLUMN reminder_recurrence_unit TEXT DEFAULT 'day'")
        }
    }

/**
 * Migration from version 3 to 4. Version 4 adds performance indexes to improve query speed for
 * common operations like fetching active notes, getting most recent, and looking up reminders.
 */
val MIGRATION_3_4 =
    object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // Single-column indexes
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_notes_position ON notes(position)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_notes_updatedAt ON notes(updatedAt)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_notes_reminderTime ON notes(reminderTime)")

            // Composite index for active notes query (archived filter + ordering)
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_notes_archived_position_updatedAt ON notes(archived, position, updatedAt)"
            )
        }
    }
