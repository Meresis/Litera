package com.litera.app.data.remote.drive

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.data.local.PreferencesManager
import com.litera.app.domain.util.GitHubReleaseParser
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data class Available(
        val version: String,
        val downloadUrl: String,
        val fileName: String,
        val sizeBytes: Long,
        val changelog: String = "",
        val sha256: String? = null
    ) : UpdateUiState()
    data class UpToDate(val currentVersion: String) : UpdateUiState()
    data class Error(val message: String) : UpdateUiState()
}

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gitHubReleasesApi: GitHubReleasesApi,
    private val preferencesManager: PreferencesManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState

    fun cleanupOldApks() {
        scope.launch {
            runCatching {
                val updatesDir = File(context.cacheDir, UPDATES_DIR)
                if (updatesDir.exists()) {
                    updatesDir.deleteRecursively()
                }
            }
        }
    }

    fun checkForUpdates(isManual: Boolean) {
        if (_updateState.value is UpdateUiState.Checking) return
        scope.launch {
            val ctx = context.localizedContext()
            if (!hasNetworkConnection()) {
                if (isManual) {
                    _updateState.value = UpdateUiState.Error(ctx.getString(R.string.update_no_internet))
                }
                return@launch
            }

            val now = System.currentTimeMillis()
            val (lastAutoCheckAt, postponedUntilAt) = runCatching {
                preferencesManager.getUpdateTimingState()
            }.getOrDefault(0L to 0L)

            // Cache de 2h pour la vérification automatique au démarrage (ignoré par le bouton manuel)
            if (!isManual && lastAutoCheckAt > 0L && (now - lastAutoCheckAt) < AUTO_CHECK_CACHE_MILLIS) {
                return@launch
            }

            if (isManual) {
                _updateState.value = UpdateUiState.Checking
            }

            val releaseResult = runCatching {
                val rawJson = gitHubReleasesApi.getLatestReleaseRaw()
                if (!isManual) {
                    preferencesManager.recordAutoUpdateCheckAt(now)
                }
                val parsed = GitHubReleaseParser.parseLatestReleaseJson(rawJson)
                GitHubReleaseParser.findAvailableUpdate(parsed, BuildConfig.VERSION_NAME)
            }

            releaseResult.fold(
                onSuccess = { release ->
                    val apkAsset = release?.apkAsset
                    if (release != null && apkAsset != null) {
                        preferencesManager.setAvailableUpdateVersion(release.version)
                        if (isManual || now >= postponedUntilAt) {
                            _updateState.value = UpdateUiState.Available(
                                version = release.version,
                                downloadUrl = apkAsset.downloadUrl,
                                fileName = apkAsset.name,
                                sizeBytes = apkAsset.sizeBytes,
                                changelog = release.changelog,
                                sha256 = apkAsset.sha256
                            )
                        }
                    } else {
                        preferencesManager.setAvailableUpdateVersion(null)
                        if (isManual) {
                            _updateState.value = UpdateUiState.UpToDate(BuildConfig.VERSION_NAME)
                        }
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    if (isManual) {
                        _updateState.value = UpdateUiState.Error(
                            ctx.getString(
                                R.string.update_check_failed,
                                err.localizedMessage ?: ctx.getString(R.string.update_network_error)
                            )
                        )
                    }
                }
            )
        }
    }

    fun openReleaseInBrowser(available: UpdateUiState.Available): Boolean {
        val ctx = context.localizedContext()
        if (!OtaApkVerifier.isAllowedDownloadUrl(available.downloadUrl)) {
            _updateState.value = UpdateUiState.Error(ctx.getString(R.string.update_untrusted_url))
            return false
        }
        val opened = runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(available.downloadUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.isSuccess
        if (opened) {
            dismiss()
        } else {
            _updateState.value = UpdateUiState.Error(ctx.getString(R.string.settings_open_link_failed))
        }
        return opened
    }

    fun postponeUpdate(version: String) {
        scope.launch {
            val until = System.currentTimeMillis() + POSTPONE_DURATION_MILLIS
            preferencesManager.postponeUpdateUntil(version, until)
        }
        dismiss()
    }

    fun dismiss() {
        _updateState.value = UpdateUiState.Idle
    }

    private fun hasNetworkConnection(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        private const val UPDATES_DIR = "updates"
        const val AUTO_CHECK_CACHE_MILLIS = 2L * 60L * 60L * 1000L // 2h
        const val POSTPONE_DURATION_MILLIS = 24L * 60L * 60L * 1000L // 24h
    }
}
