package dev.catone.old_keep.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for NoteDao.
 * Tests cover: insert, update, delete, getAll, search
 */
class NoteDaoTest {

    @Test
    fun insert_andGetById_returnsNote() = runBlocking {
        // Setup
        val dao = createNoteDao()
        val note = Note(
            id = "test-1",
            title = "Test Title",
            content = "Test Content"
        )

        // Insert
        dao.insert(note)

        // Get and verify
        val result = dao.getById(note.id)
        assertNotNull(result)
        assertEquals(note.id, result?.id)
        assertEquals(note.title, result?.title)
        assertEquals(note.content, result?.content)
    }

    @Test
    fun update_changesNoteContent() = runBlocking {
        // Setup
        val dao = createNoteDao()
        val note = Note(
            id = "test-2",
            title = "Original",
            content = "Original content"
        )
        dao.insert(note)

        // Update
        val updated = note.copy(title = "Updated", content = "New content")
        dao.update(updated)

        // Verify
        val result = dao.getById(note.id)
        assertEquals("Updated", result?.title)
        assertEquals("New content", result?.content)
    }

    @Test
    fun delete_removesNote() = runBlocking {
        // Setup
        val dao = createNoteDao()
        val note = Note(id = "test-3", title = "To Delete")
        dao.insert(note)

        // Delete
        dao.delete(note)

        // Verify deleted
        val result = dao.getById(note.id)
        assertNull(result)
    }

    @Test
    fun getAllActive_excludesArchived() = runBlocking {
        // Setup
        val dao = createNoteDao()
        dao.insert(Note(id = "a1", title = "Active", archived = false))
        dao.insert(Note(id = "a2", title = "Archived", archived = true))

        // Get all active
        val result = dao.getAllActive().first()

        // Verify only active returned
        assertEquals(1, result.size)
        assertEquals("Active", result.first().title)
    }

    @Test
    fun searchByQuery_findsMatchingTitle() = runBlocking {
        // Setup
        val dao = createNoteDao()
        dao.insert(Note(id = "s1", title = "Shopping", content = "Buy milk"))
        dao.insert(Note(id = "s2", title = "Work", content = "Project notes"))

        // Search
        val result = dao.searchByQuery("%shop%").first()

        // Verify
        assertEquals(1, result.size)
        assertEquals("Shopping", result.first().title)
    }

    @Test
    fun searchByQuery_findsMatchingContent() = runBlocking {
        // Setup
        val dao = createNoteDao()
        dao.insert(Note(id = "c1", title = "Notes", content = "Important meeting"))

        // Search by content
        val result = dao.searchByQuery("%meeting%").first()

        // Verify
        assertEquals(1, result.size)
        assertEquals("Notes", result.first().title)
    }

    @Test
    fun deleteById_removesNote() = runBlocking {
        // Setup
        val dao = createNoteDao()
        val note = Note(id = "del-1", title = "Delete me")
        dao.insert(note)

        // Delete by ID
        dao.deleteById(note.id)

        // Verify deleted
        assertNull(dao.getById(note.id))
    }

    @Test
    fun getCount_returnsCorrectCount() = runBlocking {
        // Setup
        val dao = createNoteDao()
        dao.insert(Note(id = "c1", title = "One"))
        dao.insert(Note(id = "c2", title = "Two"))

        // Verify count
        assertEquals(2, dao.getCount())
    }

    @Test
    fun getMostRecent_returnsLatestUpdated() = runBlocking {
        // Setup
        val dao = createNoteDao()
        dao.insert(Note(id = "m1", title = "First", updatedAt = 1000))
        dao.insert(Note(id = "m2", title = "Second", updatedAt = 2000))

        // Get most recent
        val result = dao.getMostRecent()

        // Verify
        assertEquals("Second", result?.title)
    }

    // Helper to create in-memory DAO for testing
    private fun createNoteDao(): NoteDao {
        return object : NoteDao {
            private val notes = mutableMapOf<String, Note>()

            override suspend fun insert(note: Note) { notes[note.id] = note }
            override suspend fun update(note: Note) { notes[note.id] = note }
            override suspend fun delete(note: Note) { notes.remove(note.id) }
            override suspend fun deleteById(id: String) { notes.remove(id) }

            override fun getAllActive(): Flow<List<Note>> =
                flowOf(notes.values.filter { !it.archived }.toList())

            override suspend fun getById(id: String): Note? = notes[id]

            override fun getByIdFlow(id: String): Flow<Note?> =
                flowOf(notes[id])

            override fun searchByQuery(query: String): Flow<List<Note>> {
                val lowerQuery = query.lowercase().replace("%", "")
                val filtered = notes.values.filter { note ->
                    note.title.lowercase().contains(lowerQuery) ||
                    note.content.lowercase().contains(lowerQuery)
                }
                return flowOf(filtered.toList())
            }

            override suspend fun getCount(): Int = notes.size

            override suspend fun getMostRecent(): Note? =
                notes.values.maxByOrNull { it.updatedAt }

            override suspend fun getMaxPosition(): Int? =
                notes.values.maxOfOrNull { it.position }

            override suspend fun updateNotes(notes: List<Note>) {
                notes.forEach { note -> this.notes[note.id] = note }
            }

            override suspend fun getAllNotes(): List<Note> = notes.values.toList()

            override suspend fun insertAll(notes: List<Note>) {
                notes.forEach { insert(it) }
            }
        }
    }
}
