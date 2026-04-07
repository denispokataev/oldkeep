package dev.catone.old_keep.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * App Room Database. Single source of truth for local note data. Includes FTS4 for full-text
 * search.
 */
@Database(entities = [Note::class, NoteFts::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {

    abstract fun noteDao(): NoteDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null

        /**
         * Get the singleton database instance.
         *
         * @param context Application context
         * @param passphrase Optional passphrase for encrypted database (null for unencrypted)
         */
        @JvmStatic
        fun getDatabase(context: Context, passphrase: ByteArray? = null): AppDatabase {
            synchronized(this) {
                return INSTANCE ?: build(context, passphrase).also { INSTANCE = it }
            }
        }

        /** Build a new database instance with the given passphrase. Does not cache in INSTANCE. */
        fun build(context: Context, passphrase: ByteArray?): AppDatabase {
            System.loadLibrary("sqlcipher");
            val builder =
                Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "oldkeep_database",
                )
            if (passphrase != null) {
                builder.openHelperFactory(SupportOpenHelperFactory(passphrase))
            }
            builder.addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            return builder.build()
        }

        fun clearInstance() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }

        fun setInstance(db: AppDatabase) {
            synchronized(this) {
                // Close any existing instance to avoid leaks
                if (INSTANCE != db) INSTANCE?.close()
                INSTANCE = db
            }
        }
    }
}
