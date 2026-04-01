package dev.catone.old_keep.data

import android.content.Context
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dynamic wrapper for NoteDao that automatically switches to the current database instance when
 * encryption state changes. This ensures all database operations use the correct, up-to-date
 * database connection.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class DynamicNoteDao
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val encryptionManager: DatabaseEncryptionManager,
) : NoteDao {

    // Backing state flow for current DAO; starts uninitialized
    private val _currentDao = MutableStateFlow<NoteDao?>(null)
    private val currentDao: StateFlow<NoteDao?> = _currentDao

    init {
        // Initialize DAO asynchronously using app lifecycle scope
        ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
            val dao = createDao()
            _currentDao.value = dao
        }

        // Observe encryption changes and recreate DAO
        ProcessLifecycleOwner.get().lifecycleScope.launch(Dispatchers.IO) {
            encryptionManager.isEncrypted.collect {
                val dao = createDao()
                _currentDao.value = dao
            }
        }
    }

    private suspend fun createDao(): NoteDao =
        withContext(Dispatchers.IO) {
            val passphrase = encryptionManager.getDatabasePassphrase()
            AppDatabase.getDatabase(context, passphrase).noteDao()
        }

    private suspend fun getCurrentDao(): NoteDao {
        return currentDao.filterNotNull().first()
    }

    override suspend fun insert(note: Note) {
        val dao = getCurrentDao()
        dao.insert(note)
    }

    override suspend fun update(note: Note) {
        val dao = getCurrentDao()
        dao.update(note)
    }

    override suspend fun delete(note: Note) {
        val dao = getCurrentDao()
        dao.delete(note)
    }

    override suspend fun deleteById(id: String) {
        val dao = getCurrentDao()
        dao.deleteById(id)
    }

    override fun getAllActive(): Flow<List<Note>> =
        currentDao.filterNotNull().flatMapLatest { it.getAllActive() }

    override suspend fun getById(id: String): Note? {
        val dao = getCurrentDao()
        return dao.getById(id)
    }

    override fun getByIdFlow(id: String): Flow<Note?> =
        currentDao.filterNotNull().flatMapLatest { it.getByIdFlow(id) }

    override fun searchByQuery(query: String): Flow<List<Note>> =
        currentDao.filterNotNull().flatMapLatest { it.searchByQuery(query) }

    override suspend fun getCount(): Int {
        val dao = getCurrentDao()
        return dao.getCount()
    }

    override suspend fun getMostRecent(): Note? {
        val dao = getCurrentDao()
        return dao.getMostRecent()
    }

    override suspend fun getMaxPosition(): Int? {
        val dao = getCurrentDao()
        return dao.getMaxPosition()
    }

    override suspend fun updateNotes(notes: List<Note>) {
        val dao = getCurrentDao()
        dao.updateNotes(notes)
    }

    override suspend fun getAllNotes(): List<Note> {
        val dao = getCurrentDao()
        return dao.getAllNotes()
    }

    override suspend fun insertAll(notes: List<Note>) {
        val dao = getCurrentDao()
        dao.insertAll(notes)
    }
}
