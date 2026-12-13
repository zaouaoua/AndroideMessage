package com.nicosaif.pigeon.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lecteur unique des messages vocaux (un seul vocal joué à la fois). Les fichiers distants
 * passent par le client OkHttp authentifié. À utiliser depuis le thread principal.
 */
@OptIn(UnstableApi::class)
@Singleton
class AudioPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
) {
    data class State(
        val key: String? = null,
        val isPlaying: Boolean = false,
        val positionMs: Long = 0,
        val durationMs: Long = 0,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val dataSourceFactory = DefaultDataSource.Factory(context, OkHttpDataSource.Factory(okHttpClient))
    private val handler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null

    private val ticker = object : Runnable {
        override fun run() {
            publish()
            if (player?.isPlaying == true) handler.postDelayed(this, TICK_MS)
        }
    }

    /** Lance ou met en pause le vocal identifié par [key] (son `client_id`). */
    fun toggle(key: String, uri: String) {
        val p = ensurePlayer()
        if (_state.value.key == key) {
            if (p.isPlaying) {
                p.pause()
            } else {
                if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
                if (p.playbackState == Player.STATE_IDLE) p.prepare()
                p.play()
            }
            return
        }
        p.stop()
        _state.value = State(key = key)
        p.setMediaItem(MediaItem.fromUri(uri))
        p.prepare()
        p.play()
    }

    fun pause() {
        player?.pause()
    }

    fun release() {
        handler.removeCallbacks(ticker)
        player?.release()
        player = null
        _state.value = State()
    }

    private fun ensurePlayer(): ExoPlayer = player ?: ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
        .build()
        .also { exo ->
            exo.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    publish()
                    handler.removeCallbacks(ticker)
                    if (isPlaying) handler.post(ticker)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) {
                        _state.value = _state.value.copy(isPlaying = false, positionMs = 0)
                    } else {
                        publish()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    _state.value = _state.value.copy(isPlaying = false)
                }
            })
            player = exo
        }

    private fun publish() {
        val p = player ?: return
        _state.value = _state.value.copy(
            isPlaying = p.isPlaying,
            positionMs = p.currentPosition.coerceAtLeast(0),
            durationMs = p.duration.takeIf { it != C.TIME_UNSET } ?: _state.value.durationMs,
        )
    }

    private companion object {
        const val TICK_MS = 200L
    }
}
