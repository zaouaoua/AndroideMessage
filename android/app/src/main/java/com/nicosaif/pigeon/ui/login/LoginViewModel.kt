package com.nicosaif.pigeon.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nicosaif.pigeon.data.repository.AuthError
import com.nicosaif.pigeon.data.repository.AuthRepository
import com.nicosaif.pigeon.data.repository.AuthResult
import com.nicosaif.pigeon.util.ServerUrl
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LoginUiState(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val isRegister: Boolean = false,
    val isLoading: Boolean = false,
    val error: AuthError? = null,
    val loggedIn: Boolean = false,
)

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = authRepository.savedServerUrl()
            _state.update { if (it.serverUrl.isEmpty()) it.copy(serverUrl = saved) else it }
        }
    }

    fun onServerUrlChange(value: String) = _state.update { it.copy(serverUrl = value, error = null) }

    fun onUsernameChange(value: String) = _state.update { it.copy(username = value, error = null) }

    fun onPasswordChange(value: String) = _state.update { it.copy(password = value, error = null) }

    fun toggleMode() = _state.update { it.copy(isRegister = !it.isRegister, error = null) }

    fun submit() {
        val current = _state.value
        if (current.isLoading) return
        val url = ServerUrl.normalize(current.serverUrl)
        val username = current.username.trim()
        val error = when {
            url == null -> AuthError.INVALID_URL
            current.isRegister && !USERNAME_REGEX.matches(username) -> AuthError.INVALID_USERNAME
            !current.isRegister && username.isEmpty() -> AuthError.INVALID_USERNAME
            current.isRegister && current.password.length !in PASSWORD_LENGTH -> AuthError.INVALID_PASSWORD
            !current.isRegister && current.password.isEmpty() -> AuthError.INVALID_PASSWORD
            else -> null
        }
        if (error != null || url == null) {
            _state.update { it.copy(error = error) }
            return
        }
        _state.update { it.copy(serverUrl = url, username = username, isLoading = true, error = null) }
        viewModelScope.launch {
            val result = if (current.isRegister) {
                authRepository.register(url, username, current.password)
            } else {
                authRepository.login(url, username, current.password)
            }
            _state.update {
                when (result) {
                    AuthResult.Success -> it.copy(isLoading = false, loggedIn = true, password = "")
                    is AuthResult.Failure -> it.copy(isLoading = false, error = result.error)
                }
            }
        }
    }

    companion object {
        val USERNAME_REGEX = Regex("^[A-Za-z0-9_.-]{3,32}$")
        val PASSWORD_LENGTH = 6..128
    }
}
