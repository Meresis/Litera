package com.litera.app.data.remote.drive

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.data.backup.BackupScheduler
import com.litera.app.data.local.PreferencesManager
import com.litera.app.domain.util.GoogleAuthErrorFormatter
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed class DriveAuthState {
    data class Authorized(val accessToken: String) : DriveAuthState()
    data class NeedsResolution(val pendingIntent: PendingIntent) : DriveAuthState()
    data class Error(val message: String) : DriveAuthState()
}

@Singleton
class GoogleDriveAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesManager: PreferencesManager,
    private val backupScheduler: BackupScheduler
) {
    private val driveScope = Scope("https://www.googleapis.com/auth/drive")

    @Volatile
    private var cachedToken: String? = null

    suspend fun requestAuthorization(activity: Activity? = null): DriveAuthState {
        return try {
            val client = if (activity != null) {
                Identity.getAuthorizationClient(activity)
            } else {
                Identity.getAuthorizationClient(context)
            }
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(driveScope))
                .build()
            val result = withTimeout(AUTH_TIMEOUT_MS) {
                client.authorize(request).await()
            }
            handleAuthorizationResult(result)
        } catch (t: TimeoutCancellationException) {
            DriveAuthState.Error(GoogleAuthErrorFormatter.formatThrowable(context, t, BuildConfig.SIGNING_SHA1))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            DriveAuthState.Error(GoogleAuthErrorFormatter.formatThrowable(context, t, BuildConfig.SIGNING_SHA1))
        }
    }

    suspend fun handleIntentResult(
        activity: Activity?,
        resultCode: Int,
        data: Intent?
    ): DriveAuthState {
        val client = if (activity != null) {
            Identity.getAuthorizationClient(activity)
        } else {
            Identity.getAuthorizationClient(context)
        }

        if (resultCode != Activity.RESULT_OK) {
            if (data != null) {
                try {
                    val result = client.getAuthorizationResultFromIntent(data)
                    if (!result.accessToken.isNullOrBlank()) {
                        return handleAuthorizationResult(result)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    return DriveAuthState.Error(
                        GoogleAuthErrorFormatter.formatThrowable(context, t, BuildConfig.SIGNING_SHA1)
                    )
                }
            }
            return DriveAuthState.Error(
                context.localizedContext().getString(
                    R.string.drive_auth_cancelled_detailed,
                    resultCode,
                    BuildConfig.APPLICATION_ID,
                    BuildConfig.SIGNING_SHA1
                )
            )
        }

        return try {
            val result = client.getAuthorizationResultFromIntent(data)
            handleAuthorizationResult(result)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            DriveAuthState.Error(GoogleAuthErrorFormatter.formatThrowable(context, t, BuildConfig.SIGNING_SHA1))
        }
    }

    suspend fun getValidAccessTokenSilently(): String? {
        if (!preferencesManager.isDriveConnectedOnce()) return null
        cachedToken?.let { return it }
        return when (val state = requestAuthorization(activity = null)) {
            is DriveAuthState.Authorized -> state.accessToken
            else -> null
        }
    }

    fun invalidateCachedToken() {
        cachedToken = null
    }

    suspend fun disconnect() {
        cachedToken = null
        backupScheduler.cancelPendingDriveWork()
        preferencesManager.setDriveAccount(connected = false, email = null)
        preferencesManager.clearDriveSyncMetadata()
    }

    private suspend fun handleAuthorizationResult(result: AuthorizationResult): DriveAuthState {
        val ctx = context.localizedContext()
        if (result.hasResolution()) {
            val pendingIntent = result.pendingIntent
            return if (pendingIntent != null) {
                DriveAuthState.NeedsResolution(pendingIntent)
            } else {
                DriveAuthState.Error(ctx.getString(R.string.drive_auth_consent_null))
            }
        }
        val token = result.accessToken
        return if (!token.isNullOrBlank()) {
            cachedToken = token
            val email = result.toGoogleSignInAccount()?.email ?: ctx.getString(R.string.drive_auth_default_account)
            preferencesManager.setDriveAccount(connected = true, email = email)
            DriveAuthState.Authorized(token)
        } else {
            DriveAuthState.Error(ctx.getString(R.string.drive_auth_empty_token))
        }
    }

    companion object {
        private const val AUTH_TIMEOUT_MS = 15_000L
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { result ->
        if (cont.isActive) cont.resume(result)
    }
    addOnFailureListener { exception ->
        if (cont.isActive) cont.resumeWithException(exception)
    }
    addOnCanceledListener {
        if (cont.isActive) {
            cont.resumeWithException(IllegalStateException("Requête Google Play Services annulée."))
        }
    }
}
