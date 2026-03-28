package dev.catone.old_keep.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * App Room Database.
 * Single source of truth for local note data.
 * Includes FTS4 for full-text search.
 */
@Database(
    entities = [Note::class, NoteFts::class],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val builder = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "oldkeep_database"
                )
                builder.addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                val instance = builder.build()
                INSTANCE = instance
                instance
            }
        }
    }
}
