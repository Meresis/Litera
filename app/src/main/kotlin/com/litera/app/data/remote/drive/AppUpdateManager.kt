package com.litera.app.data.remote.drive

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.data.local.PreferencesManager
import com.litera.app.domain.util.GitHubReleaseParser
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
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
    data class Downloading(
        val version: String,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState()
    data class ReadyToInstall(
        val version: String,
        val apkFile: File
    ) : UpdateUiState()
    data class UpToDate(val currentVersion: String) : UpdateUiState()
    data class Error(val message: String) : UpdateUiState()
}

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gitHubReleasesApi: GitHubReleasesApi,
    private val preferencesManager: PreferencesManager,
    private val okHttpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState

    private var downloadJob: Job? = null

    fun cleanupOldApks() {
        scope.launch {
            runCatching {
                val updatesDir = File(context.cacheDir, UPDATES_DIR)
                if (updatesDir.exists()) {
                    updatesDir.listFiles()?.forEach { file ->
                        if (file.isFile) file.delete()
                    }
                }
            }
        }
    }

    fun checkForUpdates(isManual: Boolean) {
        if (_updateState.value is UpdateUiState.Downloading) return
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

    fun postponeUpdate(version: String) {
        scope.launch {
            val until = System.currentTimeMillis() + POSTPONE_DURATION_MILLIS
            preferencesManager.postponeUpdateUntil(version, until)
        }
        dismiss()
    }

    fun startDownload(available: UpdateUiState.Available) {
        downloadJob?.cancel()
        downloadJob = scope.launch {
            _updateState.value = UpdateUiState.Downloading(
                version = available.version,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = available.sizeBytes
            )

            val ctx = context.localizedContext()
            if (!OtaApkVerifier.isAllowedDownloadUrl(available.downloadUrl)) {
                _updateState.value = UpdateUiState.Error(ctx.getString(R.string.update_untrusted_url))
                return@launch
            }

            val updatesDir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
            val partFile = File(updatesDir, "${available.fileName}.part")
            val finalFile = File(updatesDir, available.fileName)
            if (partFile.exists()) partFile.delete()
            if (finalFile.exists()) finalFile.delete()

            val result = runCatching {
                val request = Request.Builder()
                    .url(available.downloadUrl)
                    .header("Accept", "application/octet-stream")
                    .build()

                downloadClient.newCall(request).execute().use { response ->
                    if (!OtaApkVerifier.isAllowedDownloadUrl(response.request.url.toString())) {
                        error(ctx.getString(R.string.update_untrusted_url))
                    }
                    if (!response.isSuccessful) {
                        error(ctx.getString(R.string.update_download_http_error, response.code))
                    }
                    val body = response.body ?: error(ctx.getString(R.string.update_download_empty_body))
                    val total = body.contentLength().takeIf { it > 0L } ?: available.sizeBytes

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastEmitAt = 0L
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmitAt >= 120L || (total > 0L && downloaded >= total)) {
                                    lastEmitAt = now
                                    val progress = if (total > 0L) {
                                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                    } else 0f
                                    _updateState.value = UpdateUiState.Downloading(
                                        version = available.version,
                                        progress = progress,
                                        downloadedBytes = downloaded,
                                        totalBytes = total
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                }
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                OtaApkVerifier.verifyDownloadedApk(
                    context = context,
                    apkFile = finalFile,
                    expectedSizeBytes = available.sizeBytes,
                    expectedSha256Hex = available.sha256
                ).onFailure { err ->
                    finalFile.delete()
                    throw err
                }
                finalFile
            }

            result.fold(
                onSuccess = { apk ->
                    _updateState.value = UpdateUiState.ReadyToInstall(available.version, apk)
                },
                onFailure = { err ->
                    partFile.delete()
                    if (err !is CancellationException) {
                        _updateState.value = UpdateUiState.Error(
                            err.localizedMessage ?: ctx.getString(R.string.update_download_failed)
                        )
                    }
                }
            )
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        cleanupOldApks()
        _updateState.value = UpdateUiState.Idle
    }

    fun dismiss() {
        if (_updateState.value !is UpdateUiState.Downloading) {
            _updateState.value = UpdateUiState.Idle
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun buildManageUnknownSourcesIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
    }

    fun buildInstallIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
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
