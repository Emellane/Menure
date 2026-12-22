package com.menure.app.domain.repository

import com.menure.app.domain.model.AppError
import com.menure.app.domain.model.PingResult
import com.menure.app.domain.model.ServerCredentials
import kotlinx.coroutines.flow.Flow

sealed interface AuthResult<out T> {
    data class Success<T>(val data: T) : AuthResult<T>
    data class Failure(val error: AppError) : AuthResult<Nothing>
}

interface AuthRepository {
    val credentialsFlow: Flow<ServerCredentials?>

    suspend fun getCredentials(): ServerCredentials?

    suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
    ): AuthResult<PingResult>

    suspend fun pingCurrentServer(): AuthResult<PingResult>

    suspend fun logout()
}
