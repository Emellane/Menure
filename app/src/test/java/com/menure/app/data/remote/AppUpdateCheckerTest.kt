package com.menure.app.data.remote

import android.app.Application
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AppUpdateCheckerTest {

    private lateinit var server: MockWebServer
    private lateinit var originalUrl: String

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        originalUrl = AppUpdateChecker.LATEST_RELEASE_URL
        AppUpdateChecker.LATEST_RELEASE_URL = server.url("/releases/latest").toString()
    }

    @After
    fun tearDown() {
        AppUpdateChecker.LATEST_RELEASE_URL = originalUrl
        server.shutdown()
    }

    @Test
    fun `isNewerVersion detects minor and major increments`() {
        assertTrue(AppUpdateChecker.isNewerVersion("v0.2.0", "0.1.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("0.1.1", "0.1.0"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.0.0", "0.9.9"))
        assertTrue(AppUpdateChecker.isNewerVersion("0.2", "0.1.5"))
    }

    @Test
    fun `isNewerVersion returns false when equal or older`() {
        assertFalse(AppUpdateChecker.isNewerVersion("v0.1.0", "0.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.1.0", "v0.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.0.9", "0.1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("0.1.0-beta", "0.1.0"))
    }

    @Test
    fun `handles HTTP 429 and 403 rate limit cleanly`() = runBlocking {
        val checker = AppUpdateChecker(OkHttpClient())

        server.enqueue(MockResponse().setResponseCode(429))
        val res429 = checker.checkForUpdates("0.1.0")
        assertTrue(res429 is AppUpdateCheckResult.Error)
        assertTrue((res429 as AppUpdateCheckResult.Error).message.contains("Limite GitHub"))

        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .addHeader("X-RateLimit-Remaining", "0"),
        )
        val res403 = checker.checkForUpdates("0.1.0")
        assertTrue(res403 is AppUpdateCheckResult.Error)
        assertTrue((res403 as AppUpdateCheckResult.Error).message.contains("Limite GitHub"))
    }

    @Test
    fun `returns UpToDate on 404 and UpdateAvailable on newer 200 release`() = runBlocking {
        val checker = AppUpdateChecker(OkHttpClient())

        server.enqueue(MockResponse().setResponseCode(404))
        val res404 = checker.checkForUpdates("0.1.0")
        assertEquals(AppUpdateCheckResult.UpToDate("0.1.0"), res404)

        val body = """
            {
              "tag_name": "v0.2.0",
              "name": "Ménure v0.2.0",
              "body": "Notes de version",
              "html_url": "https://github.com/Emellane/Menure/releases/tag/v0.2.0",
              "assets": [
                {
                  "name": "Menure-v0.2.0.apk",
                  "size": 5000000,
                  "browser_download_url": "https://github.com/Emellane/Menure/releases/download/v0.2.0/Menure-v0.2.0.apk"
                }
              ]
            }
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
        val res200 = checker.checkForUpdates("0.1.0") as AppUpdateCheckResult.UpdateAvailable
        assertEquals("0.2.0", res200.release.versionName)
        assertEquals(5_000_000L, res200.release.apkSizeBytes)
        assertTrue(res200.release.apkDownloadUrl!!.endsWith(".apk"))
    }

    @Test
    fun `parseRelease rejects non-https and non-github URLs`() {
        val checker = AppUpdateChecker(OkHttpClient())
        val tampered = """
            {
              "tag_name": "v0.3.0",
              "name": "Ménure v0.3.0",
              "html_url": "javascript:alert(1)",
              "assets": [
                {
                  "name": "Menure-v0.3.0.apk",
                  "size": 1000,
                  "browser_download_url": "https://evil.example/payload.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = checker.parseRelease(tampered)!!
        assertEquals("https://github.com/Emellane/Menure/releases", parsed.releasePageUrl)
        assertEquals(null, parsed.apkDownloadUrl)
    }
}
