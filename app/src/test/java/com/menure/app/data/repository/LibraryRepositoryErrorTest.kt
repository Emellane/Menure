package com.menure.app.data.repository

import com.menure.app.data.local.dao.LibraryDao
import com.menure.app.data.remote.api.SubsonicApi
import com.menure.app.data.remote.lyrics.ExternalLyricsProvider
import com.menure.app.domain.model.AppError
import com.menure.app.domain.model.ResourceResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class LibraryRepositoryErrorTest {

    private val api: SubsonicApi = mockk(relaxed = true)
    private val dao: LibraryDao = mockk(relaxed = true)
    private val lyricsProvider: ExternalLyricsProvider = mockk(relaxed = true)
    private val repository = LibraryRepositoryImpl(api, dao, lyricsProvider)

    @Test
    fun `toggleTrackStar rejects blank id without touching dao or api`() = runBlocking {
        val result = repository.toggleTrackStar("   ", currentlyStarred = false)
        assertTrue(result is ResourceResult.Failure)
        coVerify(exactly = 0) { dao.updateTrackStarred(any(), any()) }
        coVerify(exactly = 0) { api.star(any(), any(), any()) }
    }

    @Test
    fun `HTTP 429 maps Retry-After header to AppError RateLimited`() = runBlocking {
        val errorBody = "Too Many Requests".toResponseBody("text/plain".toMediaType())
        val rawResponse = okhttp3.Response.Builder()
            .request(okhttp3.Request.Builder().url("https://localhost/rest/getAlbumList2.view").build())
            .protocol(okhttp3.Protocol.HTTP_1_1)
            .code(429)
            .message("Too Many Requests")
            .headers(Headers.headersOf("Retry-After", "12"))
            .build()
        val httpException = HttpException(Response.error<Any>(errorBody, rawResponse))

        coEvery { api.getAlbumList2(any(), any(), any(), any()) } throws httpException

        val result = repository.fetchAlbumsByListType(type = "recent")
        assertTrue(result is ResourceResult.Failure)
        val error = (result as ResourceResult.Failure).error
        assertEquals(AppError.RateLimited(12), error)
    }
}
