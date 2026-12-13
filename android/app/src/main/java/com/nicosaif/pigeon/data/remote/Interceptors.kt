package com.nicosaif.pigeon.data.remote

import com.nicosaif.pigeon.data.SessionStore
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remplace l'hôte factice de Retrofit par l'URL du serveur mémorisée dans la session
 * (schéma, hôte, port et éventuel préfixe de chemin).
 */
class BaseUrlInterceptor @Inject constructor(
    private val sessionStore: SessionStore,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host != PLACEHOLDER_HOST) return chain.proceed(request)
        val base = sessionStore.current().serverUrl.toHttpUrlOrNull()
            ?: return chain.proceed(request)
        val url = base.newBuilder().apply {
            request.url.pathSegments.filter { it.isNotEmpty() }.forEach { addPathSegment(it) }
            encodedQuery(request.url.encodedQuery)
        }.build()
        return chain.proceed(request.newBuilder().url(url).build())
    }

    companion object {
        const val PLACEHOLDER_HOST = "pigeon.invalid"
        val PLACEHOLDER_BASE_URL = "http://$PLACEHOLDER_HOST/".toHttpUrl()
    }
}

/** Signale qu'un appel authentifié a été refusé (jeton expiré ou révoqué). */
@Singleton
class UnauthorizedEvents @Inject constructor() {
    private val _events = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<Unit> = _events.asSharedFlow()

    fun notifyUnauthorized() {
        _events.tryEmit(Unit)
    }
}

/**
 * Ajoute `Authorization: Bearer` aux requêtes destinées au serveur de la session
 * (API, médias chargés par Coil et ExoPlayer, WebSocket) et signale les 401.
 */
class AuthInterceptor @Inject constructor(
    private val sessionStore: SessionStore,
    private val unauthorizedEvents: UnauthorizedEvents,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val session = sessionStore.current()
        val token = session.token
        val server = session.serverUrl.toHttpUrlOrNull()
        val sameServer = server != null &&
            request.url.host == server.host && request.url.port == server.port
        val isAuthRoute = request.url.pathSegments.contains("auth")
        if (token == null || !sameServer || isAuthRoute || request.header("Authorization") != null) {
            return chain.proceed(request)
        }
        val response = chain.proceed(
            request.newBuilder().header("Authorization", "Bearer $token").build()
        )
        if (response.code == 401) unauthorizedEvents.notifyUnauthorized()
        return response
    }
}
