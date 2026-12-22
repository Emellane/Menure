package com.menure.app.data.repository

import com.menure.app.data.preferences.AuthDataStore
import com.menure.app.data.remote.api.SubsonicApi
import com.menure.app.domain.model.AppError
import com.menure.app.domain.model.PingResult
import com.menure.app.domain.model.ServerCredentials
import com.menure.app.domain.repository.AuthRepository
import com.menure.app.domain.repository.AuthResult
import kotlinx.coroutines.flow.Flow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl @Inject constructor(
    private val subsonicApi: SubsonicApi,
    private val authDataStore: AuthDataStore,
) : AuthRepository {

    override val credentialsFlow: Flow<ServerCredentials?> = authDataStore.credentialsFlow

    override suspend fun getCredentials(): ServerCredentials? = authDataStore.getCredentials()

    override suspend fun login(
        serverUrl: String,
        username: String,
        password: String,
    ): AuthResult<PingResult> {
        val normalizedUrl = normalizeServerUrl(serverUrl)
            ?: return AuthResult.Failure(AppError.InvalidUrl)

        val trimmedUsername = username.trim()
        if (trimmedUsername.isEmpty() || password.isEmpty()) {
            return AuthResult.Failure(AppError.InvalidCredentials)
        }

        val candidate = ServerCredentials(
            serverUrl = normalizedUrl,
            username = trimmedUsername,
            password = password,
        )

        val result = executePing(candidate)
        if (result is AuthResult.Success) {
            authDataStore.saveCredentials(candidate)
        }
        return result
    }

    override suspend fun pingCurrentServer(): AuthResult<PingResult> {
        val credentials = authDataStore.getCredentials()
            ?: return AuthResult.Failure(AppError.InvalidCredentials)
        return executePing(credentials)
    }

    override suspend fun logout() {
        authDataStore.clearCredentials()
    }

    private suspend fun executePing(credentials: ServerCredentials): AuthResult<PingResult> {
        return try {
            val envelope = subsonicApi.ping(credentials = credentials)
            val body = envelope.response
            if (body.isOk) {
                AuthResult.Success(
                    PingResult(
                        apiVersion = body.version,
                        serverType = body.type,
                        serverVersion = body.serverVersion,
                        openSubsonic = body.openSubsonic,
                    ),
                )
            } else {
                val error = body.error
                when (error?.code) {
                    ERROR_WRONG_CREDENTIALS,
                    ERROR_TOKEN_AUTH_NOT_SUPPORTED,
                    -> AuthResult.Failure(AppError.InvalidCredentials)

                    else -> AuthResult.Failure(
                        AppError.ServerError(
                            code = error?.code ?: -1,
                            message = error?.message ?: "Erreur serveur inconnue",
                        ),
                    )
                }
            }
        } catch (_: IOException) {
            AuthResult.Failure(AppError.NetworkUnreachable)
        } catch (e: HttpException) {
            if (e.code() == 401 || e.code() == 403) {
                AuthResult.Failure(AppError.InvalidCredentials)
            } else {
                AuthResult.Failure(AppError.ServerError(e.code(), e.message()))
            }
        } catch (e: Exception) {
            AuthResult.Failure(AppError.Unknown(e.message))
        }
    }

    private fun normalizeServerUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull() ?: return null
        return parsed.toString().trimEnd('/')
    }

    private companion object {
        const val ERROR_WRONG_CREDENTIALS = 40
        const val ERROR_TOKEN_AUTH_NOT_SUPPORTED = 41
    }
}
