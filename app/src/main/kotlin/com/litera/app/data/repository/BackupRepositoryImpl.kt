package com.litera.app.data.repository

import android.content.Context
import com.litera.app.data.backup.BackupRestoreHelper
import com.litera.app.data.backup.BackupScheduler
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.local.SagaDao
import com.litera.app.data.remote.drive.DriveSyncService
import com.litera.app.domain.model.BackupStatusInfo
import com.litera.app.domain.model.DriveBackupFileInfo
import com.litera.app.domain.repository.BackupRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bookDao: BookDao,
    private val sagaDao: SagaDao,
    private val preferencesManager: PreferencesManager,
    private val backupScheduler: BackupScheduler,
    private val driveSyncService: DriveSyncService
) : BackupRepository {

    override fun observeBackupStatus(): Flow<BackupStatusInfo> = preferencesManager.backupStatus

    override fun scheduleAppOpenBackup() = backupScheduler.scheduleAppOpenBackup()

    override fun scheduleIncrementalBackup() = backupScheduler.scheduleIncrementalBackup()

    override fun triggerManualBackupNow() = backupScheduler.triggerManualBackupNow()

    override suspend fun exportJson(): String {
        val books = bookDao.getAllBooksOnce().map { it.toDomain() }
        val sagas = sagaDao.getAllSagasOnce().map { it.toDomain() }
        return BackupSerializer.toJson(books, pretty = true, sagas = sagas)
    }

    override suspend fun importJson(json: String, replaceExisting: Boolean): Int {
        val bundle = BackupSerializer.fromJsonBundle(json)
        if (bundle.books.isEmpty()) return 0
        val restored = BackupRestoreHelper.restoreBundleToDatabase(
            sagaDao = sagaDao,
            bookDao = bookDao,
            bundle = bundle,
            replaceExisting = replaceExisting
        )
        backupScheduler.scheduleIncrementalBackup()
        return restored.size
    }

    override suspend fun exportCsv(): String {
        val books = bookDao.getAllBooksOnce().map { it.toDomain() }
        return BackupSerializer.toCsv(books)
    }

    override suspend fun importCsv(csv: String): Int {
        val books = BackupSerializer.fromCsv(csv)
        if (books.isEmpty()) return 0
        val restored = BackupRestoreHelper.restoreBundleToDatabase(
            sagaDao = sagaDao,
            bookDao = bookDao,
            bundle = com.litera.app.data.backup.LiteraBackupBundle(books = books),
            replaceExisting = false
        )
        backupScheduler.scheduleIncrementalBackup()
        return restored.size
    }

    override suspend fun exportZipToStream(outputStream: OutputStream) {
        val books = bookDao.getAllBooksOnce().map { it.toDomain() }
        val sagas = sagaDao.getAllSagasOnce().map { it.toDomain() }
        BackupSerializer.writeZipArchive(books, outputStream, sagas = sagas)
    }

    override suspend fun importZipFromStream(inputStream: InputStream): Int {
        val coversDir = File(context.filesDir, "covers")
        val bundle = BackupSerializer.readZipBundle(inputStream, coversDir)
        if (bundle.books.isEmpty()) return 0
        val restored = BackupRestoreHelper.restoreBundleToDatabase(
            sagaDao = sagaDao,
            bookDao = bookDao,
            bundle = bundle,
            replaceExisting = false
        )
        backupScheduler.scheduleIncrementalBackup()
        return restored.size
    }

    override suspend fun listAvailableDriveBackups(): Result<List<DriveBackupFileInfo>> {
        return driveSyncService.listAvailableDriveBackups()
    }

    override suspend fun restoreLatestFromDrive(backupFileId: String?): Result<Int> {
        val result = driveSyncService.restoreLibraryAndCoversFromDrive(backupFileId)
        if (result.getOrDefault(0) > 0) {
            backupScheduler.scheduleIncrementalBackup()
        }
        return result
    }
}
