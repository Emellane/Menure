package com.menure.app.domain.model

sealed interface ResourceResult<out T> {
    data class Success<T>(val data: T) : ResourceResult<T>
    data class Failure(val error: AppError) : ResourceResult<Nothing>
}
