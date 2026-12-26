package com.menure.app.domain.model

sealed interface AppError {
    data object InvalidUrl : AppError
    data object InvalidCredentials : AppError
    data object NetworkUnreachable : AppError
    data class RateLimited(val retryAfterSeconds: Int? = null) : AppError
    data class ServerError(val code: Int, val message: String) : AppError
    data class Unknown(val message: String?) : AppError
}
