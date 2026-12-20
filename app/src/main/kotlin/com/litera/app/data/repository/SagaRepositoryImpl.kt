package com.litera.app.data.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.content.Context
import androidx.room.withTransaction
import com.litera.app.R
import com.litera.app.data.backup.BackupScheduler
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.LiteraDatabase
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.Saga
import com.litera.app.domain.repository.SagaRepository
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.localizedContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SagaRepositoryImpl private constructor(
    private val sagaDao: SagaDao,
    private val bookDao: BookDao,
    private val scheduleBackup: () -> Unit,
    private val appContext: Context? = null,
    private val runInTransaction: suspend (suspend () -> Any?) -> Any? = { block -> block() }
) : SagaRepository {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        database: LiteraDatabase,
        sagaDao: SagaDao,
        bookDao: BookDao,
        backupScheduler: BackupScheduler
    ) : this(
        sagaDao = sagaDao,
        bookDao = bookDao,
        scheduleBackup = { backupScheduler.scheduleIncrementalBackup() },
        appContext = context,
        runInTransaction = { block -> database.withTransaction { block() } }
    )

    companion object {
        fun forTesting(
            sagaDao: SagaDao,
            bookDao: BookDao,
            onBackup: () -> Unit = {},
            runInTransaction: suspend (suspend () -> Any?) -> Any? = { block -> block() }
        ): SagaRepositoryImpl = SagaRepositoryImpl(sagaDao, bookDao, onBackup, null, runInTransaction)
    }

    override fun observeAllSagas(): Flow<List<Saga>> =
        sagaDao.observeAllSagas().map { list -> list.map { it.toDomain() } }

    override suspend fun getAllSagasOnce(): List<Saga> =
        sagaDao.getAllSagasOnce().map { it.toDomain() }

    override fun observeSagaById(id: Long): Flow<Saga?> =
        sagaDao.observeSagaById(id).map { it?.toDomain() }

    override suspend fun getSagaById(id: Long): Saga? =
        sagaDao.getSagaById(id)?.toDomain()

    override suspend fun findOrCreateSaga(
        name: String,
        mediaType: BookCategory,
        totalExpectedVolumes: Int?,
        coverUrl: String?
    ): Saga {
        val cleanName = SagaNameNormalizer.cleanSeriesName(name).ifBlank { name.trim() }
        val key = SagaNameNormalizer.normalizeKey(cleanName)
        val existing = sagaDao.getAllSagasOnce().firstOrNull {
            SagaNameNormalizer.normalizeKey(it.name) == key
        }
        if (existing != null) {
            val updated = existing.copy(
                totalExpectedVolumes = existing.totalExpectedVolumes ?: totalExpectedVolumes,
                coverUrl = existing.coverUrl ?: coverUrl
            )
            if (updated != existing) sagaDao.update(updated)
            return updated.toDomain()
        }
        val entity = SagaEntity(
            name = cleanName,
            mediaType = mediaType.name,
            totalExpectedVolumes = totalExpectedVolumes?.takeIf { it > 0 },
            coverUrl = coverUrl?.takeIf { it.isNotBlank() }
        )
        val newId = sagaDao.insert(entity)
        return entity.copy(id = newId).toDomain()
    }

    override suspend fun createSagaWithBooks(
        name: String,
        mediaType: BookCategory,
        totalExpectedVolumes: Int?,
        description: String?,
        selectedBooksWithVolumes: List<Pair<String, Double?>>
    ): Saga {
        val cleanName = SagaNameNormalizer.cleanSeriesName(name).ifBlank { name.trim() }
        val key = SagaNameNormalizer.normalizeKey(cleanName)
        @Suppress("UNCHECKED_CAST")
        val saga = runInTransaction {
            val existing = sagaDao.getAllSagasOnce().firstOrNull {
                SagaNameNormalizer.normalizeKey(it.name) == key
            }
            val created = if (existing != null) {
                val updated = existing.copy(
                    name = cleanName,
                    mediaType = mediaType.name,
                    totalExpectedVolumes = totalExpectedVolumes ?: existing.totalExpectedVolumes,
                    description = description?.takeIf { it.isNotBlank() } ?: existing.description
                )
                sagaDao.update(updated)
                updated.toDomain()
            } else {
                val firstCover = selectedBooksWithVolumes.firstNotNullOfOrNull { (bookId, _) ->
                    bookDao.getById(bookId)?.coverUrl
                }
                val entity = SagaEntity(
                    name = cleanName,
                    mediaType = mediaType.name,
                    totalExpectedVolumes = totalExpectedVolumes?.takeIf { it > 0 },
                    description = description?.takeIf { it.isNotBlank() },
                    coverUrl = firstCover
                )
                val newId = sagaDao.insert(entity)
                entity.copy(id = newId).toDomain()
            }

            if (selectedBooksWithVolumes.isNotEmpty()) {
                attachBooksInternal(created.id, selectedBooksWithVolumes)
            }
            created
        } as Saga
        scheduleBackup()
        return saga
    }

    override suspend fun updateSaga(saga: Saga): Saga {
        val cleanName = SagaNameNormalizer.cleanSeriesName(saga.name).ifBlank { saga.name.trim() }
        val key = SagaNameNormalizer.normalizeKey(cleanName)
        val result = runInTransaction {
            val duplicateTarget = sagaDao.getAllSagasOnce().firstOrNull {
                it.id != saga.id && SagaNameNormalizer.normalizeKey(it.name) == key
            }
            if (duplicateTarget != null) {
                bookDao.reassignBooksToSaga(
                    sourceSagaId = saga.id,
                    targetSagaId = duplicateTarget.id,
                    targetSeriesName = duplicateTarget.name
                )
                val mergedTarget = duplicateTarget.copy(
                    totalExpectedVolumes = duplicateTarget.totalExpectedVolumes ?: saga.totalExpectedVolumes,
                    description = duplicateTarget.description?.takeIf { it.isNotBlank() } ?: saga.description,
                    coverUrl = duplicateTarget.coverUrl?.takeIf { it.isNotBlank() } ?: saga.coverUrl
                )
                if (mergedTarget != duplicateTarget) {
                    sagaDao.update(mergedTarget)
                }
                sagaDao.deleteById(saga.id)
                mergedTarget.toDomain()
            } else {
                val updatedSaga = saga.copy(name = cleanName)
                sagaDao.update(updatedSaga.toEntity())
                bookDao.updateSeriesNameForSaga(saga.id, cleanName)
                updatedSaga
            }
        } as Saga
        scheduleBackup()
        return result
    }

    override suspend fun attachBooksToSaga(
        sagaId: Long,
        selectedBooksWithVolumes: List<Pair<String, Double?>>
    ) {
        val changed = runInTransaction {
            attachBooksInternal(sagaId, selectedBooksWithVolumes)
        } as Boolean
        if (changed) {
            scheduleBackup()
        }
    }

    private suspend fun attachBooksInternal(
        sagaId: Long,
        selectedBooksWithVolumes: List<Pair<String, Double?>>
    ): Boolean {
        val saga = sagaDao.getSagaById(sagaId) ?: return false
        var coverCandidate = saga.coverUrl
        for ((bookId, volume) in selectedBooksWithVolumes) {
            val book = bookDao.getById(bookId) ?: continue
            val finalVol = volume ?: book.seriesVolume
            bookDao.updateBookSaga(bookId, sagaId, saga.name, finalVol)
            if (coverCandidate.isNullOrBlank() && !book.coverUrl.isNullOrBlank()) {
                coverCandidate = book.coverUrl
            }
        }
        if (coverCandidate != saga.coverUrl && !coverCandidate.isNullOrBlank()) {
            sagaDao.update(saga.copy(coverUrl = coverCandidate))
        }
        return true
    }

    override suspend fun removeBookFromSaga(bookId: String) {
        bookDao.updateBookSaga(bookId, sagaId = null, seriesName = null, seriesVolume = null)
        scheduleBackup()
    }

    private val wishlistAddMutex = Mutex()

    override suspend fun addMissingVolumeToWishlist(sagaId: Long, volumeNumber: Int): Book =
        addMissingVolumesToWishlist(sagaId, listOf(volumeNumber)).single()

    override suspend fun addMissingVolumesToWishlist(sagaId: Long, volumeNumbers: List<Int>): List<Book> =
        wishlistAddMutex.withLock {
            if (volumeNumbers.isEmpty()) return@withLock emptyList()
            val result = mutableListOf<Book>()
            var inserted = false
            runInTransaction {
                val saga = sagaDao.getSagaById(sagaId)?.toDomain() ?: error("Saga introuvable")
                val sagaKey = SagaNameNormalizer.normalizeKey(saga.name)
                val existingBooks = bookDao.getAllBooksOnce().filter {
                    it.sagaId == sagaId || SagaNameNormalizer.normalizeKey(it.seriesName.orEmpty()) == sagaKey
                }
                val wishes = existingBooks.mapNotNull { book ->
                    if (book.readingStatus != ReadingStatus.WISHLIST.name) return@mapNotNull null
                    val volume = book.seriesVolume ?: return@mapNotNull null
                    val number = kotlin.math.round(volume).toInt()
                    if (kotlin.math.abs(volume - number) < 1e-6) number to book else null
                }.toMap()
                val template = existingBooks.firstOrNull()?.toDomain()
                for (number in volumeNumbers.distinct()) {
                    val existing = wishes[number]
                    if (existing != null) {
                        result += existing.toDomain()
                    } else {
                        val book = createWish(saga, template, number)
                        bookDao.upsert(book.toEntity())
                        inserted = true
                        result += book
                    }
                }
            }
            if (inserted) scheduleBackup()
            result
        }

    private fun createWish(saga: Saga, template: Book?, volumeNumber: Int): Book =
        Book(
            title = appContext?.localizedContext()
                ?.getString(R.string.saga_missing_wishlist_title, saga.name, volumeNumber)
                ?: "${saga.name} — Tome $volumeNumber",
            authors = template?.authors.orEmpty(),
            publisher = template?.publisher,
            genres = template?.genres.orEmpty(),
            seriesName = saga.name,
            seriesVolume = volumeNumber.toDouble(),
            sagaId = saga.id,
            category = saga.mediaType,
            mediaType = if (saga.mediaType == BookCategory.AUDIOBOOK) MediaType.DIGITAL else MediaType.PHYSICAL,
            physicalFormat = when (saga.mediaType) {
                BookCategory.COMIC -> PhysicalFormat.BD_MANGA
                BookCategory.BOOK -> template?.physicalFormat ?: PhysicalFormat.BROCHE
                BookCategory.AUDIOBOOK -> null
            },
            digitalFormat = if (saga.mediaType == BookCategory.AUDIOBOOK) com.litera.app.domain.model.DigitalFormat.AUDIOBOOK else null,
            illustrator = template?.illustrator,
            colorist = template?.colorist,
            narrator = template?.narrator,
            readingStatus = ReadingStatus.WISHLIST
        )

    override suspend fun deleteSaga(sagaId: Long) {
        runInTransaction {
            bookDao.clearSagaReference(sagaId)
            sagaDao.deleteById(sagaId)
        }
        scheduleBackup()
    }
}
