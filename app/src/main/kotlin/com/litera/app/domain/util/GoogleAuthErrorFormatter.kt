package com.litera.app.domain.util

import android.content.Context
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.litera.app.R
import kotlinx.coroutines.TimeoutCancellationException

object GoogleAuthErrorFormatter {

    internal fun playServicesError(code: Int?, message: String?) =
        code in listOf(17, 16, 3, 2) || message?.contains("SERVICE_INVALID") == true ||
            message?.contains("SERVICE_MISSING") == true

    internal fun playServicesMessage(code: Int?, message: String?, text: (Int) -> String): String? =
        if (playServicesError(code, message)) text(R.string.auth_err_play_services_unavailable) else null

    fun formatThrowable(
        context: Context,
        throwable: Throwable,
        sha1Hint: String = ""
    ): String {
        val ctx = context.localizedContext()
        if (throwable is TimeoutCancellationException) {
            return ctx.getString(R.string.auth_err_timeout)
        }
        val apiEx = findApiException(throwable)
        if (apiEx != null) {
            return formatStatusCode(ctx, apiEx.statusCode, apiEx.localizedMessage, sha1Hint)
        }
        val msg = throwable.localizedMessage?.takeIf { it.isNotBlank() } ?: throwable.javaClass.simpleName
        if (playServicesError(null, msg)) return ctx.getString(R.string.auth_err_play_services_unavailable)
        return ctx.getString(R.string.auth_err_generic, msg)
    }

    fun formatStatusCode(
        context: Context,
        statusCode: Int,
        rawMessage: String? = null,
        sha1Hint: String = ""
    ): String {
        val ctx = context.localizedContext()
        playServicesMessage(statusCode, rawMessage, ctx::getString)?.let { return it }
        val codeName = CommonStatusCodes.getStatusCodeString(statusCode)
        val shaSuffix = if (sha1Hint.isNotBlank()) " (package com.litera.app • SHA-1 $sha1Hint)" else ""
        return when (statusCode) {
            CommonStatusCodes.DEVELOPER_ERROR -> ctx.getString(R.string.auth_err_dev, shaSuffix)
            CommonStatusCodes.NETWORK_ERROR -> ctx.getString(R.string.auth_err_network)
            CommonStatusCodes.CANCELED, 12501 -> ctx.getString(R.string.auth_err_canceled, statusCode, codeName)
            12500 -> ctx.getString(R.string.auth_err_sign_in_failed, shaSuffix)
            CommonStatusCodes.SIGN_IN_REQUIRED -> ctx.getString(R.string.auth_err_sign_in_required)
            else -> {
                val detail = rawMessage?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
                ctx.getString(R.string.auth_err_other, statusCode, codeName, detail)
            }
        }
    }

    fun formatThrowable(throwable: Throwable, sha1Hint: String = ""): String {
        if (throwable is TimeoutCancellationException) {
            return "Délai dépassé (15 s) lors de la connexion à Google. Vérifiez votre connexion Internet et Google Play Services."
        }
        val apiEx = findApiException(throwable)
        if (apiEx != null) {
            return formatStatusCode(apiEx.statusCode, apiEx.localizedMessage, sha1Hint)
        }
        val msg = throwable.localizedMessage?.takeIf { it.isNotBlank() } ?: throwable.javaClass.simpleName
        return "Erreur connexion Google : $msg"
    }

    fun formatStatusCode(
        statusCode: Int,
        rawMessage: String? = null,
        sha1Hint: String = ""
    ): String {
        if (playServicesError(statusCode, rawMessage)) return CommonStatusCodes.getStatusCodeString(statusCode)
        val codeName = CommonStatusCodes.getStatusCodeString(statusCode)
        val shaSuffix = if (sha1Hint.isNotBlank()) " (package com.litera.app • SHA-1 $sha1Hint)" else ""
        return when (statusCode) {
            CommonStatusCodes.DEVELOPER_ERROR ->
                "Erreur Google Sign-In (code 10 : DEVELOPER_ERROR) — Vérifiez le nom du package et le SHA-1 dans Google Cloud Console$shaSuffix."
            CommonStatusCodes.NETWORK_ERROR ->
                "Erreur réseau Google (code 7 : NETWORK_ERROR) — Vérifiez votre connexion Internet."
            CommonStatusCodes.CANCELED, 12501 ->
                "Connexion annulée (code $statusCode : $codeName)."
            12500 ->
                "Échec Google Sign-In (code 12500 : SIGN_IN_FAILED) — Vérifiez l'écran de consentement OAuth et l'ajout de votre compte aux utilisateurs test dans Google Cloud Console$shaSuffix."
            CommonStatusCodes.SIGN_IN_REQUIRED ->
                "Aucun compte Google autorisé (code 4 : SIGN_IN_REQUIRED) — Ajoutez un compte Google sur l'appareil ou vérifiez le client OAuth Android."
            else -> {
                val detail = rawMessage?.takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
                "Erreur Google Sign-In (code $statusCode : $codeName)$detail"
            }
        }
    }

    private fun findApiException(t: Throwable?): ApiException? {
        var current = t
        var depth = 0
        while (current != null && depth < 6) {
            if (current is ApiException) return current
            current = current.cause
            depth++
        }
        return null
    }
}
