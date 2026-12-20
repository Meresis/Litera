package com.litera.app.domain.util

import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookEntity
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.data.repository.BookRepositoryImpl
import com.litera.app.data.repository.SagaRepositoryImpl
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.ReadingStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SagaManagementTest {

    @Test
    fun `SagaNameNormalizer normalizes accents and extracts series from titles`() {
        assertEquals(
            SagaNameNormalizer.normalizeKey("L'Épée de Vérité"),
            SagaNameNormalizer.normalizeKey("l epee de verite")
        )
        val t1 = SagaNameNormalizer.extractSeriesFromTitle("Astérix, Tome 12 : Astérix aux Jeux olympiques")
        assertNotNull(t1)
        assertEquals("Astérix", t1!!.seriesName)
        assertEquals(12.0, t1.volumeNumber ?: 0.0, 0.001)

        val t2 = SagaNameNormalizer.extractSeriesFromTitle("Blackwater - Vol. 2.5 (La digue)")
        assertNotNull(t2)
        assertEquals("Blackwater", t2!!.seriesName)
        assertEquals(2.5, t2.volumeNumber ?: 0.0, 0.001)
    }

    @Test
    fun `importing books auto-creates and reuses normalized Saga via BookRepositoryImpl`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val bookRepo = BookRepositoryImpl.forTesting(bookDao, sagaDao)

        bookRepo.upsertBook(
            Book(id = "b1", title = "Astérix 1", seriesName = "Astérix", seriesVolume = 1.0, category = BookCategory.COMIC),
            triggerBackup = false
        )
        bookRepo.upsertBook(
            Book(id = "b2", title = "Astérix 2", seriesName = "asterix", seriesVolume = 2.0, category = BookCategory.COMIC),
            triggerBackup = false
        )

        val sagas = sagaDao.getAllSagasOnce()
        assertEquals(1, sagas.size)
        val storedBooks = bookDao.getAllBooksOnce()
        assertEquals(2, storedBooks.size)
        assertEquals(sagas.first().id, storedBooks[0].sagaId)
        assertEquals(sagas.first().id, storedBooks[1].sagaId)
    }

    @Test
    fun `manual saga creation attaches existing books and adds missing volumes to wishlist`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val sagaRepo = SagaRepositoryImpl.forTesting(sagaDao, bookDao)

        bookDao.upsertAll(
            listOf(
                Book(id = "d1", title = "Dune", authors = listOf("Frank Herbert")).toEntity(),
                Book(id = "d3", title = "Les Enfants de Dune", authors = listOf("Frank Herbert")).toEntity()
            )
        )

        val saga = sagaRepo.createSagaWithBooks(
            name = "Cycle de Dune",
            mediaType = BookCategory.BOOK,
            totalExpectedVolumes = 4,
            description = "Saga SF culte",
            selectedBooksWithVolumes = listOf("d1" to 1.0, "d3" to 3.0)
        )

        val attached = bookDao.getAllBooksOnce().filter { it.sagaId == saga.id }
        assertEquals(2, attached.size)
        assertEquals(1.0, bookDao.getById("d1")?.seriesVolume ?: 0.0, 0.001)
        assertEquals("Cycle de Dune", bookDao.getById("d3")?.seriesName)

        val addedWishlist = sagaRepo.addMissingVolumeToWishlist(saga.id, volumeNumber = 2)
        assertEquals(ReadingStatus.WISHLIST, addedWishlist.readingStatus)
        assertEquals(2.0, addedWishlist.seriesVolume ?: 0.0, 0.001)
        assertEquals(saga.id, addedWishlist.sagaId)
    }

    private class InMemorySagaDao : SagaDao {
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

    private class InMemoryBookDao : BookDao {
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
        override suspend fun updateBookSaga(bookId: String, sagaId: Long?, seriesName: String?, seriesVolume: Double?) {
            map[bookId]?.let { map[bookId] = it.copy(sagaId = sagaId, seriesName = seriesName, seriesVolume = seriesVolume) }
        }
        override suspend fun updateSeriesNameForSaga(sagaId: Long, seriesName: String) {
            map.values.filter { it.sagaId == sagaId }.forEach { map[it.id] = it.copy(seriesName = seriesName) }
        }
        override suspend fun reassignBooksToSaga(sourceSagaId: Long, targetSagaId: Long, targetSeriesName: String) {
            map.values.filter { it.sagaId == sourceSagaId }.forEach {
                map[it.id] = it.copy(sagaId = targetSagaId, seriesName = targetSeriesName)
            }
        }
        override suspend fun clearSagaReference(sagaId: Long) {
            map.values.filter { it.sagaId == sagaId }.forEach { map[it.id] = it.copy(sagaId = null, seriesName = null) }
        }
    }
}
