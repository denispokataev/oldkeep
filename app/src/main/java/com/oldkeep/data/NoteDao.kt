package com.oldkeep.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for Note operations.
 * ASCII diagram: Note → Room DB (SQLite) → NoteDao
 */
@Dao
interface NoteDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: Note)

    @Update
    suspend fun update(note: Note)

    @Delete
    suspend fun delete(note: Note)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM notes WHERE archived = 0 ORDER BY updatedAt DESC")
    fun getAllActive(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getById(id: String): Note?

    @Query("SELECT * FROM notes WHERE id = :id")
    fun getByIdFlow(id: String): Flow<Note?>

    @Query("SELECT * FROM notes WHERE title LIKE :query OR content LIKE :query ORDER BY updatedAt DESC")
    fun searchByQuery(query: String): Flow<List<Note>>

    @Query("SELECT COUNT(*) FROM notes")
    suspend fun getCount(): Int

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getMostRecent(): Note?
}
