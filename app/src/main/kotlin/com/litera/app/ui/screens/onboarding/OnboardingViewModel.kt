package com.litera.app.ui.screens.onboarding

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.remote.drive.DriveAuthState
import com.litera.app.data.remote.drive.DriveInitResult
import com.litera.app.data.remote.drive.DriveSyncService
import com.litera.app.data.remote.drive.GoogleDriveAuthManager
import com.litera.app.domain.model.AppColorTheme
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.repository.BackupRepository
import com.litera.app.domain.util.GoogleAuthErrorFormatter
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

data class OnboardingUiState(
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val isRestoring: Boolean = false,
    val initResult: DriveInitResult? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val pendingConsentIntent: PendingIntent? = null
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val driveAuthManager: GoogleDriveAuthManager,
    private val driveSyncService: DriveSyncService,
    private val backupRepository: BackupRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState

    val colorTheme: StateFlow<AppColorTheme> = preferencesManager.colorTheme
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppColorTheme.ANTHRACITE_AMBER)

    val preferredCategories: StateFlow<Set<String>> = preferencesManager.preferredMediaCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), setOf("BOOK", "COMIC", "AUDIOBOOK"))

    fun selectColorTheme(theme: AppColorTheme) {
        viewModelScope.launch { preferencesManager.setColorTheme(theme) }
    }

    fun toggleCategory(category: BookCategory) {
        val current = preferredCategories.value
        val next = if (category.name in current) {
            if (current.size > 1) current - category.name else current
        } else {
            current + category.name
        }
        viewModelScope.launch { preferencesManager.setPreferredMediaCategories(next) }
    }

    private fun loc() = context.localizedContext()

    fun importCsvFromUri(uri: Uri, onFinished: () -> Unit) {
        viewModelScope.launch {
            val lCtx = loc()
            _uiState.update {
                it.copy(
                    isRestoring = true,
                    errorMessage = null,
                    statusMessage = lCtx.getString(R.string.onboarding_csv_in_progress)
                )
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val csv = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error(lCtx.getString(R.string.onboarding_csv_read_error))
                    backupRepository.importCsv(csv)
                }
            }
            result.fold(
                onSuccess = { importedCount ->
                    preferencesManager.setOnboardingCompleted(true)
                    _uiState.update {
                        it.copy(
                            isRestoring = false,
                            statusMessage = lCtx.resources.getQuantityString(
                                R.plurals.import_csv_success,
                                importedCount,
                                importedCount
                            )
                        )
                    }
                    onFinished()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isRestoring = false,
                            statusMessage = null,
                            errorMessage = err.localizedMessage ?: lCtx.getString(R.string.onboarding_csv_failed)
                        )
                    }
                }
            )
        }
    }

    fun signInWithGoogle(activity: Activity?, onCompleteWithoutRestore: () -> Unit) {
        if (_uiState.value.isConnecting) return
        viewModelScope.launch {
            val lCtx = loc()
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    errorMessage = null,
                    statusMessage = lCtx.getString(R.string.onboarding_google_connecting)
                )
            }
            try {
                when (val auth = driveAuthManager.requestAuthorization(activity)) {
                    is DriveAuthState.Authorized -> {
                        onGoogleAuthorized(onCompleteWithoutRestore)
                    }
                    is DriveAuthState.NeedsResolution -> {
                        _uiState.update {
                            it.copy(
                                isConnecting = false,
                                statusMessage = lCtx.getString(R.string.onboarding_google_select_account),
                                pendingConsentIntent = auth.pendingIntent
                            )
                        }
                    }
                    is DriveAuthState.Error -> {
                        _uiState.update {
                            it.copy(
                                isConnecting = false,
                                errorMessage = auth.message,
                                statusMessage = null
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isConnecting = false,
                        statusMessage = null,
                        errorMessage = GoogleAuthErrorFormatter.formatThrowable(lCtx, t, BuildConfig.SIGNING_SHA1)
                    )
                }
            }
        }
    }

    fun consumePendingConsentIntent() {
        _uiState.update { it.copy(pendingConsentIntent = null) }
    }

    fun onConsentLaunchFailed(error: Throwable) {
        val lCtx = loc()
        _uiState.update {
            it.copy(
                isConnecting = false,
                statusMessage = null,
                pendingConsentIntent = null,
                errorMessage = GoogleAuthErrorFormatter.formatThrowable(lCtx, error, BuildConfig.SIGNING_SHA1)
            )
        }
    }

    fun onGoogleConsentResult(
        activity: Activity?,
        resultCode: Int,
        data: Intent?,
        onCompleteWithoutRestore: () -> Unit
    ) {
        viewModelScope.launch {
            val lCtx = loc()
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    errorMessage = null,
                    statusMessage = lCtx.getString(R.string.onboarding_google_finalizing)
                )
            }
            try {
                when (val auth = driveAuthManager.handleIntentResult(activity, resultCode, data)) {
                    is DriveAuthState.Authorized -> {
                        onGoogleAuthorized(onCompleteWithoutRestore)
                    }
                    is DriveAuthState.Error -> {
                        _uiState.update {
                            it.copy(
                                isConnecting = false,
                                statusMessage = null,
                                errorMessage = auth.message
                            )
                        }
                    }
                    is DriveAuthState.NeedsResolution -> {
                        _uiState.update {
                            it.copy(
                                isConnecting = false,
                                statusMessage = null,
                                errorMessage = lCtx.getString(R.string.onboarding_google_incomplete)
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isConnecting = false,
                        statusMessage = null,
                        errorMessage = GoogleAuthErrorFormatter.formatThrowable(lCtx, t, BuildConfig.SIGNING_SHA1)
                    )
                }
            }
        }
    }

    private suspend fun onGoogleAuthorized(onCompleteWithoutRestore: () -> Unit) {
        val lCtx = loc()
        _uiState.update { it.copy(statusMessage = lCtx.getString(R.string.onboarding_drive_checking)) }
        val initRes = try {
            withTimeout(15_000L) {
                driveSyncService.initializeAndCheckBackup()
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }

        initRes.fold(
            onSuccess = { result ->
                if (result.hasExistingBackup) {
                    _uiState.update {
                        it.copy(
                            isConnecting = false,
                            isConnected = true,
                            initResult = result,
                            statusMessage = lCtx.getString(
                                R.string.onboarding_drive_found_named,
                                result.existingBackupName ?: lCtx.getString(R.string.app_name)
                            )
                        )
                    }
                } else {
                    preferencesManager.setOnboardingCompleted(true)
                    _uiState.update { it.copy(isConnecting = false, isConnected = true, statusMessage = null) }
                    onCompleteWithoutRestore()
                }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isConnecting = false,
                        isConnected = true,
                        statusMessage = null,
                        errorMessage = lCtx.getString(
                            R.string.onboarding_drive_inaccessible,
                            err.localizedMessage ?: err.javaClass.simpleName
                        )
                    )
                }
            }
        )
    }

    fun restoreFromDrive(onFinished: () -> Unit) {
        viewModelScope.launch {
            val lCtx = loc()
            _uiState.update {
                it.copy(
                    isRestoring = true,
                    errorMessage = null,
                    statusMessage = lCtx.getString(R.string.onboarding_restoring_books)
                )
            }
            val result = driveSyncService.restoreLibraryAndCoversFromDrive()
            result.fold(
                onSuccess = {
                    preferencesManager.setOnboardingCompleted(true)
                    _uiState.update { it.copy(isRestoring = false, statusMessage = null) }
                    onFinished()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isRestoring = false,
                            statusMessage = null,
                            errorMessage = err.localizedMessage ?: lCtx.getString(R.string.onboarding_restore_failed)
                        )
                    }
                }
            )
        }
    }

    fun finishOnboarding(onFinished: () -> Unit) {
        viewModelScope.launch {
            preferencesManager.setOnboardingCompleted(true)
            onFinished()
        }
    }
}
