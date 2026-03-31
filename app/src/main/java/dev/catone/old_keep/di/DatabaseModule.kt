package dev.catone.old_keep.di

import android.content.Context
import dev.catone.old_keep.data.DatabaseEncryptionManager
import dev.catone.old_keep.data.DynamicNoteDao
import dev.catone.old_keep.data.NoteDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module for database-related dependencies.
 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideNoteDao(
        @ApplicationContext context: Context,
        encryptionManager: DatabaseEncryptionManager
    ): NoteDao {
        return DynamicNoteDao(context, encryptionManager)
    }
}
