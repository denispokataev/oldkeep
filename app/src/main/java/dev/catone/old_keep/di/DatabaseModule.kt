package dev.catone.old_keep.di

import android.content.Context
import dev.catone.old_keep.data.AppDatabase
import dev.catone.old_keep.data.DatabaseEncryptionManager
import dev.catone.old_keep.data.NoteDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import javax.inject.Singleton

/**
 * Hilt module for database-related dependencies.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
        databaseEncryptionManager: DatabaseEncryptionManager
    ): AppDatabase {
        // Get the passphrase for the database, if encryption is enabled
        val passphrase = runBlocking {
            databaseEncryptionManager.getDatabasePassphrase()
        }
        return AppDatabase.getDatabase(context, passphrase)
    }

    @Provides
    @Singleton
    fun provideNoteDao(database: AppDatabase): NoteDao {
        return database.noteDao()
    }
}
