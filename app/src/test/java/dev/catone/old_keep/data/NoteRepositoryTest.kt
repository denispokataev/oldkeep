package dev.catone.old_keep.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.*

/**
 * Unit tests for NoteRepository.
 * Tests cover: CRUD operations, search, flows
 */
class NoteRepositoryTest {

    private lateinit var noteDao: NoteDao
    private lateinit var repository: NoteRepository

    @Before
    fun setup() {
        noteDao = mock()
        repository = NoteRepository(noteDao)
    }

    @Test
    fun insertNote_delegatesToDao() = runBlocking {
        // Given a note
        val note = Note(id = "test-1", title = "Test", content = "Content")

        // When inserting
        repository.insertNote(note)

        // Then DAO insert should be called
        verify(noteDao).insert(note)
    }

    @Test
    fun updateNote_delegatesToDao() = runBlocking {
        // Given an updated note
        val note = Note(id = "test-1", title = "Updated", content = "New content")

        // When updating
        repository.updateNote(note)

        // Then DAO update should be called
        verify(noteDao).update(note)
    }

    @Test
    fun deleteNote_delegatesToDao() = runBlocking {
        // Given a note to delete
        val note = Note(id = "test-1", title = "Delete me")

        // When deleting
        repository.deleteNote(note)

        // Then DAO delete should be called
        verify(noteDao).delete(note)
    }

    @Test
    fun deleteNoteById_delegatesToDao() = runBlocking {
        // When deleting by ID
        repository.deleteNoteById("test-1")

        // Then DAO deleteById should be called
        verify(noteDao).deleteById("test-1")
    }

    @Test
    fun getNoteById_returnsNoteFromDao() = runBlocking {
        // Given DAO returns a note
        val expectedNote = Note(id = "test-1", title = "Found", content = "Content")
        whenever(noteDao.getById("test-1")).thenReturn(expectedNote)

        // When getting by ID
        val result = repository.getNoteById("test-1")

        // Then should return the note
        assertNotNull(result)
        assertEquals("Found", result?.title)
    }

    @Test
    fun getNoteById_returnsNullForMissingNote() = runBlocking {
        // Given DAO returns null
        whenever(noteDao.getById("missing")).thenReturn(null)

        // When getting by ID
        val result = repository.getNoteById("missing")

        // Then should return null
        assertNull(result)
    }

    @Test
    fun getNoteCount_returnsCountFromDao() = runBlocking {
        // Given count
        whenever(noteDao.getCount()).thenReturn(5)

        // When getting count
        val count = repository.getNoteCount()

        // Then should return count
        assertEquals(5, count)
    }

    @Test
    fun getMostRecentNote_returnsLatestNote() = runBlocking {
        // Given most recent note
        val expected = Note(id = "recent", title = "Most Recent", updatedAt = 2000)
        whenever(noteDao.getMostRecent()).thenReturn(expected)

        // When getting most recent
        val result = repository.getMostRecentNote()

        // Then should return the most recent
        assertNotNull(result)
        assertEquals("Most Recent", result?.title)
    }

    @Test
    fun repository_handlesEmptyStrings() = runBlocking {
        // Given note with empty strings
        val note = Note(id = "empty", title = "", content = "")

        // When inserting
        repository.insertNote(note)

        // Then should succeed (empty notes are valid per design)
        verify(noteDao).insert(note)
    }

    @Test
    fun repository_instantiates() {
        // Basic test that repository can be created
        assertNotNull(repository)
    }
}
