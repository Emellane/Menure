package com.menure.app.data.remote

import com.menure.app.data.remote.auth.SubsonicAuthHelper
import com.menure.app.domain.model.ServerCredentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SubsonicUrlBuilder @Inject constructor() {

    /**
     * Placeholder URLs rewritten by SubsonicAuthInterceptor with host, base path,
     * and fresh auth query params (u, t, s, v, c, f).
     */
    fun coverArtUrl(coverArtId: String, size: Int = 500): String =
        HttpUrl.Builder()
            .scheme("https")
            .host("localhost")
            .addPathSegments("rest/getCoverArt.view")
            .addQueryParameter("id", coverArtId)
            .addQueryParameter("size", size.toString())
            .build()
            .toString()

    fun streamUrl(trackId: String): String =
        HttpUrl.Builder()
            .scheme("https")
            .host("localhost")
            .addPathSegments("rest/stream.view")
            .addQueryParameter("id", trackId)
            .build()
            .toString()

    /**
     * Builds a fully signed external URL for remote receivers like Chromecast.
     */
    fun buildSignedStreamUrl(credentials: ServerCredentials, trackId: String): String? =
        buildSignedUrl(credentials, "rest/stream.view", mapOf("id" to trackId))

    fun buildSignedCoverArtUrl(
        credentials: ServerCredentials,
        coverArtId: String,
        size: Int = 600,
    ): String? = buildSignedUrl(
        credentials,
        "rest/getCoverArt.view",
        mapOf("id" to coverArtId, "size" to size.toString()),
    )

    private fun buildSignedUrl(
        credentials: ServerCredentials,
        endpoint: String,
        extraParams: Map<String, String>,
    ): String? {
        val base = credentials.serverUrl.trimEnd('/').toHttpUrlOrNull() ?: return null
        val builder = base.newBuilder()
            .addPathSegments(endpoint.trimStart('/'))

        extraParams.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        SubsonicAuthHelper.buildAuthParams(
            username = credentials.username,
            password = credentials.password,
        ).forEach { (k, v) -> builder.addQueryParameter(k, v) }

        return builder.build().toString()
    }
}
