package com.menure.app.data.remote

import com.menure.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class AppReleaseInfo(
    val versionName: String,
    val tagName: String,
    val title: String,
    val notes: String,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long?,
    val releasePageUrl: String,
)

sealed interface AppUpdateCheckResult {
    data class UpToDate(val currentVersion: String) : AppUpdateCheckResult
    data class UpdateAvailable(val release: AppReleaseInfo) : AppUpdateCheckResult
    data class Error(val message: String) : AppUpdateCheckResult
}

@Singleton
class AppUpdateChecker @Inject constructor(
    okHttpClient: OkHttpClient,
) {
    private val client: OkHttpClient = okHttpClient.newBuilder()
        .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    suspend fun checkForUpdates(
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(LATEST_RELEASE_URL)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext AppUpdateCheckResult.UpToDate(currentVersion)
                }
                if (response.code == 429 || (response.code == 403 && response.header("X-RateLimit-Remaining") == "0")) {
                    return@withContext AppUpdateCheckResult.Error("Limite GitHub atteinte, réessayez plus tard")
                }
                if (!response.isSuccessful) {
                    return@withContext AppUpdateCheckResult.Error("HTTP ${response.code}")
                }
                val raw = response.body?.string()
                    ?: return@withContext AppUpdateCheckResult.Error("Réponse vide")
                val release = parseRelease(raw)
                    ?: return@withContext AppUpdateCheckResult.Error("Version distante invalide")

                if (isNewerVersion(release.versionName, currentVersion)) {
                    AppUpdateCheckResult.UpdateAvailable(release)
                } else {
                    AppUpdateCheckResult.UpToDate(currentVersion)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (err: Exception) {
            AppUpdateCheckResult.Error(err.localizedMessage ?: "Vérification impossible")
        }
    }

    internal fun parseRelease(jsonBody: String): AppReleaseInfo? {
        val root = JSONObject(jsonBody)
        val tagName = root.optString("tag_name").trim()
        if (tagName.isEmpty()) return null
        val versionName = tagName.removePrefix("v").removePrefix("V").trim()
        val title = root.optString("name").trim().ifBlank { "Ménure $tagName" }
        val notes = root.optString("body").trim()
        val htmlUrl = sanitizeGithubHttpsUrl(root.optString("html_url")) ?: RELEASES_PAGE_URL

        var apkUrl: String? = null
        var apkSize: Long? = null
        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = sanitizeGithubHttpsUrl(asset.optString("browser_download_url"))
                    apkSize = asset.optLong("size").takeIf { it > 0L }
                    break
                }
            }
        }

        return AppReleaseInfo(
            versionName = versionName,
            tagName = tagName,
            title = title,
            notes = notes,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize,
            releasePageUrl = htmlUrl,
        )
    }

    companion object {
        private const val CALL_TIMEOUT_SECONDS = 15L
        private val ALLOWED_HOSTS = setOf("github.com", "objects.githubusercontent.com")
        internal var LATEST_RELEASE_URL =
            "https://api.github.com/repos/Emellane/Menure/releases/latest"
        private const val RELEASES_PAGE_URL =
            "https://github.com/Emellane/Menure/releases"

        internal fun sanitizeGithubHttpsUrl(raw: String?): String? {
            val parsed = raw?.trim()?.toHttpUrlOrNull() ?: return null
            if (!parsed.isHttps) return null
            return if (parsed.host.lowercase() in ALLOWED_HOSTS) parsed.toString() else null
        }

        fun isNewerVersion(remote: String, current: String): Boolean {
            val remoteParts = parseVersionParts(remote)
            val currentParts = parseVersionParts(current)
            if (remoteParts.isEmpty() || currentParts.isEmpty()) return false
            val maxLen = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r != c) return r > c
            }
            return false
        }

        private fun parseVersionParts(version: String): List<Int> {
            val core = version.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            if (core.isBlank()) return emptyList()
            return core.split('.').mapNotNull { it.trim().toIntOrNull() }
        }
    }
}
