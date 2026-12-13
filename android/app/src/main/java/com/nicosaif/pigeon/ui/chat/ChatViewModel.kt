package com.nicosaif.pigeon.ui.chat

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.nicosaif.pigeon.R
import com.nicosaif.pigeon.data.SessionStore
import com.nicosaif.pigeon.data.local.ConversationEntity
import com.nicosaif.pigeon.data.local.LocalStatus
import com.nicosaif.pigeon.data.local.MessageEntity
import com.nicosaif.pigeon.data.repository.ConversationRepository
import com.nicosaif.pigeon.data.repository.MessageRepository
import com.nicosaif.pigeon.media.AudioPlayer
import com.nicosaif.pigeon.media.AudioRecorder
import com.nicosaif.pigeon.ui.ChatRoute
import com.nicosaif.pigeon.util.ServerUrl
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class RecordingState(
    val isRecording: Boolean = false,
    val elapsedMs: Long = 0,
    val willCancel: Boolean = false,
)

data class HistoryState(
    val isLoading: Boolean = false,
    val endReached: Boolean = false,
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val messageRepository: MessageRepository,
    private val conversationRepository: ConversationRepository,
    private val audioRecorder: AudioRecorder,
    private val audioPlayer: AudioPlayer,
    sessionStore: SessionStore,
) : ViewModel() {

    val conversationId: Long = savedStateHandle.toRoute<ChatRoute>().conversationId
    val myUserId: Long = sessionStore.current().userId ?: -1
    private val baseUrl: String = sessionStore.current().serverUrl

    val conversation: StateFlow<ConversationEntity?> = conversationRepository.observeConversation(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val messages: StateFlow<List<MessageEntity>> = messageRepository.observeMessages(conversationId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playback: StateFlow<AudioPlayer.State> = audioPlayer.state

    var draft by mutableStateOf("")
        private set

    private val _recording = MutableStateFlow(RecordingState())
    val recording: StateFlow<RecordingState> = _recording.asStateFlow()

    private val _history = MutableStateFlow(HistoryState())
    val history: StateFlow<HistoryState> = _history.asStateFlow()

    private val _events = Channel<Int>(Channel.BUFFERED)

    /** Messages à afficher dans une snackbar (identifiants de chaînes). */
    val events: Flow<Int> = _events.receiveAsFlow()

    private var recordingTicker: Job? = null

    init {
        viewModelScope.launch {
            try {
                conversationRepository.ensureKnown(conversationId)
                messageRepository.refreshLatest(conversationId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(R.string.error_offline_history)
            }
        }
    }

    fun onDraftChange(value: String) {
        draft = value
    }

    fun sendText() {
        val text = draft.trim()
        if (text.isEmpty()) return
        if (text.length > MAX_TEXT_LENGTH) {
            notify(R.string.error_text_too_long)
            return
        }
        messageRepository.sendText(conversationId, text)
        draft = ""
    }

    fun retry(message: MessageEntity) {
        if (message.localStatus == LocalStatus.FAILED) messageRepository.retry(message.localId)
    }

    fun loadOlder() {
        val current = _history.value
        if (current.isLoading || current.endReached) return
        viewModelScope.launch {
            _history.update { it.copy(isLoading = true) }
            try {
                val more = messageRepository.loadOlder(conversationId)
                _history.update { it.copy(isLoading = false, endReached = !more) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _history.update { it.copy(isLoading = false) }
            }
        }
    }

    /** Début de l'appui sur le micro. Renvoie false si l'enregistrement n'a pas pu démarrer. */
    fun startRecording(): Boolean {
        if (_recording.value.isRecording) return true
        audioPlayer.pause()
        if (!audioRecorder.start()) {
            notify(R.string.error_recording)
            return false
        }
        _recording.value = RecordingState(isRecording = true)
        recordingTicker = viewModelScope.launch {
            while (isActive) {
                _recording.update { it.copy(elapsedMs = audioRecorder.elapsedMs()) }
                delay(100)
            }
        }
        return true
    }

    fun onRecordingSlide(willCancel: Boolean) {
        _recording.update { it.copy(willCancel = willCancel) }
    }

    /** Fin de l'appui : envoi, ou annulation si le doigt a glissé vers la gauche. */
    fun finishRecording(cancel: Boolean) {
        if (!_recording.value.isRecording) return
        recordingTicker?.cancel()
        _recording.value = RecordingState()
        if (cancel) {
            audioRecorder.cancel()
            return
        }
        val recording = audioRecorder.stop()
        if (recording == null) {
            notify(R.string.chat_recording_too_short)
        } else {
            messageRepository.sendAudio(conversationId, recording.file, recording.durationMs)
        }
    }

    fun showMessage(@StringRes message: Int) = notify(message)

    fun togglePlayback(message: MessageEntity) {
        val uri = localFile(message)?.let { Uri.fromFile(it).toString() } ?: remoteUrl(message) ?: return
        audioPlayer.toggle(message.clientId, uri)
    }

    /** Modèle Coil d'une photo : le fichier local s'il existe encore, sinon l'URL du serveur. */
    fun imageModel(message: MessageEntity): Any? = localFile(message) ?: remoteUrl(message)

    private fun localFile(message: MessageEntity): File? =
        message.localMediaPath?.let(::File)?.takeIf { it.exists() }

    private fun remoteUrl(message: MessageEntity): String? =
        message.mediaUrl?.let { ServerUrl.resolve(baseUrl, it) }

    private fun notify(@StringRes message: Int) {
        _events.trySend(message)
    }

    override fun onCleared() {
        if (audioRecorder.isRecording) audioRecorder.cancel()
        audioPlayer.pause()
    }

    private companion object {
        const val MAX_TEXT_LENGTH = 4000
    }
}
