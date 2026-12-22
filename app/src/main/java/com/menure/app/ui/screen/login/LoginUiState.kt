package com.menure.app.ui.screen.login

data class LoginUiState(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
) {
    val canSubmit: Boolean
        get() = serverUrl.isNotBlank() &&
            username.isNotBlank() &&
            password.isNotEmpty() &&
            !isLoading
}
