package com.nicosaif.pigeon

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.nicosaif.pigeon.data.remote.ChatSocket
import com.nicosaif.pigeon.data.remote.UnauthorizedEvents
import com.nicosaif.pigeon.data.repository.AuthRepository
import com.nicosaif.pigeon.data.repository.MessageRepository
import com.nicosaif.pigeon.di.ApplicationScope
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltAndroidApp
class PigeonApp : Application(), SingletonImageLoader.Factory {

    @Inject lateinit var startup: AppStartup

    @Inject lateinit var okHttpClient: OkHttpClient

    override fun onCreate() {
        super.onCreate()
        startup.start()
    }

    /** Coil passe par le client OkHttp authentifié pour charger les photos `/media/{id}`. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient })) }
            .crossfade(true)
            .build()
}

/** Tâches de démarrage : WebSocket lié au premier plan, déconnexion sur 401, envois interrompus. */
class AppStartup @Inject constructor(
    private val chatSocket: ChatSocket,
    private val authRepository: AuthRepository,
    private val messageRepository: MessageRepository,
    private val unauthorizedEvents: UnauthorizedEvents,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        chatSocket.start(ProcessLifecycleOwner.get().lifecycle)
        scope.launch { messageRepository.failInterruptedSends() }
        scope.launch { unauthorizedEvents.events.collect { authRepository.logout() } }
    }
}
