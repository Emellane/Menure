package com.menure.app.data.remote.interceptor

import com.menure.app.data.preferences.StreamQuality
import com.menure.app.data.remote.auth.SubsonicAuthHelper
import com.menure.app.domain.model.ServerCredentials
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

class SubsonicAuthInterceptor(
    private val credentialsProvider: suspend () -> ServerCredentials?,
    private val streamQualityProvider: () -> StreamQuality = { StreamQuality.ORIGINAL },
    private val cachedCredentialsProvider: () -> ServerCredentials? = { null },
) : Interceptor {

    constructor(
        credentialsProvider: suspend () -> ServerCredentials?,
    ) : this(credentialsProvider, { StreamQuality.ORIGINAL }, { null })

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val originalUrl = originalRequest.url
        val isPlaceholderHost = originalUrl.host.equals("localhost", ignoreCase = true)
        val taggedCredentials = originalRequest.tag(ServerCredentials::class.java)

        val credentials = taggedCredentials
            ?: cachedCredentialsProvider()
            ?: if (isPlaceholderHost || originalUrl.encodedPath.contains("/rest/")) {
                runBlocking { credentialsProvider() }
            } else {
                null
            }

        if (credentials == null) {
            if (isPlaceholderHost) {
                throw IOException("No server credentials configured")
            }
            return chain.proceed(originalRequest)
        }

        val baseUrl = credentials.serverUrl.trimEnd('/').toHttpUrlOrNull()
        if (baseUrl == null) {
            if (isPlaceholderHost) {
                throw IOException("Invalid server URL: ${credentials.serverUrl}")
            }
            return chain.proceed(originalRequest)
        }

        val isTargetServerOrigin = originalUrl.scheme.equals(baseUrl.scheme, ignoreCase = true) &&
            originalUrl.host.equals(baseUrl.host, ignoreCase = true) &&
            originalUrl.port == baseUrl.port
        if (!isPlaceholderHost && !isTargetServerOrigin) {
            return chain.proceed(originalRequest)
        }

        val authParams = SubsonicAuthHelper.buildAuthParams(
            username = credentials.username,
            password = credentials.password,
        )

        val newUrlBuilder = originalUrl.newBuilder()
            .scheme(baseUrl.scheme)
            .host(baseUrl.host)
            .port(baseUrl.port)

        // Preserve any base path prefix (e.g. https://host/navidrome)
        if (baseUrl.encodedPathSegments.any { it.isNotEmpty() }) {
            val baseSegments = baseUrl.encodedPathSegments.filter { it.isNotEmpty() }
            val originalSegments = originalUrl.encodedPathSegments.filter { it.isNotEmpty() }
            newUrlBuilder.encodedPath("/")
            (baseSegments + originalSegments).forEach { segment ->
                newUrlBuilder.addEncodedPathSegment(segment)
            }
        }

        authParams.forEach { (key, value) ->
            newUrlBuilder.setQueryParameter(key, value)
        }

        if (originalUrl.encodedPath.endsWith("stream.view")) {
            val quality = originalRequest.tag(StreamQuality::class.java) ?: streamQualityProvider()
            if (quality.format != null && quality.maxBitRate != null) {
                newUrlBuilder.setQueryParameter("format", quality.format)
                newUrlBuilder.setQueryParameter("maxBitRate", quality.maxBitRate.toString())
            }
        }

        val authenticatedRequest = originalRequest.newBuilder()
            .url(newUrlBuilder.build())
            .build()

        return chain.proceed(authenticatedRequest)
    }
}
