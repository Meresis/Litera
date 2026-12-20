package com.litera.app.data.local

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.backup.BackupRestoreHelper
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.di.DatabaseModule
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.Saga
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class SagaAndMediaMigrationTest {

    @Test
    fun `migration 3 to 4 creates sagas table, adds media columns, classifies BD and Audio, and migrates existing series`() {
        val fakeDb = RecordingFakeSupportDb(
            legacySeriesRows = listOf(
                Triple("b1", "Astérix", "COMIC"),
                Triple("b2", "asterix", "COMIC"),
                Triple("b3", "Dune", "BOOK")
            )
        )

        DatabaseModule.MIGRATION_3_4.migrate(fakeDb.asSupportDb())

        assertTrue(fakeDb.executedSql.any { it.contains("CREATE TABLE IF NOT EXISTS `sagas`") })
        assertTrue(fakeDb.executedSql.any { it.contains("ADD COLUMN `bookCategory`") })
        assertTrue(fakeDb.executedSql.any { it.contains("ADD COLUMN `illustrator`") })
        assertTrue(fakeDb.executedSql.any { it.contains("ADD COLUMN `colorist`") })
        assertTrue(fakeDb.executedSql.any { it.contains("ADD COLUMN `narrator`") })
        assertTrue(fakeDb.executedSql.any { it.contains("ADD COLUMN `durationMinutes`") })
        assertTrue(fakeDb.executedSql.any { it.contains("ADD COLUMN `audioSource`") })
        assertTrue(fakeDb.executedSql.any { it.contains("ADD COLUMN `sagaId`") })
        assertTrue(fakeDb.executedSql.any { it.contains("SET `bookCategory` = 'COMIC'") })
        assertTrue(fakeDb.executedSql.any { it.contains("SET `bookCategory` = 'AUDIOBOOK'") })
        assertTrue(fakeDb.executedSql.any { it.contains("CREATE VIRTUAL TABLE IF NOT EXISTS `books_fts`") && it.contains("`narrator`") })
        assertTrue(fakeDb.executedSql.any { it.contains("INSERT INTO `books_fts`(`books_fts`) VALUES('rebuild')") })

        // "Astérix" et "asterix" doivent être fusionnés en une seule Saga
        assertEquals(2, fakeDb.insertedSagas.size)
        assertEquals(3, fakeDb.updatedBookSagaBindings.size)
        val b1Saga = fakeDb.updatedBookSagaBindings.first { it.first == "b1" }.second
        val b2Saga = fakeDb.updatedBookSagaBindings.first { it.first == "b2" }.second
        assertEquals(b1Saga, b2Saga)
    }

    @Test
    fun `BookEntity mapper preserves BD and Audiobook fields and BookCategory`() {
        val comic = Book(
            id = "c1",
            title = "Astérix le Gaulois",
            authors = listOf("René Goscinny"),
            illustrator = "Albert Uderzo",
            colorist = "Thierry Mébarki",
            category = BookCategory.COMIC,
            physicalFormat = PhysicalFormat.BD_MANGA,
            sagaId = 42L,
            seriesName = "Astérix",
            seriesVolume = 1.0
        )
        val audio = Book(
            id = "a1",
            title = "Le Seigneur des Anneaux",
            authors = listOf("J.R.R. Tolkien"),
            narrator = "Thierry Janssen",
            durationMinutes = 1145,
            audioSource = "Audible",
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.AUDIOBOOK,
            category = BookCategory.AUDIOBOOK
        )

        val roundComic = comic.toEntity().toDomain()
        assertEquals(BookCategory.COMIC, roundComic.category)
        assertEquals("Albert Uderzo", roundComic.illustrator)
        assertEquals("Thierry Mébarki", roundComic.colorist)
        assertEquals(42L, roundComic.sagaId)

        val roundAudio = audio.toEntity().toDomain()
        assertEquals(BookCategory.AUDIOBOOK, roundAudio.category)
        assertEquals("Thierry Janssen", roundAudio.narrator)
        assertEquals(1145, roundAudio.durationMinutes)
        assertEquals("Audible", roundAudio.audioSource)
        assertEquals("19h 05min", roundAudio.formattedDuration)
    }

    @Test
    fun `BackupSerializer v1 legacy json without category and sagas restores cleanly with auto classification`() = runBlocking {
        val legacyJson = """
            {
              "schemaVersion": 1,
              "bookCount": 2,
              "books": [
                {
                  "id": "legacy-bd",
                  "title": "BlackSad T1",
                  "authors": ["Juan Diaz Canales"],
                  "publisher": "Dargaud",
                  "seriesName": "Blacksad",
                  "seriesVolume": 1.0,
                  "mediaType": "PHYSICAL",
                  "physicalFormat": "BD_MANGA",
                  "readingStatus": "READ"
                },
                {
                  "id": "legacy-audio",
                  "title": "Project Hail Mary",
                  "authors": ["Andy Weir"],
                  "mediaType": "DIGITAL",
                  "digitalFormat": "AUDIOBOOK",
                  "readingStatus": "TO_READ"
                }
              ]
            }
        """.trimIndent()

        val bundle = BackupSerializer.fromJsonBundle(legacyJson)
        assertEquals(2, bundle.books.size)
        assertEquals(BookCategory.COMIC, bundle.books[0].category)
        assertEquals(BookCategory.AUDIOBOOK, bundle.books[1].category)

        val sagaDao = InMemoryTestSagaDao()
        val bookDao = InMemoryTestBookDao()
        val restored = BackupRestoreHelper.restoreBundleToDatabase(sagaDao, bookDao, bundle, replaceExisting = true)
        assertEquals(2, restored.size)
        assertEquals(1, sagaDao.getAllSagasOnce().size)
        assertNotNull(restored.first { it.id == "legacy-bd" }.sagaId)
    }

    @Test
    fun `json v2 and csv roundtrip preserve sagas, BD creators and audio duration`() {
        val saga = Saga(id = 7L, name = "L'Arabe du futur", mediaType = BookCategory.COMIC, totalExpectedVolumes = 6)
        val bd = Book(
            id = "bd-1",
            title = "L'Arabe du futur 1",
            authors = listOf("Riad Sattouf"),
            illustrator = "Riad Sattouf",
            colorist = "Clémence Sapin",
            seriesName = "L'Arabe du futur",
            seriesVolume = 1.0,
            sagaId = 7L,
            category = BookCategory.COMIC,
            physicalFormat = PhysicalFormat.BD_MANGA
        )
        val audio = Book(
            id = "au-1",
            title = "Sapiens Audio",
            authors = listOf("Yuval Noah Harari"),
            narrator = "Guillaume Orsat",
            durationMinutes = 910,
            audioSource = "Audible",
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.AUDIOBOOK,
            category = BookCategory.AUDIOBOOK
        )

        val json = BackupSerializer.toJson(listOf(bd, audio), pretty = false, sagas = listOf(saga))
        val bundle = BackupSerializer.fromJsonBundle(json)
        assertEquals(1, bundle.sagas.size)
        assertEquals(6, bundle.sagas.first().totalExpectedVolumes)
        assertEquals("Clémence Sapin", bundle.books[0].colorist)
        assertEquals(910, bundle.books[1].durationMinutes)

        val csv = BackupSerializer.toCsv(listOf(bd, audio))
        val csvBooks = BackupSerializer.fromCsv(csv)
        assertEquals(BookCategory.COMIC, csvBooks[0].category)
        assertEquals("Riad Sattouf", csvBooks[0].illustrator)
        assertEquals(BookCategory.AUDIOBOOK, csvBooks[1].category)
        assertEquals("Guillaume Orsat", csvBooks[1].narrator)
        assertEquals(910, csvBooks[1].durationMinutes)
        assertEquals("Audible", csvBooks[1].audioSource)
    }

    private class InMemoryTestSagaDao : SagaDao {
        private val map = linkedMapOf<Long, SagaEntity>()
        private var nextId = 1L
        private val flow = MutableStateFlow<List<SagaEntity>>(emptyList())

        override fun observeAllSagas(): Flow<List<SagaEntity>> = flow
        override suspend fun getAllSagasOnce(): List<SagaEntity> = map.values.toList()
        override fun observeSagaById(id: Long): Flow<SagaEntity?> = MutableStateFlow(map[id])
        override suspend fun getSagaById(id: Long): SagaEntity? = map[id]
        override suspend fun insert(saga: SagaEntity): Long {
            val id = if (saga.id > 0L) saga.id else nextId++
            nextId = maxOf(nextId, id + 1L)
            map[id] = saga.copy(id = id)
            flow.value = map.values.toList()
            return id
        }
        override suspend fun update(saga: SagaEntity) {
            map[saga.id] = saga
            flow.value = map.values.toList()
        }
        override suspend fun upsertAll(sagas: List<SagaEntity>) {
            sagas.forEach { insert(it) }
        }
        override suspend fun deleteById(id: Long) {
            map.remove(id)
            flow.value = map.values.toList()
        }
        override suspend fun deleteAll() {
            map.clear()
            flow.value = emptyList()
        }
    }

    private class InMemoryTestBookDao : BookDao {
        private val map = linkedMapOf<String, BookEntity>()
        override fun observeBooksCount(query: SupportSQLiteQuery): Flow<Int> =
            error("Raw SQL requires Room")
        override fun getBooksPaged(query: SupportSQLiteQuery) = throw UnsupportedOperationException()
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

    private class RecordingFakeSupportDb(
        private val legacySeriesRows: List<Triple<String, String, String>>
    ) {
        val executedSql = mutableListOf<String>()
        val insertedSagas = mutableListOf<Pair<Long, String>>()
        val updatedBookSagaBindings = mutableListOf<Pair<String, Long>>()
        private var autoSagaId = 1L

        fun asSupportDb(): SupportSQLiteDatabase {
            return Proxy.newProxyInstance(
                SupportSQLiteDatabase::class.java.classLoader,
                arrayOf(SupportSQLiteDatabase::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "execSQL" -> {
                        val sql = args?.getOrNull(0) as? String ?: ""
                        executedSql.add(sql)
                        if (args != null && args.size >= 2) {
                            @Suppress("UNCHECKED_CAST")
                            val bindArgs = args[1] as? Array<out Any?> ?: emptyArray()
                            if (sql.contains("INSERT INTO `sagas`") && bindArgs.isNotEmpty()) {
                                val id = autoSagaId++
                                val name = bindArgs[0]?.toString().orEmpty()
                                insertedSagas.add(id to name)
                            } else if (sql.contains("SET `sagaId` = ? WHERE `id` = ?") && bindArgs.size >= 2) {
                                val sid = (bindArgs[0] as Number).toLong()
                                val bid = bindArgs[1] as String
                                updatedBookSagaBindings.add(bid to sid)
                            }
                        }
                        Unit
                    }
                    "query" -> {
                        val q = args?.getOrNull(0)?.toString().orEmpty()
                        if (q.contains("last_insert_rowid", ignoreCase = true)) {
                            val lastId = insertedSagas.lastOrNull()?.first ?: 0L
                            createCursorProxy(listOf(arrayOf<Any?>(lastId)))
                        } else {
                            createCursorProxy(
                                legacySeriesRows.map { (id, name, cat) -> arrayOf<Any?>(id, name, cat, null) }
                            )
                        }
                    }
                    else -> null
                }
            } as SupportSQLiteDatabase
        }

        private fun createCursorProxy(rows: List<Array<Any?>>): Cursor {
            var pos = -1
            return Proxy.newProxyInstance(
                Cursor::class.java.classLoader,
                arrayOf(Cursor::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "moveToNext" -> {
                        pos++
                        pos < rows.size
                    }
                    "moveToFirst" -> {
                        pos = 0
                        rows.isNotEmpty()
                    }
                    "getCount" -> rows.size
                    "getString" -> rows[pos][(args!![0] as Int)]?.toString()
                    "getLong" -> (rows[pos][(args!![0] as Int)] as Number).toLong()
                    "getInt" -> (rows[pos][(args!![0] as Int)] as Number).toInt()
                    "isNull" -> rows[pos][(args!![0] as Int)] == null
                    "close" -> Unit
                    else -> null
                }
            } as Cursor
        }
    }
}
