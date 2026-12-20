package com.litera.app.domain.repository

import androidx.paging.PagingData
import com.litera.app.domain.model.BackupStatusInfo
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.DriveBackupFileInfo
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.ResaleEstimate
import com.litera.app.domain.model.Saga
import com.litera.app.domain.util.BackupRestorePreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface BookRepository {
    fun getPagedBooks(filter: BookFilter, sort: BookSort): Flow<PagingData<Book>>
    fun observeAllBooks(): Flow<List<Book>>
    fun observeOwnedBooks(): Flow<List<Book>> =
        observeAllBooks().map { list -> list.filter { it.readingStatus != ReadingStatus.WISHLIST } }
    fun observeWishlistBookCount(): Flow<Int> =
        observeAllBooks().map { books -> books.count { it.readingStatus == ReadingStatus.WISHLIST } }
    fun observeFilteredBookCount(filter: BookFilter): Flow<Int>
    fun observeOwnedBookCount(): Flow<Int> =
        observeOwnedBooks().map { it.size }
    fun observeAvailableOwnedYears(): Flow<List<Int>> =
        observeOwnedBooks().map { books ->
            books.mapNotNull { it.publishedYear }.distinct().sortedDescending()
        }
    fun observeAvailableOwnedShelves(): Flow<List<String>> =
        observeOwnedBooks().map { books ->
            books.mapNotNull { it.location?.trim()?.takeIf { loc -> loc.isNotEmpty() } }
                .distinct()
                .sorted()
        }
    fun observeAvailableOwnedGenres(): Flow<List<String>> =
        observeOwnedBooks().map { books ->
            books.flatMap { it.genres }
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .sorted()
        }
    fun observeBookById(id: String): Flow<Book?>
    suspend fun getBookById(id: String): Book?
    suspend fun findDuplicateByIsbn(isbn: String): Book?
    suspend fun findDuplicateByAsin(asin: String): Book?
    suspend fun findDuplicateByTitleAndAuthor(title: String, author: String?): Book?
    suspend fun upsertBook(book: Book, triggerBackup: Boolean = true)
    suspend fun upsertBooks(books: List<Book>, triggerBackup: Boolean = true)
    suspend fun updatePalPriority(id: String, priority: Int)
    suspend fun deleteBook(id: String)
    suspend fun getBookCount(): Int
}

interface MetadataRepository {
    suspend fun fetchByIsbn(rawIsbn: String, preferredCategory: BookCategory? = null): MetadataSearchCandidate?
    suspend fun searchByQuery(
        query: String,
        includeAmazon: Boolean = false,
        preferredCategory: BookCategory? = null
    ): List<MetadataSearchCandidate>
    suspend fun enrichCandidate(
        candidate: MetadataSearchCandidate,
        preferredCategory: BookCategory? = null
    ): MetadataSearchCandidate
    suspend fun findBestMatchForTitleAuthor(
        cleanTitle: String,
        cleanAuthor: String? = null,
        preferredCategory: BookCategory = BookCategory.BOOK
    ): MetadataSearchCandidate? = null
}

interface ResalePriceEstimator {
    suspend fun estimateResalePrice(book: Book): ResaleEstimate
}

interface BackupRepository {
    fun observeBackupStatus(): Flow<BackupStatusInfo>
    fun scheduleAppOpenBackup()
    fun scheduleIncrementalBackup()
    fun triggerManualBackupNow(forceOverwrite: Boolean = false)
    suspend fun exportJson(): String
    suspend fun importJson(json: String, replaceExisting: Boolean = false): Int
    suspend fun exportCsv(): String
    suspend fun importCsv(csv: String): Int
    suspend fun exportZipToStream(outputStream: java.io.OutputStream)
    suspend fun importZipFromStream(inputStream: java.io.InputStream): Int
    suspend fun listAvailableDriveBackups(): Result<List<DriveBackupFileInfo>>
    suspend fun restoreLatestFromDrive(backupFileId: String? = null): Result<Int>
    suspend fun previewDriveRestore(backupFileId: String? = null): Result<BackupRestorePreview> =
        Result.failure(UnsupportedOperationException())
    suspend fun previewZipRestore(inputStream: java.io.InputStream, sourceLabel: String): Result<BackupRestorePreview> =
        Result.failure(UnsupportedOperationException())
}

interface SagaRepository {
    fun observeAllSagas(): Flow<List<Saga>>
    suspend fun getAllSagasOnce(): List<Saga>
    fun observeSagaById(id: Long): Flow<Saga?>
    suspend fun getSagaById(id: Long): Saga?
    suspend fun findOrCreateSaga(
        name: String,
        mediaType: BookCategory = BookCategory.BOOK,
        totalExpectedVolumes: Int? = null,
        coverUrl: String? = null
    ): Saga
    suspend fun createSagaWithBooks(
        name: String,
        mediaType: BookCategory,
        totalExpectedVolumes: Int?,
        description: String?,
        selectedBooksWithVolumes: List<Pair<String, Double?>>
    ): Saga
    suspend fun updateSaga(saga: Saga): Saga
    suspend fun attachBooksToSaga(
        sagaId: Long,
        selectedBooksWithVolumes: List<Pair<String, Double?>>
    )
    suspend fun removeBookFromSaga(bookId: String)
    suspend fun addMissingVolumesToWishlist(sagaId: Long, volumeNumbers: List<Int>): List<Book>
    suspend fun addMissingVolumeToWishlist(sagaId: Long, volumeNumber: Int): Book
    suspend fun deleteSaga(sagaId: Long)
}
