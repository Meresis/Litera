package com.litera.app.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.litera.app.data.backup.BackupScheduler
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.BookQueryBuilder
import com.litera.app.data.local.LibraryProjectionDao
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.util.AudiobookCategoryNormalizer
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.SeriesNameGuard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BookRepositoryImpl private constructor(
    private val bookDao: BookDao,
    private val sagaDao: SagaDao?,
    private val projectionDao: LibraryProjectionDao?,
    private val scheduleBackup: () -> Unit
) : BookRepository {

    private val gson = com.google.gson.Gson()
    private val stringListType = object : com.google.gson.reflect.TypeToken<List<String>>() {}.type

    @Inject
    constructor(
        bookDao: BookDao,
        sagaDao: SagaDao,
        projectionDao: LibraryProjectionDao,
        backupScheduler: BackupScheduler
    ) : this(bookDao, sagaDao, projectionDao, { backupScheduler.scheduleIncrementalBackup() })

    companion object {
        fun forTesting(
            bookDao: BookDao,
            sagaDao: SagaDao? = null,
            projectionDao: LibraryProjectionDao? = null,
            onBackup: () -> Unit = {}
        ): BookRepositoryImpl {
            return BookRepositoryImpl(bookDao, sagaDao, projectionDao, onBackup)
        }
    }

    override fun getPagedBooks(filter: BookFilter, sort: BookSort): Flow<PagingData<Book>> {
        val query = BookQueryBuilder.build(filter, sort)
        return Pager(
            config = PagingConfig(
                pageSize = 30,
                prefetchDistance = 15,
                enablePlaceholders = false
            ),
            pagingSourceFactory = { bookDao.getBooksPaged(query) }
        ).flow.map { pagingData ->
            pagingData.map { it.toDomain() }
        }
    }

    override fun observeAllBooks(): Flow<List<Book>> {
        return bookDao.observeAllBooks().map { list -> list.map { it.toDomain() } }
    }

    override fun observeOwnedBooks(): Flow<List<Book>> {
        return bookDao.observeAllBooks().map { list ->
            list.mapNotNull { entity ->
                val domain = entity.toDomain()
                if (domain.readingStatus == com.litera.app.domain.model.ReadingStatus.WISHLIST) null else domain
            }
        }
    }

    override fun observeWishlistBookCount(): Flow<Int> =
        projectionDao?.observeWishlistBookCount() ?: super.observeWishlistBookCount()

    override fun observeFilteredBookCount(filter: BookFilter): Flow<Int> =
        bookDao.observeBooksCount(BookQueryBuilder.buildCount(filter))

    override fun observeOwnedBookCount(): Flow<Int> {
        return projectionDao?.observeOwnedBookCount() ?: super.observeOwnedBookCount()
    }

    override fun observeAvailableOwnedYears(): Flow<List<Int>> {
        return projectionDao?.observeAvailableOwnedYears() ?: super.observeAvailableOwnedYears()
    }

    override fun observeAvailableOwnedShelves(): Flow<List<String>> {
        return projectionDao?.observeAvailableOwnedShelves() ?: super.observeAvailableOwnedShelves()
    }

    override fun observeAvailableOwnedGenres(): Flow<List<String>> {
        val dao = projectionDao ?: return super.observeAvailableOwnedGenres()
        return dao.observeOwnedGenresJson().map { jsonRows ->
            val set = sortedSetOf<String>()
            for (raw in jsonRows) {
                val parsed: List<String> = runCatching {
                    gson.fromJson<List<String>>(raw, stringListType) ?: emptyList()
                }.getOrDefault(emptyList())
                for (g in parsed) {
                    val trimmed = g.trim()
                    if (trimmed.isNotEmpty()) set.add(trimmed)
                }
            }
            set.toList()
        }
    }

    override fun observeBookById(id: String): Flow<Book?> {
        return bookDao.observeById(id).map { it?.toDomain() }
    }

    override suspend fun getBookById(id: String): Book? {
        return bookDao.getById(id)?.toDomain()
    }

    override suspend fun findDuplicateByIsbn(isbn: String): Book? {
        val parsed = IsbnUtils.parseIdentifier(isbn)
        parsed.isbn13?.let { i13 ->
            bookDao.findByIsbn(i13)?.let { return it.toDomain() }
        }
        parsed.isbn10?.let { i10 ->
            bookDao.findByIsbn(i10)?.let { return it.toDomain() }
        }
        parsed.asin?.let { code ->
            bookDao.findByAsin(code)?.let { return it.toDomain() }
        }
        val clean = IsbnUtils.sanitize(isbn)
        if (clean.isNotBlank()) {
            bookDao.findByIsbn(clean)?.let { return it.toDomain() }
            val normalized13 = IsbnUtils.normalizeToIsbn13(clean)
            if (normalized13 != null && normalized13 != clean) {
                bookDao.findByIsbn(normalized13)?.let { return it.toDomain() }
            }
        }
        return null
    }

    override suspend fun findDuplicateByAsin(asin: String): Book? {
        val extracted = IsbnUtils.extractAsin(asin) ?: return null
        return bookDao.findByAsin(extracted)?.toDomain()
    }

    override suspend fun findDuplicateByTitleAndAuthor(title: String, author: String?): Book? {
        val trimmedTitle = title.trim()
        if (trimmedTitle.isBlank()) return null
        val candidates = bookDao.findByExactTitle(trimmedTitle).map { it.toDomain() }
        if (candidates.isEmpty()) return null
        if (author.isNullOrBlank()) return candidates.first()
        val normalizedAuthor = author.trim().lowercase()
        return candidates.firstOrNull { book ->
            book.authors.any { it.trim().lowercase() == normalizedAuthor }
        }
    }

    override suspend fun upsertBook(book: Book, triggerBackup: Boolean) {
        val dao = sagaDao
        val resolved = if (dao == null) {
            AudiobookCategoryNormalizer.normalize(book)
        } else {
            val allSagas = dao.getAllSagasOnce()
            val byId = allSagas.associateBy { it.id }.toMutableMap()
            val byKey = allSagas.associateBy { SagaNameNormalizer.normalizeKey(it.name) }.toMutableMap()
            resolveSagaAssociation(AudiobookCategoryNormalizer.normalize(book), dao, byId, byKey)
        }
        bookDao.upsert(resolved.toEntity())
        if (triggerBackup) {
            scheduleBackup()
        }
    }

    override suspend fun upsertBooks(books: List<Book>, triggerBackup: Boolean) {
        if (books.isEmpty()) return
        val dao = sagaDao
        val resolved = if (dao == null) {
            books.map { AudiobookCategoryNormalizer.normalize(it) }
        } else {
            val allSagas = dao.getAllSagasOnce()
            val byId = allSagas.associateBy { it.id }.toMutableMap()
            val byKey = allSagas.associateBy { SagaNameNormalizer.normalizeKey(it.name) }.toMutableMap()
            books.map { book ->
                resolveSagaAssociation(AudiobookCategoryNormalizer.normalize(book), dao, byId, byKey)
            }
        }
        bookDao.upsertAll(resolved.map { it.toEntity() })
        if (triggerBackup) {
            scheduleBackup()
        }
    }

    private suspend fun resolveSagaAssociation(
        book: Book,
        dao: SagaDao,
        sagasById: MutableMap<Long, SagaEntity>,
        sagasByKey: MutableMap<String, SagaEntity>
    ): Book {
        // Preserve explicit valid sagaId associations (e.g. digital novels linked manually to a Saga)
        book.sagaId?.let { sid ->
            sagasById[sid]?.let { explicitSaga ->
                if (explicitSaga.coverUrl.isNullOrBlank() && !book.coverUrl.isNullOrBlank()) {
                    val updated = explicitSaga.copy(coverUrl = book.coverUrl)
                    dao.update(updated)
                    sagasById[updated.id] = updated
                    sagasByKey[SagaNameNormalizer.normalizeKey(updated.name)] = updated
                }
                return book.copy(sagaId = explicitSaga.id, seriesName = explicitSaga.name)
            }
        }

        val rawSeries = SeriesNameGuard.sanitize(book.seriesName, book.publisher)
        if (rawSeries == null) {
            return if (book.sagaId != null || book.seriesName != null) {
                book.copy(sagaId = null, seriesName = null)
            } else book
        }
        val normalizedKey = SagaNameNormalizer.normalizeKey(rawSeries)
        if (normalizedKey.isBlank()) return book

        val matched = sagasByKey[normalizedKey]
        if (matched != null) {
            if (matched.coverUrl.isNullOrBlank() && !book.coverUrl.isNullOrBlank()) {
                val updated = matched.copy(coverUrl = book.coverUrl)
                dao.update(updated)
                sagasById[updated.id] = updated
                sagasByKey[normalizedKey] = updated
            }
            return book.copy(sagaId = matched.id, seriesName = matched.name)
        }

        val cleanName = SagaNameNormalizer.cleanSeriesName(rawSeries).ifBlank { rawSeries }
        val newSaga = SagaEntity(
            name = cleanName,
            mediaType = book.category.name,
            coverUrl = book.coverUrl?.takeIf { it.isNotBlank() }
        )
        val newId = dao.insert(newSaga)
        val stored = newSaga.copy(id = newId)
        sagasById[newId] = stored
        sagasByKey[normalizedKey] = stored
        return book.copy(sagaId = newId, seriesName = cleanName)
    }

    override suspend fun updatePalPriority(id: String, priority: Int) {
        bookDao.updatePalPriority(id, priority)
        scheduleBackup()
    }

    override suspend fun deleteBook(id: String) {
        bookDao.deleteById(id)
        scheduleBackup()
    }

    override suspend fun getBookCount(): Int = bookDao.getCount()
}
