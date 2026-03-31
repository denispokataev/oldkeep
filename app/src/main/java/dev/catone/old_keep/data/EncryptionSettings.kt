package dev.catone.old_keep.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "encryption_settings")

@Singleton
class EncryptionSettings @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        val KEY_ENCRYPTED = booleanPreferencesKey("is_encrypted")
        val KEY_ENCRYPTED_KEY_BLOB = stringPreferencesKey("encrypted_key_blob")
    }

    private val dataStore = context.dataStore

    val isEncrypted: Flow<Boolean> = dataStore.data
        .map { preferences ->
            preferences[KEY_ENCRYPTED] ?: false
        }

    suspend fun setEncrypted(isEncrypted: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_ENCRYPTED] = isEncrypted
        }
    }

    suspend fun setEncryptedKeyBlob(blob: String?) {
        dataStore.edit { preferences ->
            if (blob != null) {
                preferences[KEY_ENCRYPTED_KEY_BLOB] = blob
            } else {
                preferences.remove(KEY_ENCRYPTED_KEY_BLOB)
            }
        }
    }

    val encryptedKeyBlob: Flow<String?> = dataStore.data
        .map { preferences ->
            preferences[KEY_ENCRYPTED_KEY_BLOB]
        }

    suspend fun clear() {
        dataStore.edit { preferences ->
            preferences.remove(KEY_ENCRYPTED)
            preferences.remove(KEY_ENCRYPTED_KEY_BLOB)
        }
    }
}
