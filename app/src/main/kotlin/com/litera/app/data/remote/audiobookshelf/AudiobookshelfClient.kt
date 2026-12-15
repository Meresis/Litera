package com.litera.app.data.remote.audiobookshelf

import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.remote.CoverImageValidator
import com.litera.app.domain.model.AudiobookshelfLibrary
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
                    val bytes = response.body?.bytes() ?: return@use null
                    if (CoverImageValidator.isValidHttpImage(response.code, contentType, bytes)) {
                        bytes
                    } else {
                        null
                    }
                }
            }.getOrNull()
        }

    private suspend fun executeGetText(serverUrl: String, apiKey: String, path: String): String =
        withContext(Dispatchers.IO) {
            val base = validateServerUrl(serverUrl)
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                throw IOException("Clé API Audiobookshelf manquante.")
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
                            401, 403 -> "Clé API refusée (HTTP ${response.code}). Vérifiez votre token Bearer."
                            404 -> "Endpoint introuvable (HTTP 404). Vérifiez l'URL du serveur Audiobookshelf."
                            in 500..599 -> "Erreur serveur Audiobookshelf (HTTP ${response.code})."
                            else -> "Réponse inattendue d'Audiobookshelf (HTTP ${response.code})."
                        }
                        throw IOException(msg)
                    }
                    body
                }
            } catch (e: IOException) {
                throw wrapIoException(e)
            }
        }

    private fun validateServerUrl(raw: String): String {
        val clean = PreferencesManager.normalizeServerUrl(raw)
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            throw IOException("URL invalide : elle doit commencer par http:// ou https://")
        }
        return clean
    }

    private fun wrapIoException(e: IOException): IOException = when (e) {
        is UnknownHostException -> IOException("Serveur introuvable : vérifiez l'adresse ou votre connexion.", e)
        is SocketTimeoutException -> IOException("Délai d'attente dépassé lors de la connexion à Audiobookshelf.", e)
        is SSLException -> IOException("Erreur de certificat SSL/TLS lors de la connexion sécurisée.", e)
        else -> e
    }
}
