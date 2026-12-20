package com.litera.app.data.remote.audiobookshelf

import android.content.Context
import com.litera.app.R
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.remote.CoverImageValidator
import com.litera.app.domain.model.AudiobookshelfLibrary
import com.litera.app.domain.util.HttpsEnforcementPolicy
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

interface AudiobookshelfClient {
    suspend fun fetchMe(serverUrl: String, apiKey: String): AbsMeResponse
    suspend fun fetchBookLibraries(serverUrl: String, apiKey: String): List<AudiobookshelfLibrary>
    suspend fun fetchLibraryItemsPage(
        serverUrl: String,
        apiKey: String,
        libraryId: String,
        page: Int,
        limit: Int = 100
    ): AbsLibraryItemsPage

    suspend fun downloadItemCover(serverUrl: String, apiKey: String, itemId: String): ByteArray?
}

@Singleton
class OkHttpAudiobookshelfClient @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) : AudiobookshelfClient {

    override suspend fun fetchMe(serverUrl: String, apiKey: String): AbsMeResponse {
        val body = executeGetText(serverUrl, apiKey, "/api/me")
        return AudiobookshelfJsonParser.parseMe(body)
    }

    override suspend fun fetchBookLibraries(serverUrl: String, apiKey: String): List<AudiobookshelfLibrary> {
        val body = executeGetText(serverUrl, apiKey, "/api/libraries")
        return AudiobookshelfJsonParser.parseBookLibraries(body)
    }

    override suspend fun fetchLibraryItemsPage(
        serverUrl: String,
        apiKey: String,
        libraryId: String,
        page: Int,
        limit: Int
    ): AbsLibraryItemsPage {
        val body = executeGetText(
            serverUrl,
            apiKey,
            "/api/libraries/$libraryId/items?minified=0&limit=$limit&page=$page"
        )
        return AudiobookshelfJsonParser.parseLibraryItemsPage(body)
    }

    override suspend fun downloadItemCover(serverUrl: String, apiKey: String, itemId: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val base = validateServerUrl(serverUrl)
            val request = Request.Builder()
                .url("$base/api/items/$itemId/cover")
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .build()
            runCatching {
                okHttpClient.newCall(request).execute().use { response ->
                    val contentType = response.header("Content-Type")
                    val body = response.body ?: return@use null
                    val declaredLen = body.contentLength()
                    if (declaredLen > MAX_ABS_COVER_BYTES) return@use null
                    val bufferOut = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    var total = 0L
                    body.byteStream().use { input ->
                        while (true) {
                            val read = input.read(chunk)
                            if (read == -1) break
                            total += read
                            if (total > MAX_ABS_COVER_BYTES) return@use null
                            bufferOut.write(chunk, 0, read)
                        }
                    }
                    val bytes = bufferOut.toByteArray()
                    if (CoverImageValidator.isValidHttpImage(response.code, contentType, bytes)) {
                        bytes
                    } else {
                        null
                    }
                }
            }.getOrNull()
        }

    private companion object {
        const val MAX_ABS_COVER_BYTES = 15L * 1024L * 1024L
    }

    private suspend fun executeGetText(serverUrl: String, apiKey: String, path: String): String =
        withContext(Dispatchers.IO) {
            val ctx = context.localizedContext()
            val base = validateServerUrl(serverUrl, ctx)
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                throw IOException(ctx.getString(R.string.abs_err_missing_key))
            }
            val request = Request.Builder()
                .url("$base$path")
                .header("Authorization", "Bearer $cleanKey")
                .header("Accept", "application/json")
                .build()
            try {
                okHttpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = when (response.code) {
                            401, 403 -> ctx.getString(R.string.abs_err_auth_rejected, response.code)
                            404 -> ctx.getString(R.string.abs_err_not_found)
                            in 500..599 -> ctx.getString(R.string.abs_err_server, response.code)
                            else -> ctx.getString(R.string.abs_err_unexpected, response.code)
                        }
                        throw HttpStatusError(msg)
                    }
                    body
                }
            } catch (e: IOException) {
                throw wrapIoException(e, ctx)
            }
        }

    private fun validateServerUrl(raw: String, ctx: Context = context.localizedContext()): String {
        val clean = PreferencesManager.normalizeServerUrl(raw)
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            throw IOException(ctx.getString(R.string.abs_err_invalid_url))
        }
        if (!HttpsEnforcementPolicy.isUrlAllowed(clean)) {
            throw IOException(ctx.getString(R.string.abs_err_https_required))
        }
        return clean
    }

    private class HttpStatusError(message: String) : IOException(message)

    private fun wrapIoException(e: IOException, ctx: Context): IOException = when (e) {
        is UnknownHostException -> IOException(ctx.getString(R.string.abs_err_unknown_host), e)
        is SocketTimeoutException -> IOException(ctx.getString(R.string.abs_err_timeout), e)
        is SSLException -> IOException(ctx.getString(R.string.abs_err_ssl), e)
        is HttpStatusError -> e
        is java.net.ConnectException, is java.net.NoRouteToHostException ->
            IOException(ctx.getString(R.string.abs_err_connection_refused), e)
        else -> IOException(ctx.getString(R.string.abs_err_network_io), e)
    }
}
