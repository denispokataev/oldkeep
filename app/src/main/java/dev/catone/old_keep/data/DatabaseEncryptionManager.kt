package dev.catone.old_keep.data

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.catone.old_keep.utils.KeystoreManager
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Singleton
class DatabaseEncryptionManager
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val encryptionSettings: EncryptionSettings,
    private val keystoreManager: KeystoreManager,
) {
    val isEncrypted: Flow<Boolean> = encryptionSettings.isEncrypted

    companion object {
        private const val DATABASE_NAME = "oldkeep_database"
    }

    /** Checks if encryption is currently enabled. */
    suspend fun isEncryptionEnabled(): Boolean =
        withContext(Dispatchers.IO) { encryptionSettings.isEncrypted.first() }

    /** Gets the passphrase for the current database, if encrypted. */
    suspend fun getDatabasePassphrase(): ByteArray? =
        withContext(Dispatchers.IO) {
            if (!encryptionSettings.isEncrypted.first()) {
                return@withContext null
            }
            val blobBase64 = encryptionSettings.encryptedKeyBlob.first() ?: return@withContext null
            val wrapped = Base64.decode(blobBase64, Base64.DEFAULT)
            keystoreManager.unwrapKey(wrapped)
        }

    /**
     * Enables encryption on the database. Note: This should be called with exclusive access to the
     * database.
     */
    suspend fun enableEncryption(): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                // 1. Retrieve all notes from current database (unencrypted)
                val currentDb = AppDatabase.getDatabase(context, null)
                val notes = currentDb.noteDao().getAllNotes()
                currentDb.close()
                AppDatabase.clearInstance()

                // 2. Delete the old unencrypted database files
                context.deleteDatabase(DATABASE_NAME)

                // 3. Generate a random 256-bit key for the database
                val dbKey = ByteArray(32).apply { SecureRandom().nextBytes(this) }

                // 4. Wrap the key using Keystore
                val wrapped = keystoreManager.wrapKey(dbKey)
                val wrappedBase64 = Base64.encodeToString(wrapped, Base64.DEFAULT)

                // 5. Build the new encrypted database
                val encryptedDb = AppDatabase.getDatabase(context, dbKey)
                // Insert all notes
                encryptedDb.noteDao().insertAll(notes)

                // 6. Set the instance to the new encrypted database for future accesses
                AppDatabase.setInstance(encryptedDb)

                // 7. Save encryption settings (this will emit isEncrypted=true after instance is
                // set)
                encryptionSettings.setEncryptedKeyBlob(wrappedBase64)
                encryptionSettings.setEncrypted(true)

                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** Disables encryption. */
    suspend fun disableEncryption(): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                // 1. Get current database passphrase
                val wrappedBlobBase64 =
                    encryptionSettings.encryptedKeyBlob.first()
                        ?: return@withContext Result.failure<Unit>(
                            IllegalStateException("No encrypted key blob found")
                        )
                val wrappedBlob = Base64.decode(wrappedBlobBase64, Base64.DEFAULT)
                val dbKey = keystoreManager.unwrapKey(wrappedBlob)

                // 2. Retrieve all notes from current encrypted database
                val encryptedDb = AppDatabase.getDatabase(context, dbKey)
                val notes = encryptedDb.noteDao().getAllNotes()
                encryptedDb.close()

                // 3. Clear the instance so that subsequent getDatabase calls will create a new one
                AppDatabase.clearInstance()

                // 4. Delete the old encrypted database files
                context.deleteDatabase(DATABASE_NAME)

                // 5. Build new unencrypted database
                val unencryptedDb = AppDatabase.build(context, null)
                unencryptedDb.noteDao().insertAll(notes)

                // 6. Set the instance to the new unencrypted database before updating settings
                AppDatabase.setInstance(unencryptedDb)

                // 7. Clear encryption settings (this will emit isEncrypted=false after instance is
                // set)
                encryptionSettings.setEncrypted(false)
                encryptionSettings.setEncryptedKeyBlob(null)
                keystoreManager.deleteWrapKey()

                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
