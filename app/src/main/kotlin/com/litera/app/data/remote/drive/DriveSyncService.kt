package com.litera.app.data.remote.drive

import android.content.Context
import com.litera.app.R
import com.litera.app.data.backup.BackupRestoreHelper
import com.litera.app.domain.util.localizedContext
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.backup.BackupWorker
import com.litera.app.data.backup.LiteraBackupBundle
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.local.SagaDao
import com.litera.app.data.remote.CoverDownloadManager
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.DriveBackupFileInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class DriveInitResult(
    val coversFolderId: String,
    val hasExistingBackup: Boolean,
    val existingBackupName: String? = null,
    val userRootFolderId: String = "",
    val backupsFolderId: String = ""
)

data class DriveCoverSyncSummary(
    val uploadedCount: Int = 0,
    val deletedCount: Int = 0
)

@Singleton
class DriveSyncService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val driveApi: GoogleDriveApi,
    private val driveAuthManager: GoogleDriveAuthManager,
    private val bookDao: BookDao,
    private val sagaDao: SagaDao,
    private val preferencesManager: PreferencesManager,
    private val coverDownloadManager: CoverDownloadManager
) {
    private suspend fun <T> withValidAuth(
        notConnectedMessage: String = context.localizedContext().getString(R.string.drive_not_authenticated),
        block: suspend (String) -> T
    ): T {
        val token = driveAuthManager.getValidAccessTokenSilently()
            ?: error(notConnectedMessage)
        return try {
            block("Bearer $token")
        } catch (e: HttpException) {
            if (e.code() != 401) throw e
            driveAuthManager.invalidateCachedToken()
            val refreshed = driveAuthManager.getValidAccessTokenSilently()
                ?: error(context.localizedContext().getString(R.string.drive_session_expired))
            block("Bearer $refreshed")
        }
    }

    suspend fun getOrCreateUserRootFolderId(auth: String): String {
        val query = buildUserRootFolderQuery()
        val existing = driveApi.listFiles(
            authHeader = auth,
            query = query,
            pageSize = 10
        ).files.orEmpty().firstOrNull { it.name == USER_ROOT_FOLDER_NAME }

        val folderId = existing?.id
            ?: createFolder(auth, parentId = "root", name = USER_ROOT_FOLDER_NAME).id
        preferencesManager.setUserDriveFolderId(folderId)
        return folderId
    }

    suspend fun initializeAndCheckBackup(): Result<DriveInitResult> = withContext(Dispatchers.IO) {
        try {
            val result = withValidAuth { auth ->
                val rootId = getOrCreateUserRootFolderId(auth)
                val rootItems = driveApi.listFiles(
                    authHeader = auth,
                    query = "'$rootId' in parents and trashed = false",
                    pageSize = 100
                ).files.orEmpty()

                val coversFolderId = getOrCreateCoversFolderId(auth, rootId, rootItems)
                val backupsFolderId = getOrCreateBackupsFolderId(auth, rootId, rootItems)

                val backupItems = driveApi.listFiles(
                    authHeader = auth,
                    query = "'$backupsFolderId' in parents and trashed = false",
                    pageSize = 50
                ).files.orEmpty()

                val candidates = sortDriveBackupCandidates(backupItems, rootItems)
                val bestCandidate = candidates.firstOrNull { !it.isLikelyEmpty } ?: candidates.firstOrNull()

                DriveInitResult(
                    coversFolderId = coversFolderId,
                    hasExistingBackup = bestCandidate != null,
                    existingBackupName = bestCandidate?.name,
                    userRootFolderId = rootId,
                    backupsFolderId = backupsFolderId
                )
            }
            Result.success(result)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun listAvailableDriveBackups(): Result<List<DriveBackupFileInfo>> = withContext(Dispatchers.IO) {
        try {
            val list = withValidAuth(
                notConnectedMessage = context.localizedContext().getString(R.string.drive_connect_first)
            ) { auth ->
                val rootId = getOrCreateUserRootFolderId(auth)
                val rootFiles = driveApi.listFiles(
                    authHeader = auth,
                    query = "'$rootId' in parents and trashed = false",
                    pageSize = 100
                ).files.orEmpty()

                val backupsFolder = rootFiles.firstOrNull { it.name == BACKUPS_FOLDER_NAME }
                val backupFolderFiles = if (backupsFolder != null) {
                    driveApi.listFiles(
                        authHeader = auth,
                        query = "'${backupsFolder.id}' in parents and trashed = false",
                        pageSize = 50
                    ).files.orEmpty()
                } else {
                    emptyList()
                }
                sortDriveBackupCandidates(backupFolderFiles, rootFiles)
            }
            Result.success(list)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun getOrCreateCoversFolderId(
        auth: String,
        rootFolderId: String,
        existingItems: List<DriveFileItem>? = null
    ): String {
        val items = existingItems ?: driveApi.listFiles(
            authHeader = auth,
            query = "'$rootFolderId' in parents and trashed = false and name = '$COVERS_FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder'"
        ).files.orEmpty()
        return items.firstOrNull { it.name == COVERS_FOLDER_NAME }?.id
            ?: createFolder(auth, rootFolderId, COVERS_FOLDER_NAME).id
    }

    suspend fun getOrCreateBackupsFolderId(
        auth: String,
        rootFolderId: String,
        existingItems: List<DriveFileItem>? = null
    ): String {
        val items = existingItems ?: driveApi.listFiles(
            authHeader = auth,
            query = "'$rootFolderId' in parents and trashed = false and name = '$BACKUPS_FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder'"
        ).files.orEmpty()
        return items.firstOrNull { it.name == BACKUPS_FOLDER_NAME }?.id
            ?: createFolder(auth, rootFolderId, BACKUPS_FOLDER_NAME).id
    }

    suspend fun syncMissingCovers(
        auth: String,
        coversFolderId: String,
        books: List<Book>
    ): DriveCoverSyncSummary = withContext(Dispatchers.IO) {
        val remoteFiles = driveApi.listFiles(
            authHeader = auth,
            query = "'$coversFolderId' in parents and trashed = false",
            pageSize = 1000
        ).files.orEmpty()
        val remoteByName = remoteFiles.associateBy { it.name }
        val activeBookIds = books.map { it.id }.toSet()

        var uploadedCount = 0
        for (book in books) {
            val path = book.localCoverPath ?: continue
            val file = File(path)
            if (!file.exists() || file.length() <= 100L) continue
            val remoteName = "${book.id}.jpg"
            val existingRemote = remoteByName[remoteName]
            if (existingRemote != null && existingRemote.size?.toLongOrNull() == file.length()) {
                continue
            }

            val uploadRes = runCatching {
                val bytes = file.readBytes()
                if (existingRemote != null) {
                    driveApi.updateFileMedia(
                        authHeader = auth,
                        fileId = existingRemote.id,
                        media = bytes.toRequestBody("image/jpeg".toMediaType())
                    )
                } else {
                    val metadataJson = """{"name":"$remoteName","parents":["$coversFolderId"],"mimeType":"image/jpeg"}"""
                    val metadataPart = MultipartBody.Part.createFormData(
                        "metadata",
                        null,
                        metadataJson.toRequestBody("application/json; charset=utf-8".toMediaType())
                    )
                    val mediaPart = MultipartBody.Part.createFormData(
                        "file",
                        remoteName,
                        bytes.toRequestBody("image/jpeg".toMediaType())
                    )
                    driveApi.createFile(authHeader = auth, metadata = metadataPart, media = mediaPart)
                }
            }
            if (uploadRes.isSuccess) uploadedCount++
        }

        // Suppression des couvertures orphelines sur Google Drive (livres supprimés localement)
        var deletedCount = 0
        val orphanedRemote = findOrphanedRemoteCovers(remoteFiles, activeBookIds)
        for (orphan in orphanedRemote) {
            val delRes = runCatching {
                driveApi.deleteFile(authHeader = auth, fileId = orphan.id)
            }
            if (delRes.isSuccess) deletedCount++
        }

        // Nettoyage local des couvertures orphelines
        val coversDir = File(context.filesDir, "covers")
        if (coversDir.exists()) {
            coversDir.listFiles { file ->
                file.isFile && file.name.endsWith(".jpg", ignoreCase = true)
            }?.forEach { localFile ->
                val bookId = localFile.name.substring(0, localFile.name.length - 4)
                if (bookId !in activeBookIds) {
                    localFile.delete()
                }
            }
        }

        DriveCoverSyncSummary(uploadedCount = uploadedCount, deletedCount = deletedCount)
    }

    suspend fun restoreLibraryAndCoversFromDrive(backupFileId: String? = null): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val ctx = context.localizedContext()
                val count = withValidAuth(
                    notConnectedMessage = ctx.getString(R.string.drive_connect_first)
                ) { auth ->
                    val rootId = getOrCreateUserRootFolderId(auth)
                    val rootFiles = driveApi.listFiles(
                        authHeader = auth,
                        query = "'$rootId' in parents and trashed = false",
                        pageSize = 100
                    ).files.orEmpty()

                    val backupsFolder = rootFiles.firstOrNull { it.name == BACKUPS_FOLDER_NAME }
                    val backupFolderFiles = if (backupsFolder != null) {
                        driveApi.listFiles(
                            authHeader = auth,
                            query = "'${backupsFolder.id}' in parents and trashed = false",
                            pageSize = 50
                        ).files.orEmpty()
                    } else {
                        emptyList()
                    }

                    val bundle: LiteraBackupBundle = if (backupFileId != null) {
                        val json = driveApi.downloadFile(authHeader = auth, fileId = backupFileId).string()
                        val parsedBundle = BackupSerializer.fromJsonBundle(json)
                        if (parsedBundle.books.isEmpty()) {
                            throw IllegalStateException(ctx.getString(R.string.drive_backup_empty_books))
                        }
                        parsedBundle
                    } else {
                        val candidates = sortDriveBackupCandidates(backupFolderFiles, rootFiles)
                        if (candidates.isEmpty()) {
                            throw IllegalStateException(ctx.getString(R.string.drive_backup_not_found))
                        }
                        selectAndDownloadNonEmptyBundle(candidates) { id ->
                            driveApi.downloadFile(authHeader = auth, fileId = id).string()
                        }?.second
                            ?: throw IllegalStateException(ctx.getString(R.string.drive_backup_no_valid_books))
                    }

                    val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
                    val sanitizedBooks = bundle.books.map { book ->
                        val expectedCover = File(coversDir, "${book.id}.jpg")
                        val validLocal = if (expectedCover.exists() && expectedCover.length() > 100L) {
                            expectedCover.absolutePath
                        } else {
                            null
                        }
                        book.copy(localCoverPath = validLocal)
                    }

                    // Remplacement atomique sagas + livres uniquement après validation réussie
                    val restoredBooks = BackupRestoreHelper.restoreBundleToDatabase(
                        sagaDao = sagaDao,
                        bookDao = bookDao,
                        bundle = bundle.copy(books = sanitizedBooks),
                        replaceExisting = true
                    )

                    val importedBookIds = restoredBooks.map { it.id }.toSet()
                    val coversFolder = rootFiles.firstOrNull { it.name == COVERS_FOLDER_NAME }
                    if (coversFolder != null) {
                        val remoteCovers = driveApi.listFiles(
                            authHeader = auth,
                            query = "'${coversFolder.id}' in parents and trashed = false",
                            pageSize = 1000
                        ).files.orEmpty()

                        for (remoteCover in remoteCovers) {
                            if (!remoteCover.name.endsWith(".jpg", ignoreCase = true)) continue
                            val bookId = remoteCover.name.substring(0, remoteCover.name.length - 4)
                            if (bookId !in importedBookIds) continue
                            val localTarget = File(coversDir, remoteCover.name)
                            if (!localTarget.exists() || localTarget.length() <= 100L) {
                                runCatching {
                                    val bytes = driveApi.downloadFile(authHeader = auth, fileId = remoteCover.id).bytes()
                                    if (bytes.size > 100) {
                                        localTarget.writeBytes(bytes)
                                    }
                                }
                            }
                            if (localTarget.exists() && localTarget.length() > 100L) {
                                bookDao.updateLocalCoverPath(bookId, localTarget.absolutePath)
                            }
                        }
                    }

                    // Récupération automatique des couvertures manquantes (ex. restaurées depuis un ancien snapshot)
                    for (book in sanitizedBooks) {
                        val localTarget = File(coversDir, "${book.id}.jpg")
                        if (!localTarget.exists() || localTarget.length() <= 100L) {
                            val resolved = runCatching {
                                coverDownloadManager.downloadAndSaveCover(
                                    bookId = book.id,
                                    primaryUrl = book.coverUrl,
                                    isbn13 = book.isbn13,
                                    isbn10 = book.isbn10,
                                    asin = book.asin,
                                    title = book.title,
                                    author = book.authors.firstOrNull()
                                )
                            }.getOrNull()
                            if (resolved != null) {
                                bookDao.updateLocalCoverPath(book.id, resolved.localPath)
                            }
                        }
                    }

                    preferencesManager.updateBackupProgress(
                        isSyncing = false,
                        message = ctx.getString(R.string.drive_restore_ok, sanitizedBooks.size),
                        driveAt = System.currentTimeMillis()
                    )
                    sanitizedBooks.size
                }
                Result.success(count)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    private suspend fun createFolder(auth: String, parentId: String, name: String): DriveFileItem {
        val body = """{"name":"$name","parents":["$parentId"],"mimeType":"application/vnd.google-apps.folder"}"""
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        return driveApi.createMetadataOnly(authHeader = auth, metadata = body)
    }

    companion object {
        const val USER_ROOT_FOLDER_NAME = "Litera"
        const val COVERS_FOLDER_NAME = "Couvertures"
        const val BACKUPS_FOLDER_NAME = "Sauvegardes"
        const val EMPTY_BACKUP_MAX_BYTES = 120L

        internal fun buildUserRootFolderQuery(): String {
            return "'root' in parents and name = '$USER_ROOT_FOLDER_NAME' " +
                "and mimeType = 'application/vnd.google-apps.folder' " +
                "and trashed = false and 'me' in owners"
        }

        internal fun findOrphanedRemoteCovers(
            remoteFiles: List<DriveFileItem>,
            activeBookIds: Set<String>
        ): List<DriveFileItem> {
            return remoteFiles.filter { item ->
                if (!item.name.endsWith(".jpg", ignoreCase = true)) return@filter false
                val bookId = item.name.substring(0, item.name.length - 4)
                bookId.isNotBlank() && bookId !in activeBookIds
            }
        }

        internal fun sortDriveBackupCandidates(
            backupFolderFiles: List<DriveFileItem>,
            rootLegacyFiles: List<DriveFileItem>
        ): List<DriveBackupFileInfo> {
            val allJsonFiles = (backupFolderFiles + rootLegacyFiles)
                .distinctBy { it.id }
                .filter { it.name.startsWith("litera_") && it.name.endsWith(".json", ignoreCase = true) }

            val master = allJsonFiles.firstOrNull { it.name == BackupWorker.MASTER_FILE_NAME }
            val incrementals = allJsonFiles
                .filter { it.name != BackupWorker.MASTER_FILE_NAME }
                .sortedByDescending { extractBackupSortKey(it) }

            val ordered = buildList {
                if (master != null) add(master)
                addAll(incrementals)
            }

            return ordered.map { item ->
                val sizeBytes = item.size?.toLongOrNull() ?: 0L
                DriveBackupFileInfo(
                    id = item.id,
                    name = item.name,
                    modifiedTime = item.modifiedTime,
                    sizeBytes = sizeBytes,
                    isMaster = item.name == BackupWorker.MASTER_FILE_NAME,
                    isLikelyEmpty = sizeBytes in 1..EMPTY_BACKUP_MAX_BYTES
                )
            }
        }

        private fun extractBackupSortKey(item: DriveFileItem): String {
            val incMatch = Regex("""litera_inc_(\d{8}_\d{6})\.json""", RegexOption.IGNORE_CASE)
                .find(item.name)
            if (incMatch != null) {
                return incMatch.groupValues[1].replace("_", "")
            }
            val timestampDigits = item.modifiedTime?.filter { it.isDigit() }?.take(14)
            return timestampDigits?.takeIf { it.isNotEmpty() } ?: item.name
        }

        internal suspend fun selectAndDownloadNonEmptyBackup(
            candidates: List<DriveBackupFileInfo>,
            downloadJson: suspend (String) -> String
        ): Pair<DriveBackupFileInfo, List<Book>>? {
            val hit = selectAndDownloadNonEmptyBundle(candidates, downloadJson) ?: return null
            return hit.first to hit.second.books
        }

        internal suspend fun selectAndDownloadNonEmptyBundle(
            candidates: List<DriveBackupFileInfo>,
            downloadJson: suspend (String) -> String
        ): Pair<DriveBackupFileInfo, LiteraBackupBundle>? {
            for (candidate in candidates) {
                val bundle = runCatching {
                    val json = downloadJson(candidate.id)
                    BackupSerializer.fromJsonBundle(json)
                }.getOrNull()
                if (bundle != null && bundle.books.isNotEmpty()) {
                    return candidate to bundle
                }
            }
            return null
        }
    }
}
