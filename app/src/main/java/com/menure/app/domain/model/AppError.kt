package com.menure.app.domain.model

sealed interface AppError {
    data object InvalidUrl : AppError
    data object InvalidCredentials : AppError
    data object NetworkUnreachable : AppError
    data class ServerError(val code: Int, val message: String) : AppError
    data class Unknown(val message: String?) : AppError
}
