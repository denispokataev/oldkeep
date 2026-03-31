package dev.catone.old_keep.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/** Room DAO for Note operations. ASCII diagram: Note → Room DB (SQLite) → NoteDao */
@Dao
interface NoteDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(note: Note)

    @Update suspend fun update(note: Note)

    @Delete suspend fun delete(note: Note)

    @Query("DELETE FROM notes WHERE id = :id") suspend fun deleteById(id: String)

    @Query(
        "SELECT * FROM notes WHERE archived = 0 ORDER BY CASE WHEN position > 0 THEN 1 ELSE 0 END DESC, position DESC, updatedAt DESC"
    )
    fun getAllActive(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE id = :id") suspend fun getById(id: String): Note?

    @Query("SELECT * FROM notes WHERE id = :id") fun getByIdFlow(id: String): Flow<Note?>

    /** Full-text search using Room FTS. Searches title and content using FTS4 match. */
    @Query(
        """
        SELECT * FROM notes
        WHERE id IN (
            SELECT rowid FROM notes_fts
            WHERE notes_fts MATCH :query
        )
        ORDER BY CASE WHEN position > 0 THEN 1 ELSE 0 END DESC, position DESC, updatedAt DESC
    """
    )
    fun searchByQuery(query: String): Flow<List<Note>>

    @Query("SELECT COUNT(*) FROM notes") suspend fun getCount(): Int

    @Query("SELECT * FROM notes ORDER BY updatedAt DESC LIMIT 1") suspend fun getMostRecent(): Note?

    @Query("SELECT MAX(position) FROM notes") suspend fun getMaxPosition(): Int?

    @Update suspend fun updateNotes(notes: List<Note>)

    @Query("SELECT * FROM notes") suspend fun getAllNotes(): List<Note>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(notes: List<Note>)
}
