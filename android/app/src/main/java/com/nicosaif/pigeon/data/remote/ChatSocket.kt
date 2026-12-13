package com.nicosaif.pigeon.data.remote

import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.nicosaif.pigeon.data.SessionStore
import com.nicosaif.pigeon.data.repository.ConversationRepository
import com.nicosaif.pigeon.data.repository.MessageRepository
import com.nicosaif.pigeon.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Connexion WebSocket temps réel. Elle n'est ouverte que si l'app est au premier plan et
 * l'utilisateur connecté ; elle se reconnecte avec un backoff exponentiel plafonné et rattrape
 * les messages manqués à chaque (re)connexion.
 */
@Singleton
class ChatSocket @Inject constructor(
    okHttpClient: OkHttpClient,
    private val sessionStore: SessionStore,
    private val json: Json,
    private val messageRepository: MessageRepository,
    private val conversationRepository: ConversationRepository,
    private val unauthorizedEvents: UnauthorizedEvents,
    @ApplicationScope private val scope: CoroutineScope,
) {
    enum class State { DISCONNECTED, CONNECTING, CONNECTED }

    private val _state = MutableStateFlow(State.DISCONNECTED)
    val state: StateFlow<State> = _state.asStateFlow()

    private val socketClient = okHttpClient.newBuilder()
        .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private var started = false

    private data class Target(val serverUrl: String, val token: String)

    private sealed interface Event {
        data object Connected : Event
        data class Text(val text: String) : Event
    }

    /** À appeler une seule fois, sur le thread principal, avec le cycle de vie du processus. */
    fun start(processLifecycle: Lifecycle) {
        if (started) return
        started = true
        val foreground = MutableStateFlow(processLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        processLifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                foreground.value = true
            }

            override fun onStop(owner: LifecycleOwner) {
                foreground.value = false
            }
        })
        scope.launch {
            combine(foreground, sessionStore.state) { isForeground, session ->
                val token = session?.token
                if (isForeground && session?.isLoggedIn == true && token != null) {
                    Target(session.serverUrl, token)
                } else {
                    null
                }
            }
                .distinctUntilChanged()
                .collectLatest { target ->
                    if (target == null) {
                        _state.value = State.DISCONNECTED
                    } else {
                        try {
                            runLoop(target)
                        } finally {
                            _state.value = State.DISCONNECTED
                        }
                    }
                }
        }
    }

    private suspend fun runLoop(target: Target) {
        var attempt = 0
        while (true) {
            _state.value = State.CONNECTING
            val wasOpen = connectOnce(target)
            _state.value = State.DISCONNECTED
            attempt = if (wasOpen) 0 else attempt + 1
            delay(backoffMillis(attempt))
        }
    }

    /** Ouvre une connexion et attend sa fermeture. Renvoie true si elle a été établie. */
    private suspend fun connectOnce(target: Target): Boolean = coroutineScope {
        val url = target.serverUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegment("ws")
            ?.addQueryParameter("token", target.token)
            ?.build()
            ?: return@coroutineScope false
        val events = Channel<Event>(Channel.UNLIMITED)
        val closed = CompletableDeferred<Unit>()
        val opened = AtomicBoolean(false)

        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.set(true)
                _state.value = State.CONNECTED
                events.trySend(Event.Connected)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                events.trySend(Event.Text(text))
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(NORMAL_CLOSURE, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (code == POLICY_VIOLATION) unauthorizedEvents.notifyUnauthorized()
                closed.complete(Unit)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (response?.code == 401 || response?.code == 403) unauthorizedEvents.notifyUnauthorized()
                Log.d(TAG, "WebSocket en échec : ${t.message}")
                closed.complete(Unit)
            }
        }

        val socket = socketClient.newWebSocket(Request.Builder().url(url).build(), listener)
        val consumer = launch {
            for (event in events) handle(event)
        }
        try {
            closed.await()
        } finally {
            if (!socket.close(NORMAL_CLOSURE, null)) socket.cancel()
            consumer.cancel()
            events.close()
        }
        opened.get()
    }

    private suspend fun handle(event: Event) {
        try {
            when (event) {
                Event.Connected -> {
                    conversationRepository.refresh()
                    messageRepository.catchUpAll()
                }
                is Event.Text -> {
                    if (event.text == "pong") return
                    val parsed = json.decodeFromString(SocketEvent.serializer(), event.text)
                    val message = parsed.message
                    if (parsed.type == TYPE_MESSAGE_NEW && message != null) {
                        try {
                            conversationRepository.ensureKnown(message.conversationId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w(TAG, "Conversation ${message.conversationId} introuvable", e)
                        }
                        messageRepository.upsertFromServer(listOf(message))
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Événement WebSocket ignoré", e)
        }
    }

    private companion object {
        const val TAG = "ChatSocket"
        const val TYPE_MESSAGE_NEW = "message.new"
        const val PING_INTERVAL_SECONDS = 20L
        const val NORMAL_CLOSURE = 1000
        const val POLICY_VIOLATION = 1008
        const val BASE_DELAY_MS = 1_000L
        const val MAX_DELAY_MS = 30_000L

        fun backoffMillis(attempt: Int): Long {
            val exponential = BASE_DELAY_MS shl attempt.coerceIn(0, 5)
            return exponential.coerceAtMost(MAX_DELAY_MS) + Random.nextLong(0, 500)
        }
    }
}
