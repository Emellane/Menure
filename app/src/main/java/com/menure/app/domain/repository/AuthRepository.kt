package com.menure.app.domain.repository

import com.menure.app.domain.model.PingResult
import com.menure.app.domain.model.ResourceResult
import com.menure.app.domain.model.ServerCredentials
import kotlinx.coroutines.flow.Flow

typealias AuthResult<T> = ResourceResult<T>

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
