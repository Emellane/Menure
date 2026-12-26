package com.menure.app.ui.screen.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.menure.app.domain.model.AppError
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val authRepository: AuthRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onServerUrlChange(value: String) {
        _uiState.update { it.copy(serverUrl = value, errorMessage = null) }
    }

    fun onUsernameChange(value: String) {
        _uiState.update { it.copy(username = value, errorMessage = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun onTogglePasswordVisibility() {
        _uiState.update { it.copy(isPasswordVisible = !it.isPasswordVisible) }
    }

    fun onSubmit(onLoginSuccess: () -> Unit) {
        val current = _uiState.value
        if (!current.canSubmit) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (
                val result = authRepository.login(
                    serverUrl = current.serverUrl,
                    username = current.username,
                    password = current.password,
                )
            ) {
                is ResourceResult.Success -> {
                    _uiState.update { it.copy(isLoading = false) }
                    onLoginSuccess()
                }

                is ResourceResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = mapErrorToMessage(result.error),
                        )
                    }
                }
            }
        }
    }

    private fun mapErrorToMessage(error: AppError): String = when (error) {
        AppError.InvalidUrl -> "Adresse du serveur invalide. Vérifie le format (ex. https://music.exemple.fr)."
        AppError.InvalidCredentials -> "Identifiant ou mot de passe incorrect."
        AppError.NetworkUnreachable -> "Impossible de joindre le serveur. Vérifie ta connexion et l'URL."
        is AppError.RateLimited -> {
            val wait = error.retryAfterSeconds?.let { " Réessayez dans ${it}s." }.orEmpty()
            "Trop de tentatives.$wait"
        }
        is AppError.ServerError -> "Erreur serveur (${error.code}) : ${error.message}"
        is AppError.Unknown -> error.message ?: "Une erreur inattendue est survenue."
    }
}
