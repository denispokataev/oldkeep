package dev.catone.old_keep.data

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

/** Repository for Note operations. Single source of truth for note data. */
@Singleton
class NoteRepository @Inject constructor(private val noteDao: NoteDao) {
    val allNotes: Flow<List<Note>> = noteDao.getAllActive()

    suspend fun getNoteById(id: String): Note? = noteDao.getById(id)

    suspend fun insertNote(note: Note) {
        noteDao.insert(note)
    }

    suspend fun updateNote(note: Note) {
        noteDao.update(note)
    }

    suspend fun deleteNote(note: Note) {
        noteDao.delete(note)
    }

    suspend fun deleteNoteById(id: String) {
        noteDao.deleteById(id)
    }

    suspend fun getNoteCount(): Int = noteDao.getCount()

    suspend fun getMostRecentNote(): Note? = noteDao.getMostRecent()

    fun searchNotes(query: String): Flow<List<Note>> = noteDao.searchByQuery(query)

    suspend fun getMaxPosition(): Int? = noteDao.getMaxPosition()

    suspend fun updateNotes(notes: List<Note>) {
        noteDao.updateNotes(notes)
    }

    /** Get all notes including archived (for backups, exports) */
    suspend fun getAllNotesIncludingArchived(): List<Note> = noteDao.getAllNotes()
}
