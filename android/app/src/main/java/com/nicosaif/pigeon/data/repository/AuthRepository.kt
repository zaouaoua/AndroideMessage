package com.nicosaif.pigeon.data.repository

import android.content.Context
import com.nicosaif.pigeon.data.SessionStore
import com.nicosaif.pigeon.data.local.PigeonDatabase
import com.nicosaif.pigeon.data.remote.PigeonApi
import com.nicosaif.pigeon.data.remote.RegisterRequest
import com.nicosaif.pigeon.data.remote.TokenResponse
import com.nicosaif.pigeon.media.AudioPlayer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

enum class AuthError {
    INVALID_URL,
    INVALID_USERNAME,
    INVALID_PASSWORD,
    INVALID_CREDENTIALS,
    USERNAME_TAKEN,
    INVALID_INPUT,
    NETWORK,
    SERVER,
}

sealed interface AuthResult {
    data object Success : AuthResult
    data class Failure(val error: AuthError) : AuthResult
}

interface AuthRepository {
    suspend fun savedServerUrl(): String
    suspend fun login(serverUrl: String, username: String, password: String): AuthResult
    suspend fun register(serverUrl: String, username: String, password: String): AuthResult
    suspend fun logout()
}

/** Traduit une erreur réseau ou HTTP en erreur affichable à l'écran de connexion. */
fun authErrorFor(error: Throwable): AuthError = when (error) {
    is HttpException -> when (error.code()) {
        401 -> AuthError.INVALID_CREDENTIALS
        409 -> AuthError.USERNAME_TAKEN
        400, 422 -> AuthError.INVALID_INPUT
        else -> AuthError.SERVER
    }
    is IOException -> AuthError.NETWORK
    is SerializationException -> AuthError.SERVER
    else -> AuthError.SERVER
}

@Singleton
class DefaultAuthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: PigeonApi,
    private val sessionStore: SessionStore,
    private val database: PigeonDatabase,
    private val audioPlayer: AudioPlayer,
) : AuthRepository {

    override suspend fun savedServerUrl(): String = sessionStore.load().serverUrl

    override suspend fun login(serverUrl: String, username: String, password: String): AuthResult =
        authenticate(serverUrl) { api.login(username, password) }

    override suspend fun register(serverUrl: String, username: String, password: String): AuthResult =
        authenticate(serverUrl) { api.register(RegisterRequest(username, password)) }

    private suspend fun authenticate(serverUrl: String, call: suspend () -> TokenResponse): AuthResult {
        sessionStore.setServerUrl(serverUrl)
        return try {
            val response = call()
            // Une autre session a pu laisser des données : on repart d'un cache vide.
            clearLocalData()
            sessionStore.saveLogin(response.accessToken, response.user.id, response.user.username)
            AuthResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthResult.Failure(authErrorFor(e))
        }
    }

    override suspend fun logout() {
        if (sessionStore.load().token == null) return
        sessionStore.clearLogin()
        withContext(Dispatchers.Main) { audioPlayer.release() }
        clearLocalData()
    }

    private suspend fun clearLocalData() = withContext(Dispatchers.IO) {
        database.clearAllTables()
        context.filesDir.resolve(MEDIA_DIR).deleteRecursively()
        context.cacheDir.resolve(AUDIO_DIR).deleteRecursively()
    }

    companion object {
        const val MEDIA_DIR = "media"
        const val AUDIO_DIR = "audio"
    }
}
