package com.litera.app.data.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.litera.app.R
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.LiteraDatabase
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.local.SagaDao
import com.litera.app.data.remote.drive.DriveCoverSyncSummary
import com.litera.app.data.remote.drive.DriveFileItem
import com.litera.app.data.remote.drive.DriveSyncService
import com.litera.app.data.remote.drive.GoogleDriveApi
import com.litera.app.data.remote.drive.GoogleDriveAuthManager
import com.litera.app.domain.model.Book
import com.litera.app.domain.util.localizedContext
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val database: LiteraDatabase,
    private val bookDao: BookDao,
    private val sagaDao: SagaDao,
    private val preferencesManager: PreferencesManager,
    private val backupScheduler: BackupScheduler,
    private val driveApi: GoogleDriveApi,
    private val driveAuthManager: GoogleDriveAuthManager,
    private val driveSyncService: DriveSyncService
) : CoroutineWorker(appContext, workerParams) {

    private sealed class DriveSyncOutcome {
        data class Success(
            val coverSummary: DriveCoverSyncSummary,
            val updatedMasterModified: String?
        ) : DriveSyncOutcome()

        data class BlockedConflict(val message: String) : DriveSyncOutcome()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val channelId = BACKUP_CHANNEL_ID
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null && nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        channelId,
                        applicationContext.getString(R.string.app_name),
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
        }
        val lCtx = applicationContext.localizedContext()
        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(lCtx.getString(R.string.app_name))
            .setContentText(lCtx.getString(R.string.worker_backup_running))
            .setOngoing(true)
            .setSilent(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(BACKUP_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(BACKUP_NOTIFICATION_ID, notification)
        }
    }

    override suspend fun doWork(): Result {
        val ctx = applicationContext.localizedContext()
        return try {
            val isAppOpen = inputData.getBoolean(KEY_IS_APP_OPEN, false)
            val forceOverwrite = inputData.getBoolean(KEY_FORCE_OVERWRITE, false)
            val isRetryPending = inputData.getBoolean(KEY_RETRY_PENDING_DRIVE, false)

            val (books, sagas) = database.withTransaction {
                bookDao.getAllBooksOnce().map { it.toDomain() } to
                    sagaDao.getAllSagasOnce().map { it.toDomain() }
            }
            if (shouldSkipAppOpenBackup(isAppOpen, books.size)) {
                return Result.success()
            }

            preferencesManager.updateBackupProgress(
                isSyncing = true,
                message = ctx.getString(R.string.worker_backup_running)
            )

            val json = BackupSerializer.toJson(books, pretty = false, sagas = sagas)
            val now = System.currentTimeMillis()
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))

            val backupDir = File(applicationContext.filesDir, "backups").apply { mkdirs() }
            val masterFile = File(backupDir, MASTER_FILE_NAME)
            BackupSerializer.writeTextAtomically(masterFile, json)

            if (shouldCreateIncrementalSnapshot(books.size)) {
                val incrementalFile = File(backupDir, "litera_inc_$timestamp.json")
                BackupSerializer.writeTextAtomically(incrementalFile, json)
                rotateLocalBackups(backupDir, MAX_ROTATION_FILES)
            }

            if (!preferencesManager.isDriveConnectedOnce()) {
                preferencesManager.updateDriveSyncMetadata(isPending = false)
                preferencesManager.updateBackupProgress(
                    isSyncing = false,
                    message = ctx.getString(R.string.worker_backup_local_only, books.size),
                    localAt = now
                )
                return Result.success()
            }

            var token = driveAuthManager.getValidAccessTokenSilently()
            if (token != null) {
                var syncResult = syncToGoogleDrive(token, json, timestamp, books, forceOverwrite, ctx)
                val firstErr = syncResult.exceptionOrNull()
                if (firstErr is HttpException && firstErr.code() == 401) {
                    driveAuthManager.invalidateCachedToken()
                    token = driveAuthManager.getValidAccessTokenSilently()
                    if (token != null) {
                        syncResult = syncToGoogleDrive(token, json, timestamp, books, forceOverwrite, ctx)
                    }
                }
                syncResult.fold(
                    onSuccess = { outcome ->
                        when (outcome) {
                            is DriveSyncOutcome.Success -> {
                                preferencesManager.updateDriveSyncMetadata(
                                    masterModified = outcome.updatedMasterModified,
                                    bookCount = books.size,
                                    isPending = false,
                                    clearConflict = true
                                )
                                val deletedSuffix = if (outcome.coverSummary.deletedCount > 0) {
                                    ctx.resources.getQuantityString(
                                        R.plurals.deleted_covers_suffix,
                                        outcome.coverSummary.deletedCount,
                                        outcome.coverSummary.deletedCount
                                    )
                                } else {
                                    ""
                                }
                                preferencesManager.updateBackupProgress(
                                    isSyncing = false,
                                    message = ctx.getString(
                                        R.string.worker_backup_drive_ok,
                                        books.size,
                                        deletedSuffix
                                    ),
                                    localAt = now,
                                    driveAt = now
                                )
                            }
                            is DriveSyncOutcome.BlockedConflict -> {
                                preferencesManager.updateDriveSyncMetadata(
                                    isPending = false,
                                    conflictMessage = outcome.message
                                )
                                preferencesManager.updateBackupProgress(
                                    isSyncing = false,
                                    message = outcome.message,
                                    localAt = now
                                )
                            }
                        }
                    },
                    onFailure = { t ->
                        val err = t.localizedMessage ?: ctx.getString(R.string.worker_backup_drive_error_fallback)
                        preferencesManager.updateDriveSyncMetadata(isPending = true)
                        preferencesManager.updateBackupProgress(
                            isSyncing = false,
                            message = ctx.getString(R.string.worker_backup_drive_pending, books.size, err),
                            localAt = now
                        )
                        if (isTransientDriveFailure(t)) {
                            if (isRetryPending) {
                                return Result.retry()
                            } else {
                                backupScheduler.schedulePendingDriveRetry()
                            }
                        }
                    }
                )
            } else {
                preferencesManager.updateDriveSyncMetadata(isPending = true)
                preferencesManager.updateBackupProgress(
                    isSyncing = false,
                    message = ctx.getString(
                        R.string.worker_backup_drive_pending,
                        books.size,
                        ctx.getString(R.string.drive_session_expired)
                    ),
                    localAt = now
                )
            }
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            preferencesManager.updateBackupProgress(
                isSyncing = false,
                message = ctx.getString(
                    R.string.worker_backup_error,
                    t.localizedMessage ?: ctx.getString(R.string.error_unknown)
                )
            )
            Result.retry()
        }
    }

    private suspend fun syncToGoogleDrive(
        accessToken: String,
        json: String,
        timestamp: String,
        books: List<Book>,
        forceOverwrite: Boolean,
        ctx: Context
    ): kotlin.Result<DriveSyncOutcome> {
        return try {
            val auth = "Bearer $accessToken"
            val rootFolderId = driveSyncService.getOrCreateUserRootFolderId(auth)
            val jsonMediaType = "application/json; charset=utf-8".toMediaType()
            val body = json.toRequestBody(jsonMediaType)

            val rootItems = driveSyncService.listAllFiles(
                auth = auth,
                query = "'$rootFolderId' in parents and trashed = false",
                pageSize = 1000
            )

            val backupsFolderId = driveSyncService.getOrCreateBackupsFolderId(auth, rootFolderId, rootItems)
            val coversFolderId = driveSyncService.getOrCreateCoversFolderId(auth, rootFolderId, rootItems)

            val existingBackups = driveSyncService.listAllFiles(
                auth = auth,
                query = "'$backupsFolderId' in parents and trashed = false",
                pageSize = 1000
            )

            val existingMaster = existingBackups.firstOrNull { it.name == MASTER_FILE_NAME }
            if (existingMaster != null) {
                val meta = preferencesManager.getDriveSyncMetadata()
                when (
                    evaluateMasterOverwriteGuard(
                        lastKnownMasterModified = meta.lastKnownMasterModified,
                        remoteMasterModified = existingMaster.modifiedTime,
                        lastKnownBookCount = meta.lastKnownBookCount,
                        currentBookCount = books.size,
                        forceOverwrite = forceOverwrite
                    )
                ) {
                    MasterOverwriteDecision.ALLOW -> Unit
                    MasterOverwriteDecision.BLOCK_REMOTE_MODIFIED -> {
                        return kotlin.Result.success(
                            DriveSyncOutcome.BlockedConflict(
                                ctx.getString(R.string.worker_backup_drive_conflict)
                            )
                        )
                    }
                    MasterOverwriteDecision.BLOCK_UNEXPECTED_DROP -> {
                        return kotlin.Result.success(
                            DriveSyncOutcome.BlockedConflict(
                                ctx.getString(
                                    R.string.worker_backup_drive_drop_guard,
                                    books.size,
                                    meta.lastKnownBookCount
                                )
                            )
                        )
                    }
                }
            }

            val updatedMaster: DriveFileItem = if (existingMaster != null) {
                driveApi.updateFileMedia(authHeader = auth, fileId = existingMaster.id, media = body)
            } else {
                uploadNewJsonFile(auth, backupsFolderId, MASTER_FILE_NAME, json)
            }

            if (shouldCreateIncrementalSnapshot(books.size)) {
                uploadNewJsonFile(auth, backupsFolderId, "litera_inc_$timestamp.json", json)

                val incrementals = existingBackups
                    .filter { it.name.startsWith("litera_inc_") && it.name.endsWith(".json") }
                    .sortedByDescending { it.modifiedTime ?: it.name }
                if (incrementals.size > MAX_ROTATION_FILES - 1) {
                    incrementals.drop(MAX_ROTATION_FILES - 1).forEach { oldFile ->
                        try {
                            driveApi.deleteFile(authHeader = auth, fileId = oldFile.id)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                        }
                    }
                }
            }

            val coverSummary = driveSyncService.syncMissingCovers(auth, coversFolderId, books)
            kotlin.Result.success(
                DriveSyncOutcome.Success(
                    coverSummary = coverSummary,
                    updatedMasterModified = updatedMaster.modifiedTime
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            kotlin.Result.failure(t)
        }
    }

    private suspend fun uploadNewJsonFile(
        auth: String,
        folderId: String,
        fileName: String,
        jsonContent: String
    ): DriveFileItem {
        val metadataJson = """{"name":"$fileName","parents":["$folderId"],"mimeType":"application/json"}"""
        val metadataPart = MultipartBody.Part.createFormData(
            "metadata",
            null,
            metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType())
        )
        val mediaPart = MultipartBody.Part.createFormData(
            "file",
            fileName,
            jsonContent.toRequestBody("application/json; charset=utf-8".toMediaType())
        )
        return driveApi.createFile(authHeader = auth, metadata = metadataPart, media = mediaPart)
    }

    private fun rotateLocalBackups(backupDir: File, maxToKeep: Int) {
        val incrementals = backupDir.listFiles { file ->
            file.name.startsWith("litera_inc_") && file.name.endsWith(".json")
        }?.sortedByDescending { it.lastModified() }.orEmpty()

        if (incrementals.size > maxToKeep) {
            incrementals.drop(maxToKeep).forEach { it.delete() }
        }
    }

    internal enum class MasterOverwriteDecision {
        ALLOW,
        BLOCK_REMOTE_MODIFIED,
        BLOCK_UNEXPECTED_DROP
    }

    companion object {
        const val MASTER_FILE_NAME = "litera_master_backup.json"
        const val KEY_IS_APP_OPEN = "is_app_open"
        const val KEY_FORCE_OVERWRITE = "force_overwrite"
        const val KEY_RETRY_PENDING_DRIVE = "retry_pending_drive"
        private const val MAX_ROTATION_FILES = 10
        private const val BACKUP_CHANNEL_ID = "litera_backup_sync"
        private const val BACKUP_NOTIFICATION_ID = 4101

        internal fun shouldSkipAppOpenBackup(isAppOpen: Boolean, booksCount: Int): Boolean {
            return isAppOpen && booksCount == 0
        }

        internal fun shouldCreateIncrementalSnapshot(booksCount: Int): Boolean {
            return booksCount > 0
        }

        internal fun evaluateMasterOverwriteGuard(
            lastKnownMasterModified: String?,
            remoteMasterModified: String?,
            lastKnownBookCount: Int,
            currentBookCount: Int,
            forceOverwrite: Boolean
        ): MasterOverwriteDecision {
            if (forceOverwrite) return MasterOverwriteDecision.ALLOW
            if (!lastKnownMasterModified.isNullOrBlank() &&
                !remoteMasterModified.isNullOrBlank() &&
                remoteMasterModified != lastKnownMasterModified
            ) {
                return MasterOverwriteDecision.BLOCK_REMOTE_MODIFIED
            }
            if (lastKnownBookCount >= 5 && currentBookCount < (lastKnownBookCount / 2)) {
                return MasterOverwriteDecision.BLOCK_UNEXPECTED_DROP
            }
            return MasterOverwriteDecision.ALLOW
        }

        internal fun isTransientDriveFailure(error: Throwable): Boolean {
            return when (error) {
                is IOException -> true
                is HttpException -> error.code() == 429 || error.code() in 500..599
                else -> false
            }
        }
    }
}
