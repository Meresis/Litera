package com.litera.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.litera.app.data.backup.BackupRestoreHelper
import com.litera.app.data.backup.BackupScheduler
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.LiteraDatabase
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.local.SagaDao
import com.litera.app.data.remote.drive.DriveSyncService
import com.litera.app.domain.model.BackupStatusInfo
import com.litera.app.domain.model.DriveBackupFileInfo
import com.litera.app.domain.repository.BackupRepository
import com.litera.app.domain.util.BackupDiffAnalyzer
import com.litera.app.domain.util.BackupRestorePreview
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
    private val database: LiteraDatabase,
    private val bookDao: BookDao,
    private val sagaDao: SagaDao,
    private val preferencesManager: PreferencesManager,
    private val backupScheduler: BackupScheduler,
    private val driveSyncService: DriveSyncService
) : BackupRepository {

    override fun observeBackupStatus(): Flow<BackupStatusInfo> = preferencesManager.backupStatus

    override fun scheduleAppOpenBackup() = backupScheduler.scheduleAppOpenBackup()

    override fun scheduleIncrementalBackup() = backupScheduler.scheduleIncrementalBackup()

    override fun triggerManualBackupNow(forceOverwrite: Boolean) =
        backupScheduler.triggerManualBackupNow(forceOverwrite = forceOverwrite)

    override suspend fun exportJson(): String {
        val books = bookDao.getAllBooksOnce().map { it.toDomain() }
        val sagas = sagaDao.getAllSagasOnce().map { it.toDomain() }
        return BackupSerializer.toJson(books, pretty = true, sagas = sagas)
    }

    override suspend fun importJson(json: String, replaceExisting: Boolean): Int {
        val bundle = BackupSerializer.fromJsonBundle(json)
        if (bundle.books.isEmpty()) return 0
        if (replaceExisting) {
            writePreRestoreSafetySnapshot()
        }
        val restored = BackupRestoreHelper.restoreBundleToDatabase(
            sagaDao = sagaDao,
            bookDao = bookDao,
            bundle = bundle,
            replaceExisting = replaceExisting,
            runInTransaction = { block -> database.withTransaction { block() } }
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
            replaceExisting = false,
            runInTransaction = { block -> database.withTransaction { block() } }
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
            replaceExisting = false,
            runInTransaction = { block -> database.withTransaction { block() } }
        )
        backupScheduler.scheduleIncrementalBackup()
        return restored.size
    }

    private suspend fun writePreRestoreSafetySnapshot() {
        val existingBooks = bookDao.getAllBooksOnce().map { it.toDomain() }
        if (existingBooks.isEmpty()) return
        val existingSagas = sagaDao.getAllSagasOnce().map { it.toDomain() }
        val json = BackupSerializer.toJson(existingBooks, pretty = false, sagas = existingSagas)
        val safetyFile = File(File(context.filesDir, "backups"), "litera_pre_restore_safety.json")
        BackupSerializer.writeTextAtomically(safetyFile, json)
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

    override suspend fun previewDriveRestore(backupFileId: String?): Result<BackupRestorePreview> {
        return driveSyncService.previewDriveBackup(backupFileId)
    }

    override suspend fun previewZipRestore(
        inputStream: InputStream,
        sourceLabel: String
    ): Result<BackupRestorePreview> {
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val bundle = BackupSerializer.readZipJsonOnly(inputStream)
                val currentBooks = bookDao.getAllBooksOnce().map { it.toDomain() }
                BackupDiffAnalyzer.computePreview(
                    currentBooks = currentBooks,
                    incomingBooks = bundle.books,
                    incomingSagaCount = bundle.sagas.size,
                    sourceLabel = sourceLabel,
                    replaceExisting = false
                ).copy(archiveExportedAt = bundle.exportedAt)
            }
        }
    }
}
