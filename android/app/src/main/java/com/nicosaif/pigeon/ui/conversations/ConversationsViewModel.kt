package com.nicosaif.pigeon.ui.conversations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nicosaif.pigeon.data.SessionStore
import com.nicosaif.pigeon.data.local.ConversationEntity
import com.nicosaif.pigeon.data.remote.ChatSocket
import com.nicosaif.pigeon.data.repository.AuthRepository
import com.nicosaif.pigeon.data.repository.ConversationRepository
import com.nicosaif.pigeon.di.ApplicationScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ConversationsViewModel @Inject constructor(
    private val conversationRepository: ConversationRepository,
    private val authRepository: AuthRepository,
    sessionStore: SessionStore,
    chatSocket: ChatSocket,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    val conversations: StateFlow<List<ConversationEntity>> = conversationRepository.observeConversations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val myUserId: Long? = sessionStore.current().userId
    val username: String? = sessionStore.current().username
    val connectionState: StateFlow<ChatSocket.State> = chatSocket.state

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _errors = Channel<Unit>(Channel.CONFLATED)
    val errors: Flow<Unit> = _errors.receiveAsFlow()

    init {
        refresh()
    }

    fun refresh() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            try {
                conversationRepository.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errors.trySend(Unit)
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    /** La déconnexion tourne dans la portée de l'app : l'écran disparaît pendant son exécution. */
    fun logout() {
        appScope.launch { authRepository.logout() }
    }
}
