package com.litera.app.data.remote.drive

import android.content.Context
import androidx.room.withTransaction
import com.litera.app.R
import com.litera.app.data.backup.BackupRestoreHelper
import com.litera.app.domain.util.localizedContext
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.backup.BackupWorker
import com.litera.app.data.backup.LiteraBackupBundle
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.LiteraDatabase
import com.litera.app.data.local.PreferencesManager
import com.litera.app.data.local.SagaDao
import com.litera.app.data.remote.CoverDownloadManager
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.DriveBackupFileInfo
import com.litera.app.domain.util.BackupDiffAnalyzer
import com.litera.app.domain.util.BackupRestorePreview
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.util.UUID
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
    val deletedCount: Int = 0,
    val failedCount: Int = 0
)

internal object DriveCoverIntegrity {
    const val MAX_COVER_DOWNLOAD_BYTES: Long = 15L * 1024L * 1024L

    fun computeMd5Hex(file: File): String {
        val digest = java.security.MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun shouldSkipCoverUpload(
        file: File,
        remote: DriveFileItem,
        localMd5Hex: String = computeMd5Hex(file)
    ): Boolean {
        val remoteMd5 = remote.md5Checksum?.trim()
        return if (!remoteMd5.isNullOrEmpty()) {
            remoteMd5.equals(localMd5Hex, ignoreCase = true)
        } else {
            remote.size?.toLongOrNull() == file.length()
        }
    }
}

@Singleton
class DriveSyncService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: LiteraDatabase,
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

    suspend fun listAllFiles(
        auth: String,
        query: String,
        orderBy: String = "modifiedTime desc",
        pageSize: Int = 1000
    ): List<DriveFileItem> = collectPaginatedFiles { pageToken ->
        driveApi.listFiles(
            authHeader = auth,
            query = query,
            orderBy = orderBy,
            pageSize = pageSize,
            pageToken = pageToken
        )
    }

    suspend fun getOrCreateUserRootFolderId(auth: String): String {
        val query = buildUserRootFolderQuery()
        val existing = listAllFiles(
            auth = auth,
            query = query,
            pageSize = 50
        ).firstOrNull { it.name == USER_ROOT_FOLDER_NAME }

        val folderId = existing?.id
            ?: createFolder(auth, parentId = "root", name = USER_ROOT_FOLDER_NAME).id
        preferencesManager.setUserDriveFolderId(folderId)
        return folderId
    }

