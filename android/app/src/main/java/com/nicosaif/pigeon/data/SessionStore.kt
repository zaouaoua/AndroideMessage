package com.nicosaif.pigeon.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nicosaif.pigeon.di.ApplicationScope
import com.nicosaif.pigeon.util.ServerUrl
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class Session(
    val serverUrl: String = ServerUrl.DEFAULT,
    val token: String? = null,
    val userId: Long? = null,
    val username: String? = null,
) {
    val isLoggedIn: Boolean get() = token != null && userId != null
}

private val Context.sessionDataStore by preferencesDataStore(name = "session")

/**
 * Session persistée dans DataStore Preferences. Une copie en mémoire ([state]) permet aux
 * intercepteurs OkHttp de lire l'URL et le jeton sans bloquer.
 */
@Singleton
class SessionStore @Inject constructor(
    @ApplicationContext context: Context,
    @ApplicationScope scope: CoroutineScope,
) {
    private val dataStore = context.sessionDataStore
    private val _state = MutableStateFlow<Session?>(null)

    /** Null tant que la session n'a pas été lue sur le disque. */
    val state: StateFlow<Session?> = _state.asStateFlow()

    init {
        scope.launch {
            _state.value = dataStore.data.first().toSession()
        }
    }

    fun current(): Session = _state.value ?: Session()

    suspend fun load(): Session = _state.value ?: dataStore.data.first().toSession().also {
        _state.compareAndSet(null, it)
    }

    suspend fun setServerUrl(url: String) {
        _state.value = load().copy(serverUrl = url)
        dataStore.edit { it[KEY_SERVER_URL] = url }
    }

    suspend fun saveLogin(token: String, userId: Long, username: String) {
        _state.value = load().copy(token = token, userId = userId, username = username)
        dataStore.edit {
            it[KEY_TOKEN] = token
            it[KEY_USER_ID] = userId
            it[KEY_USERNAME] = username
        }
    }

    /** Efface le jeton et l'utilisateur mais garde l'URL du serveur. */
    suspend fun clearLogin() {
        _state.value = load().copy(token = null, userId = null, username = null)
        dataStore.edit {
            it.remove(KEY_TOKEN)
            it.remove(KEY_USER_ID)
            it.remove(KEY_USERNAME)
        }
    }

    private fun Preferences.toSession() = Session(
        serverUrl = this[KEY_SERVER_URL] ?: ServerUrl.DEFAULT,
        token = this[KEY_TOKEN],
        userId = this[KEY_USER_ID],
        username = this[KEY_USERNAME],
    )

    private companion object {
        val KEY_SERVER_URL = stringPreferencesKey("server_url")
        val KEY_TOKEN = stringPreferencesKey("token")
        val KEY_USER_ID = longPreferencesKey("user_id")
        val KEY_USERNAME = stringPreferencesKey("username")
    }
}
