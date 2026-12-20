package com.litera.app.domain.util

import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookEntity
import com.litera.app.data.local.BookQueryBuilder
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.data.repository.BookRepositoryImpl
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.Saga
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DigitalSagaAndShelfFilterTest {

    @Test
    fun `digital novel linked to a saga appears in groupBySeries while keeping independent location shelf`() {
        val saga = Saga(
            id = 42L,
            name = "Chroniques Kindle",
            mediaType = BookCategory.BOOK,
            totalExpectedVolumes = 3
        )
        val digitalBook = Book(
            id = "dig-1",
            title = "Tome 1 : L'Éveil",
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.KINDLE_AZW,
            platform = "Kindle",
            location = "Dark Romance",
            category = BookCategory.BOOK,
            sagaId = 42L,
            seriesName = "Chroniques Kindle",
            seriesVolume = 1.0
        )

        val summaries = LibraryAnalytics.groupBySeries(listOf(digitalBook), listOf(saga))
        assertEquals(1, summaries.size)
        assertEquals(42L, summaries.first().sagaId)
        assertEquals("Chroniques Kindle", summaries.first().seriesName)
        assertEquals(listOf("dig-1"), summaries.first().books.map { it.id })
        assertEquals("Dark Romance", summaries.first().books.first().location)
    }

    @Test
    fun `BookRepositoryImpl preserves explicit sagaId association even when series name would trigger guard`() = runBlocking {
        val bookDao = LocalBookDao()
        val sagaDao = LocalSagaDao()
        val repo = BookRepositoryImpl.forTesting(bookDao, sagaDao)

        val explicitSagaId = sagaDao.insert(
            SagaEntity(
                name = "Collection",
                mediaType = BookCategory.BOOK.name
            )
        )

        val digitalBook = Book(
            id = "dig-explicit",
            title = "Roman Numérique",
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.KINDLE_AZW,
            platform = "Kindle",
            location = "Romance",
            sagaId = explicitSagaId,
            seriesName = "Collection",
            seriesVolume = 1.0
        )

        repo.upsertBook(digitalBook, triggerBackup = false)

        val stored = bookDao.getById("dig-explicit")
        assertEquals(explicitSagaId, stored?.sagaId)
        assertEquals("Collection", stored?.seriesName)
        assertEquals("Romance", stored?.location)
    }

    @Test
    fun `BookQueryBuilder filters strictly by books location and counts location in activeFilterCount`() {
        val filter = BookFilter(location = "Fantasy / Romantasy")
        assertEquals(1, filter.activeFilterCount)

        val query = BookQueryBuilder.build(filter, BookSort.DATE_ADDED_DESC)
        assertTrue(query.sql.contains("AND books.location = ?"))
        assertFalse(query.sql.contains("books.platform = ?"))
    }

    private class LocalSagaDao : SagaDao {
        private val map = linkedMapOf<Long, SagaEntity>()
        private var nextId = 1L
        override fun observeAllSagas(): Flow<List<SagaEntity>> = MutableStateFlow(map.values.toList())
        override suspend fun getAllSagasOnce(): List<SagaEntity> = map.values.toList()
        override fun observeSagaById(id: Long): Flow<SagaEntity?> = MutableStateFlow(map[id])
        override suspend fun getSagaById(id: Long): SagaEntity? = map[id]
        override suspend fun insert(saga: SagaEntity): Long {
            val id = if (saga.id > 0L) saga.id else nextId++
            map[id] = saga.copy(id = id)
            return id
        }
        override suspend fun update(saga: SagaEntity) { map[saga.id] = saga }
        override suspend fun upsertAll(sagas: List<SagaEntity>) { sagas.forEach { insert(it) } }
        override suspend fun deleteById(id: Long) { map.remove(id) }
        override suspend fun deleteAll() { map.clear() }
    }

    private class LocalBookDao : BookDao {
        private val map = linkedMapOf<String, BookEntity>()
        override fun observeBooksCount(query: SupportSQLiteQuery): Flow<Int> =
            error("Raw SQL requires Room")
        override fun getBooksPaged(query: SupportSQLiteQuery): PagingSource<Int, BookEntity> = throw UnsupportedOperationException()
        override fun observeAllBooks(): Flow<List<BookEntity>> = MutableStateFlow(map.values.toList())
        override suspend fun getAllBooksOnce(): List<BookEntity> = map.values.toList()
        override fun observeById(id: String): Flow<BookEntity?> = MutableStateFlow(map[id])
        override suspend fun getById(id: String): BookEntity? = map[id]
        override suspend fun findByIsbn(isbn: String): BookEntity? = null
        override suspend fun findByAsin(asin: String): BookEntity? = null
        override suspend fun findByAbsItemId(absItemId: String): BookEntity? = null
        override suspend fun findByExactTitle(title: String): List<BookEntity> = emptyList()
        override suspend fun upsert(book: BookEntity) { map[book.id] = book }
        override suspend fun upsertAll(books: List<BookEntity>) { books.forEach { map[it.id] = it } }
        override suspend fun deleteById(id: String) { map.remove(id) }
        override suspend fun deleteAll() { map.clear() }
        override suspend fun getCount(): Int = map.size
        override suspend fun updatePalPriority(id: String, priority: Int) {}
        override suspend fun updateLocalCoverPath(id: String, path: String) {}
        override suspend fun updateBookSaga(bookId: String, sagaId: Long?, seriesName: String?, seriesVolume: Double?) {}
        override suspend fun updateSeriesNameForSaga(sagaId: Long, seriesName: String) {}
        override suspend fun reassignBooksToSaga(sourceSagaId: Long, targetSagaId: Long, targetSeriesName: String) {}
        override suspend fun clearSagaReference(sagaId: Long) {}
    }
}
