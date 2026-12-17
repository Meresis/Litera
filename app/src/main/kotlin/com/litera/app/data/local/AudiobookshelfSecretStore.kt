package com.litera.app.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

object AudiobookshelfOriginNormalizer {
    fun extractOrigin(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()?.takeIf { it == "http" || it == "https" } ?: return null
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val port = uri.port
        val includePort = port > 0 &&
            !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))
        return if (includePort) "$scheme://$host:$port" else "$scheme://$host"
    }
}

interface AudiobookshelfSecretStore {
    fun getApiKey(): String?
    fun setApiKey(apiKey: String?): Result<Unit>
    fun hasApiKey(): Boolean
    fun getBoundOrigin(): String? = null
    fun setApiKeyForOrigin(apiKey: String?, origin: String?): Result<Unit> = setApiKey(apiKey)
}

/**
 * Stockage local chiffré de la clé API Audiobookshelf via AndroidKeyStore (AES-256-GCM).
 * La clé n'est jamais écrite en clair sur disque ni exportée dans les sauvegardes JSON/CSV/Drive.
 */
@Singleton
class AndroidKeystoreAudiobookshelfSecretStore @Inject constructor(
    @ApplicationContext private val context: Context
) : AudiobookshelfSecretStore {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    override fun getApiKey(): String? {
        val raw = prefs.getString(KEY_ENCRYPTED_API_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val parts = raw.split(":")
        if (parts.size != 2) return null
        return runCatching {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8).trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    override fun getBoundOrigin(): String? {
        return prefs.getString(KEY_BOUND_ORIGIN, null)?.trim()?.takeIf { it.isNotEmpty() }
    }

    override fun setApiKey(apiKey: String?): Result<Unit> = setApiKeyForOrigin(apiKey, getBoundOrigin())

    override fun setApiKeyForOrigin(apiKey: String?, origin: String?): Result<Unit> {
        val clean = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        if (clean == null) {
            val committed = prefs.edit()
                .remove(KEY_ENCRYPTED_API_TOKEN)
                .remove(KEY_BOUND_ORIGIN)
                .commit()
            return if (committed) {
                Result.success(Unit)
            } else {
                Result.failure(IllegalStateException("Impossible d'effacer la clé API chiffrée."))
            }
        }
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
            val ivB64 = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val cipherB64 = Base64.encodeToString(
                cipher.doFinal(clean.toByteArray(StandardCharsets.UTF_8)),
                Base64.NO_WRAP
            )
            val encoded = "$ivB64:$cipherB64"
            val editor = prefs.edit().putString(KEY_ENCRYPTED_API_TOKEN, encoded)
            val cleanOrigin = origin?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanOrigin != null) {
                editor.putString(KEY_BOUND_ORIGIN, cleanOrigin)
            } else {
                editor.remove(KEY_BOUND_ORIGIN)
            }
            if (!editor.commit()) {
                error("Échec d'enregistrement sécurisé de la clé API Audiobookshelf.")
            }
        }
    }

    override fun hasApiKey(): Boolean = !getApiKey().isNullOrBlank()

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "litera_abs_api_key_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val PREFS_NAME = "litera_abs_secure_prefs"
        const val KEY_ENCRYPTED_API_TOKEN = "abs_api_token_enc"
        const val KEY_BOUND_ORIGIN = "abs_api_token_origin"
    }
}
