package com.litera.app.data.backup

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.litera.app.BuildConfig
import com.litera.app.R
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.local.SagaDao
import com.litera.app.data.remote.drive.DriveCoverSyncSummary
import com.litera.app.data.remote.drive.DriveSyncService
import com.litera.app.data.remote.drive.GoogleDriveApi
import com.litera.app.data.remote.drive.GoogleDriveAuthManager
import com.litera.app.domain.model.Book
import com.litera.app.domain.util.localizedContext
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val bookDao: BookDao,
    private val sagaDao: SagaDao,
    private val preferencesManager: PreferencesManager,
    private val driveApi: GoogleDriveApi,
    private val driveAuthManager: GoogleDriveAuthManager,
    private val driveSyncService: DriveSyncService
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext.localizedContext()
        return try {
            val isAppOpen = inputData.getBoolean(KEY_IS_APP_OPEN, false)
            val books = bookDao.getAllBooksOnce().map { it.toDomain() }
            val sagas = sagaDao.getAllSagasOnce().map { it.toDomain() }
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
            masterFile.writeText(json, Charsets.UTF_8)

            if (shouldCreateIncrementalSnapshot(books.size)) {
                val incrementalFile = File(backupDir, "litera_inc_$timestamp.json")
                incrementalFile.writeText(json, Charsets.UTF_8)
                rotateLocalBackups(backupDir, MAX_ROTATION_FILES)
            }

            var token = driveAuthManager.getValidAccessTokenSilently()
            if (token != null) {
                var syncResult = syncToGoogleDrive(token, json, timestamp, books)
                if (syncResult.exceptionOrNull() is HttpException &&
                    (syncResult.exceptionOrNull() as HttpException).code() == 401
                ) {
                    driveAuthManager.invalidateCachedToken()
                    token = driveAuthManager.getValidAccessTokenSilently()
                    if (token != null) {
                        syncResult = syncToGoogleDrive(token, json, timestamp, books)
                    }
                }
                if (syncResult.isSuccess) {
                    val coverSummary = syncResult.getOrNull() ?: DriveCoverSyncSummary()
                    val deletedSuffix = if (coverSummary.deletedCount > 0) {
                        ctx.resources.getQuantityString(
                            R.plurals.deleted_covers_suffix,
                            coverSummary.deletedCount,
                            coverSummary.deletedCount
                        )
                    } else {
                        ""
                    }
                    preferencesManager.updateBackupProgress(
                        isSyncing = false,
                        message = ctx.getString(R.string.worker_backup_drive_ok, books.size, deletedSuffix),
                        localAt = now,
                        driveAt = now
                    )
                } else {
                    val err = syncResult.exceptionOrNull()?.localizedMessage
                        ?: ctx.getString(R.string.worker_backup_drive_error_fallback)
                    preferencesManager.updateBackupProgress(
                        isSyncing = false,
                        message = ctx.getString(R.string.worker_backup_drive_pending, books.size, err),
                        localAt = now
                    )
                }
            } else {
                preferencesManager.updateBackupProgress(
                    isSyncing = false,
                    message = ctx.getString(R.string.worker_backup_local_only, books.size),
                    localAt = now
                )
            }
            Result.success()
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
        books: List<Book>
    ): kotlin.Result<DriveCoverSyncSummary> = runCatching {
        val auth = "Bearer $accessToken"
        val rootFolderId = driveSyncService.getOrCreateUserRootFolderId(auth)
        val jsonMediaType = "application/json; charset=utf-8".toMediaType()
        val body = json.toRequestBody(jsonMediaType)

        val rootItems = driveApi.listFiles(
            authHeader = auth,
            query = "'$rootFolderId' in parents and trashed = false",
            pageSize = 50
        ).files.orEmpty()

        val backupsFolderId = driveSyncService.getOrCreateBackupsFolderId(auth, rootFolderId, rootItems)
        val coversFolderId = driveSyncService.getOrCreateCoversFolderId(auth, rootFolderId, rootItems)

        val existingBackups = driveApi.listFiles(
            authHeader = auth,
            query = "'$backupsFolderId' in parents and trashed = false",
            pageSize = 100
        ).files.orEmpty()

        val existingMaster = existingBackups.firstOrNull { it.name == MASTER_FILE_NAME }
        if (existingMaster != null) {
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
                    runCatching { driveApi.deleteFile(authHeader = auth, fileId = oldFile.id) }
                }
            }
        }

        driveSyncService.syncMissingCovers(auth, coversFolderId, books)
    }

    private suspend fun uploadNewJsonFile(
        auth: String,
        folderId: String,
        fileName: String,
        jsonContent: String
    ) {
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
        driveApi.createFile(authHeader = auth, metadata = metadataPart, media = mediaPart)
    }

    private fun rotateLocalBackups(backupDir: File, maxToKeep: Int) {
        val incrementals = backupDir.listFiles { file ->
            file.name.startsWith("litera_inc_") && file.name.endsWith(".json")
        }?.sortedByDescending { it.lastModified() }.orEmpty()

        if (incrementals.size > maxToKeep) {
            incrementals.drop(maxToKeep).forEach { it.delete() }
        }
    }

    companion object {
        const val MASTER_FILE_NAME = "litera_master_backup.json"
        const val KEY_IS_APP_OPEN = "is_app_open"
        private const val MAX_ROTATION_FILES = 10

        internal fun shouldSkipAppOpenBackup(isAppOpen: Boolean, booksCount: Int): Boolean {
            return isAppOpen && booksCount == 0
        }

        internal fun shouldCreateIncrementalSnapshot(booksCount: Int): Boolean {
            return booksCount > 0
        }
    }
}
