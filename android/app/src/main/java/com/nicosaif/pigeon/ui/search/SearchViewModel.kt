package com.nicosaif.pigeon.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nicosaif.pigeon.data.remote.UserDto
import com.nicosaif.pigeon.data.repository.ConversationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val results: List<UserDto> = emptyList(),
    val isLoading: Boolean = false,
    val hasSearched: Boolean = false,
    val error: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val conversationRepository: ConversationRepository,
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _opening = MutableStateFlow(false)
    val opening: StateFlow<Boolean> = _opening.asStateFlow()

    private val _openConversation = Channel<Long>(Channel.BUFFERED)
    val openConversation: Flow<Long> = _openConversation.receiveAsFlow()

    private val _errors = Channel<Unit>(Channel.CONFLATED)
    val errors: Flow<Unit> = _errors.receiveAsFlow()

    val state: StateFlow<SearchUiState> = _query
        .map { it.trim().take(MAX_QUERY_LENGTH) }
        .debounce(DEBOUNCE_MS)
        .distinctUntilChanged()
        .flatMapLatest { q ->
            if (q.isEmpty()) {
                flowOf(SearchUiState())
            } else {
                flow {
                    emit(SearchUiState(isLoading = true))
                    val next = try {
                        SearchUiState(results = conversationRepository.searchUsers(q), hasSearched = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SearchUiState(error = true, hasSearched = true)
                    }
                    emit(next)
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun onQueryChange(value: String) {
        _query.value = value
    }

    fun open(user: UserDto) {
        if (_opening.value) return
        viewModelScope.launch {
            _opening.value = true
            try {
                _openConversation.send(conversationRepository.openWith(user.id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errors.trySend(Unit)
            } finally {
                _opening.value = false
            }
        }
    }

    companion object {
        const val DEBOUNCE_MS = 300L
        const val MAX_QUERY_LENGTH = 32
    }
}