    suspend fun initializeAndCheckBackup(): Result<DriveInitResult> = withContext(Dispatchers.IO) {
        try {
            val result = withValidAuth { auth ->
                val rootId = getOrCreateUserRootFolderId(auth)
                val rootItems = listAllFiles(
                    auth = auth,
                    query = "'$rootId' in parents and trashed = false",
                    pageSize = 1000
                )

                val coversFolderId = getOrCreateCoversFolderId(auth, rootId, rootItems)
                val backupsFolderId = getOrCreateBackupsFolderId(auth, rootId, rootItems)

                val backupItems = listAllFiles(
                    auth = auth,
                    query = "'$backupsFolderId' in parents and trashed = false",
                    pageSize = 1000
                )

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
                val rootFiles = listAllFiles(
                    auth = auth,
                    query = "'$rootId' in parents and trashed = false",
                    pageSize = 1000
                )

                val backupsFolder = rootFiles.firstOrNull { it.name == BACKUPS_FOLDER_NAME }
                val backupFolderFiles = if (backupsFolder != null) {
                    listAllFiles(
                        auth = auth,
                        query = "'${backupsFolder.id}' in parents and trashed = false",
                        pageSize = 1000
                    )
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
        val items = existingItems ?: listAllFiles(
            auth = auth,
            query = "'$rootFolderId' in parents and trashed = false and name = '$COVERS_FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder'",
            pageSize = 100
        )
        return items.firstOrNull { it.name == COVERS_FOLDER_NAME }?.id
            ?: createFolder(auth, rootFolderId, COVERS_FOLDER_NAME).id
    }

    suspend fun getOrCreateBackupsFolderId(
        auth: String,
        rootFolderId: String,
        existingItems: List<DriveFileItem>? = null
    ): String {
        val items = existingItems ?: listAllFiles(
            auth = auth,
            query = "'$rootFolderId' in parents and trashed = false and name = '$BACKUPS_FOLDER_NAME' and mimeType = 'application/vnd.google-apps.folder'",
            pageSize = 100
        )
        return items.firstOrNull { it.name == BACKUPS_FOLDER_NAME }?.id
            ?: createFolder(auth, rootFolderId, BACKUPS_FOLDER_NAME).id
    }

    suspend fun syncMissingCovers(
        auth: String,
        coversFolderId: String,
        books: List<Book>
    ): DriveCoverSyncSummary = withContext(Dispatchers.IO) {
        val remoteFiles = listAllFiles(
            auth = auth,
            query = "'$coversFolderId' in parents and trashed = false",
            pageSize = 1000
        )
        val remoteByName = remoteFiles.associateBy { it.name }

        var uploadedCount = 0
        var failedCount = 0
        for (book in books) {
            currentCoroutineContext().ensureActive()
            val path = book.localCoverPath ?: continue
            val file = File(path)
            if (!file.exists() || file.length() <= 100L) continue
            val remoteName = "${book.id}.jpg"
            val existingRemote = remoteByName[remoteName]
            if (existingRemote != null && DriveCoverIntegrity.shouldSkipCoverUpload(file, existingRemote)) {
                continue
            }

            val bytes = file.readBytes()
            val uploaded = try {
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
                true
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                false
            }
            if (uploaded) uploadedCount++ else failedCount++
        }

        // D03 : Aucune suppression automatique des couvertures distantes ou locales lors de la sauvegarde
        // pour préserver l'historique multi-instantanés et multi-appareils.
        DriveCoverSyncSummary(uploadedCount = uploadedCount, deletedCount = 0, failedCount = failedCount)
    }

    suspend fun previewDriveBackup(backupFileId: String? = null): Result<BackupRestorePreview> =
        withContext(Dispatchers.IO) {
            try {
                val ctx = context.localizedContext()
                val preview = withValidAuth(
                    notConnectedMessage = ctx.getString(R.string.drive_connect_first)
                ) { auth ->
                    val rootId = getOrCreateUserRootFolderId(auth)
                    val rootFiles = listAllFiles(
                        auth = auth,
                        query = "'$rootId' in parents and trashed = false",
                        pageSize = 1000
                    )
                    val backupsFolder = rootFiles.firstOrNull { it.name == BACKUPS_FOLDER_NAME }
                    val backupFolderFiles = if (backupsFolder != null) {
                        listAllFiles(
                            auth = auth,
                            query = "'${backupsFolder.id}' in parents and trashed = false",
                            pageSize = 1000
                        )
                    } else {
                        emptyList()
                    }
                    val candidates = sortDriveBackupCandidates(backupFolderFiles, rootFiles)
                    val chosen = if (backupFileId != null) {
                        candidates.firstOrNull { it.id == backupFileId }
                    } else {
                        candidates.firstOrNull { !it.isLikelyEmpty } ?: candidates.firstOrNull()
                    }

                    val bundle: LiteraBackupBundle = if (backupFileId != null) {
                        val json = driveApi.downloadFile(authHeader = auth, fileId = backupFileId).string()
                        val parsedBundle = BackupSerializer.fromJsonBundle(json)
                        if (parsedBundle.books.isEmpty()) {
                            throw IllegalStateException(ctx.getString(R.string.drive_backup_empty_books))
                        }
                        parsedBundle
                    } else {
                        if (candidates.isEmpty()) {
                            throw IllegalStateException(ctx.getString(R.string.drive_backup_not_found))
                        }
                        selectAndDownloadNonEmptyBundle(candidates) { id ->
                            driveApi.downloadFile(authHeader = auth, fileId = id).string()
                        }?.second
                            ?: throw IllegalStateException(ctx.getString(R.string.drive_backup_no_valid_books))
                    }

                    val currentBooks = bookDao.getAllBooksOnce().map { it.toDomain() }
                    BackupDiffAnalyzer.computePreview(
                        currentBooks = currentBooks,
                        incomingBooks = bundle.books,
                        incomingSagaCount = bundle.sagas.size,
                        sourceLabel = chosen?.name ?: BackupWorker.MASTER_FILE_NAME,
                        replaceExisting = true
                    )
                }
                Result.success(preview)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun restoreLibraryAndCoversFromDrive(backupFileId: String? = null): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val ctx = context.localizedContext()
                val count = withValidAuth(
                    notConnectedMessage = ctx.getString(R.string.drive_connect_first)
                ) { auth ->
                    val rootId = getOrCreateUserRootFolderId(auth)
                    val rootFiles = listAllFiles(
                        auth = auth,
                        query = "'$rootId' in parents and trashed = false",
                        pageSize = 1000
                    )

                    val backupsFolder = rootFiles.firstOrNull { it.name == BACKUPS_FOLDER_NAME }
                    val backupFolderFiles = if (backupsFolder != null) {
                        listAllFiles(
                            auth = auth,
                            query = "'${backupsFolder.id}' in parents and trashed = false",
                            pageSize = 1000
                        )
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

                    // Instantané local de sécurité avant tout remplacement destructif
                    val existingLocalBooks = bookDao.getAllBooksOnce().map { it.toDomain() }
                    if (existingLocalBooks.isNotEmpty()) {
                        val existingLocalSagas = sagaDao.getAllSagasOnce().map { it.toDomain() }
                        val safetyJson = BackupSerializer.toJson(existingLocalBooks, pretty = false, sagas = existingLocalSagas)
                        val safetyFile = File(File(context.filesDir, "backups"), "litera_pre_restore_safety.json")
                        BackupSerializer.writeTextAtomically(safetyFile, safetyJson)
                    }

                    // Remplacement atomique sagas + livres dans une transaction Room unique
                    val restoredBooks = BackupRestoreHelper.restoreBundleToDatabase(
                        sagaDao = sagaDao,
                        bookDao = bookDao,
                        bundle = bundle.copy(books = sanitizedBooks),
                        replaceExisting = true,
                        runInTransaction = { block -> database.withTransaction { block() } }
                    )

                    val importedBookIds = restoredBooks.map { it.id }.toSet()
                    val coversFolder = rootFiles.firstOrNull { it.name == COVERS_FOLDER_NAME }
                    if (coversFolder != null) {
                        val remoteCovers = listAllFiles(
                            auth = auth,
                            query = "'${coversFolder.id}' in parents and trashed = false",
                            pageSize = 1000
                        )

                        for (remoteCover in remoteCovers) {
                            currentCoroutineContext().ensureActive()
                            if (!remoteCover.name.endsWith(".jpg", ignoreCase = true)) continue
                            val bookId = remoteCover.name.substring(0, remoteCover.name.length - 4)
                            if (bookId !in importedBookIds) continue
                            val localTarget = File(coversDir, remoteCover.name)
                            if (!localTarget.exists() || localTarget.length() <= 100L) {
                                val remoteDeclaredSize = remoteCover.size?.toLongOrNull()
                                if (remoteDeclaredSize != null && remoteDeclaredSize > DriveCoverIntegrity.MAX_COVER_DOWNLOAD_BYTES) {
                                    continue
                                }
                                val tmp = File(coversDir, ".${remoteCover.name}.${UUID.randomUUID()}.tmp")
                                val savedOk = try {
                                    var totalRead = 0L
                                    var overflow = false
                                    driveApi.downloadFile(authHeader = auth, fileId = remoteCover.id).use { body ->
                                        body.byteStream().use { input ->
                                            tmp.outputStream().use { output ->
                                                val buffer = ByteArray(16 * 1024)
                                                while (true) {
                                                    currentCoroutineContext().ensureActive()
                                                    val read = input.read(buffer)
                                                    if (read == -1) break
                                                    totalRead += read
                                                    if (totalRead > DriveCoverIntegrity.MAX_COVER_DOWNLOAD_BYTES) {
                                                        overflow = true
                                                        break
                                                    }
                                                    output.write(buffer, 0, read)
                                                }
                                            }
                                        }
                                    }
                                    if (!overflow && tmp.exists() && tmp.length() > 100L) {
                                        val isValidImage = com.litera.app.data.remote.CoverImageValidator.isValidImage(tmp.readBytes())
                                        if (isValidImage) {
                                            if (!tmp.renameTo(localTarget)) {
                                                tmp.copyTo(localTarget, overwrite = true)
                                            }
                                            true
                                        } else {
                                            false
                                        }
                                    } else {
                                        false
                                    }
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (_: Throwable) {
                                    false
                                } finally {
                                    tmp.delete()
                                }
                                if (!savedOk && localTarget.exists()) {
                                    localTarget.delete()
                                }
                            }
                            if (localTarget.exists() && localTarget.length() > 100L) {
                                bookDao.updateLocalCoverPath(bookId, localTarget.absolutePath)
                            }
                        }
                    }

                    // Récupération automatique des couvertures manquantes (ex. restaurées depuis un ancien snapshot)
                    for (book in sanitizedBooks) {
                        currentCoroutineContext().ensureActive()
                        val localTarget = File(coversDir, "${book.id}.jpg")
                        if (!localTarget.exists() || localTarget.length() <= 100L) {
                            val resolved = try {
                                coverDownloadManager.downloadAndSaveCover(
                                    bookId = book.id,
                                    primaryUrl = book.coverUrl,
                                    isbn13 = book.isbn13,
                                    isbn10 = book.isbn10,
                                    asin = book.asin,
                                    title = book.title,
                                    author = book.authors.firstOrNull()
                                )
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                null
                            }
                            if (resolved != null) {
                                bookDao.updateLocalCoverPath(book.id, resolved.localPath)
                            }
                        }
                    }

                    val remoteMaster = (backupFolderFiles + rootFiles)
                        .firstOrNull { it.name == BackupWorker.MASTER_FILE_NAME }
                    preferencesManager.updateDriveSyncMetadata(
                        masterModified = remoteMaster?.modifiedTime,
                        bookCount = sanitizedBooks.size,
                        isPending = false,
                        clearConflict = true
                    )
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
        private const val MAX_PAGINATION_PAGES = 200

        internal suspend fun collectPaginatedFiles(
            fetchPage: suspend (String?) -> DriveFileListResponse
        ): List<DriveFileItem> {
            val collected = linkedMapOf<String, DriveFileItem>()
            val fallbackUnnamed = mutableListOf<DriveFileItem>()
            val seenTokens = mutableSetOf<String>()
            var nextToken: String? = null
            var pages = 0

            while (pages < MAX_PAGINATION_PAGES) {
                currentCoroutineContext().ensureActive()
                val response = fetchPage(nextToken)
                response.files.orEmpty().forEach { item ->
                    if (item.id.isNotBlank()) {
                        collected[item.id] = item
                    } else {
                        fallbackUnnamed.add(item)
                    }
                }
                val incomingToken = response.nextPageToken?.trim()?.takeIf { it.isNotEmpty() } ?: break
                if (!seenTokens.add(incomingToken)) break
                nextToken = incomingToken
                pages++
            }
            return collected.values.toList() + fallbackUnnamed
        }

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
