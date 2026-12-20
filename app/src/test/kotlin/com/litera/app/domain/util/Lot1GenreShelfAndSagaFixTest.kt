package com.litera.app.domain.util

import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookEntity
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.data.remote.BnfXmlParser
import com.litera.app.data.repository.BookRepositoryImpl
import com.litera.app.data.repository.SagaRepositoryImpl
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class Lot1GenreShelfAndSagaFixTest {

    @Test
    fun `updateSaga updates existing entry in place without creating duplicate`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val sagaRepo = SagaRepositoryImpl.forTesting(sagaDao, bookDao)

        bookDao.upsertAll(
            listOf(
                Book(id = "b1", title = "Tome 1", seriesVolume = 1.0).toEntity(),
                Book(id = "b2", title = "Tome 2", seriesVolume = 2.0).toEntity()
            )
        )

        val created = sagaRepo.createSagaWithBooks(
            name = "Chroniques Anciennes",
            mediaType = BookCategory.BOOK,
            totalExpectedVolumes = 3,
            description = "Première description",
            selectedBooksWithVolumes = listOf("b1" to 1.0, "b2" to 2.0)
        )

        val updated = sagaRepo.updateSaga(created.copy(name = "Chroniques d'Orion", totalExpectedVolumes = 5))

        val allSagas = sagaDao.getAllSagasOnce()
        assertEquals(1, allSagas.size)
        assertEquals(created.id, updated.id)
        assertEquals("Chroniques d'Orion", allSagas.first().name)
        assertEquals("Chroniques d'Orion", bookDao.getById("b1")?.seriesName)
        assertEquals("Chroniques d'Orion", bookDao.getById("b2")?.seriesName)
        assertEquals(created.id, bookDao.getById("b1")?.sagaId)
        assertEquals(created.id, bookDao.getById("b2")?.sagaId)
    }

    @Test
    fun `updateSaga merges books into target saga and deletes old entry on name collision`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val sagaRepo = SagaRepositoryImpl.forTesting(sagaDao, bookDao)

        bookDao.upsertAll(
            listOf(
                Book(id = "a1", title = "Dune 1").toEntity(),
                Book(id = "a2", title = "Dune 2").toEntity()
            )
        )

        val target = sagaRepo.createSagaWithBooks(
            name = "Cycle de Dune",
            mediaType = BookCategory.BOOK,
            totalExpectedVolumes = 6,
            description = null,
            selectedBooksWithVolumes = listOf("a1" to 1.0)
        )
        val source = sagaRepo.createSagaWithBooks(
            name = "Dune Poche",
            mediaType = BookCategory.BOOK,
            totalExpectedVolumes = null,
            description = "Description source",
            selectedBooksWithVolumes = listOf("a2" to 2.0)
        )

        val merged = sagaRepo.updateSaga(source.copy(name = "cycle de dune"))

        val allSagas = sagaDao.getAllSagasOnce()
        assertEquals(1, allSagas.size)
        assertEquals(target.id, merged.id)
        assertEquals(target.id, bookDao.getById("a2")?.sagaId)
        assertEquals("Cycle de Dune", bookDao.getById("a2")?.seriesName)
        assertEquals("Description source", allSagas.first().description)
    }

    @Test
    fun `publisher and editorial collection names never prefill seriesName`() = runBlocking {
        assertNull(SeriesNameGuard.sanitize("Pocket"))
        assertNull(SeriesNameGuard.sanitize("J'ai Lu"))
        assertNull(SeriesNameGuard.sanitize("Hugo Roman"))
        assertNull(SeriesNameGuard.sanitize("Le Livre de Poche"))
        assertNull(SeriesNameGuard.sanitize("Actes Sud", publisher = "Actes Sud"))
        assertEquals("Les Sept Sœurs", SeriesNameGuard.sanitize("Les Sept Sœurs", publisher = "Pocket"))

        val bnfCollectionOnlyXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:mxc="info:lc/xmlns/marcxchange-v2">
              <srw:records><srw:record><srw:recordData>
                <mxc:record>
                  <mxc:datafield tag="200"><mxc:subfield code="a">La Femme de ménage</mxc:subfield></mxc:datafield>
                  <mxc:datafield tag="214"><mxc:subfield code="c">J'ai lu</mxc:subfield><mxc:subfield code="d">2023</mxc:subfield></mxc:datafield>
                  <mxc:datafield tag="225"><mxc:subfield code="a">J'ai lu</mxc:subfield><mxc:subfield code="v">14102</mxc:subfield></mxc:datafield>
                  <mxc:datafield tag="410"><mxc:subfield code="t">Pocket</mxc:subfield><mxc:subfield code="v">18200</mxc:subfield></mxc:datafield>
                </mxc:record>
              </srw:recordData></srw:record></srw:records>
            </srw:searchRetrieveResponse>
        """.trimIndent()

        val parsed = BnfXmlParser.parseUnimarc(bnfCollectionOnlyXml, "9782290391174")
        assertNotNull(parsed)
        assertNull(parsed!!.seriesName)
        assertNull(parsed.seriesVolume)

        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val bookRepo = BookRepositoryImpl.forTesting(bookDao, sagaDao)
        bookRepo.upsertBook(
            Book(id = "p1", title = "Roman Test", publisher = "Pocket", seriesName = "Pocket"),
            triggerBackup = false
        )
        assertEquals(0, sagaDao.getAllSagasOnce().size)
        assertNull(bookDao.getById("p1")?.seriesName)
        assertNull(bookDao.getById("p1")?.sagaId)
    }

    @Test
    fun `GenreShelfCatalog aligns shelves with book genres and normalizes api genres`() {
        assertEquals("Romance", GenreShelfCatalog.suggestShelf(listOf("Romance")))
        assertEquals("Dark Romance", GenreShelfCatalog.suggestShelf(listOf("Dark Romance", "Romance")))
        assertEquals("Fantasy / Romantasy", GenreShelfCatalog.suggestShelf(listOf("Romantasy")))
        assertEquals("Fantasy / Romantasy", GenreShelfCatalog.suggestShelf(listOf("Fantasy")))
        assertEquals("Thriller / Policier", GenreShelfCatalog.suggestShelf(listOf("Fiction / Thrillers / Suspense")))
        assertEquals("BD / Manga", GenreShelfCatalog.suggestShelf(emptyList(), BookCategory.COMIC))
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
