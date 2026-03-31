package dev.catone.old_keep.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by
    preferencesDataStore(name = "notification_settings")

@Singleton
class NotificationSettings @Inject constructor(@ApplicationContext private val context: Context) {
    companion object {
        val KEY_NOTIFICATIONS_PUBLIC = booleanPreferencesKey("notifications_public")
    }

    private val dataStore = context.dataStore

    val areNotificationsPublic: Flow<Boolean> =
        dataStore.data.map { preferences -> preferences[KEY_NOTIFICATIONS_PUBLIC] ?: false }

    suspend fun setNotificationsPublic(isPublic: Boolean) {
        dataStore.edit { preferences -> preferences[KEY_NOTIFICATIONS_PUBLIC] = isPublic }
    }
}
