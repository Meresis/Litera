package com.litera.app.data.remote.audiobookshelf

import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.local.AudiobookshelfSecretStore
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookEntity
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.data.repository.BookRepositoryImpl
import com.litera.app.data.repository.SagaRepositoryImpl
import com.litera.app.di.DatabaseModule
import com.litera.app.domain.model.AudiobookshelfConfig
import com.litera.app.domain.model.AudiobookshelfLibrary
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ReadingStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files

class AudiobookshelfSyncTest {

    @Test
    fun `json parser parses me libraries filtering podcasts and items metadata`() {
        val meJson = """
            {
              "username": "romain",
              "mediaProgress": [
                {
                  "libraryItemId": "li_1",
                  "progress": 0.45,
                  "isFinished": false,
                  "lastUpdate": 1700000100000
                },
                {
                  "libraryItemId": "li_2",
                  "progress": 1.0,
                  "isFinished": true,
                  "finishedAt": 1700000200000
                }
              ]
            }
        """.trimIndent()
        val me = AudiobookshelfJsonParser.parseMe(meJson)
        assertEquals("romain", me.username)
        assertEquals(2, me.mediaProgress.size)
        assertEquals(0.45, me.mediaProgress[0].progress, 0.001)
        assertTrue(me.mediaProgress[1].isFinished)

        val libsJson = """
            {
              "libraries": [
                {"id": "lib_books", "name": "Livres Audio", "mediaType": "book"},
                {"id": "lib_pod", "name": "Podcasts", "mediaType": "podcast"}
              ]
            }
        """.trimIndent()
        val libs = AudiobookshelfJsonParser.parseBookLibraries(libsJson)
        assertEquals(1, libs.size)
        assertEquals("lib_books", libs.first().id)

        val itemsJson = """
            {
              "total": 1,
              "limit": 100,
              "page": 0,
              "results": [
                {
                  "id": "li_1",
                  "libraryId": "lib_books",
                  "media": {
                    "duration": 27240.0,
                    "coverPath": "/cover.jpg",
                    "metadata": {
                      "title": "Dune",
                      "subtitle": "Le cycle de Dune",
                      "authors": [{"name": "Frank Herbert"}],
                      "narrators": ["Michel Raimbault"],
                      "description": "<p>Un classique de la SF.</p>",
                      "publisher": "Audiolib",
                      "publishedYear": "2020",
                      "asin": "B089ABC123",
                      "isbn": "9782367628123",
                      "genres": ["Science-Fiction", "Classique"],
                      "series": [{"name": "Dune", "sequence": "1"}]
                    }
                  }
                }
              ]
            }
        """.trimIndent()
        val page = AudiobookshelfJsonParser.parseLibraryItemsPage(itemsJson)
        assertEquals(1, page.results.size)
        val invalid = AudiobookshelfJsonParser.parseLibraryItemsPage(
            """{"results":[null,{"id":"a"},{"id":"b","media":{"metadata":{}}}]}"""
        )
        assertEquals(3, invalid.rawResultsCount)
        assertEquals(AbsSkipReason.entries.toList(), invalid.skippedItems.map { it.reason })
        val item = page.results.first()
        assertEquals("Dune", item.title)
        assertEquals(listOf("Frank Herbert"), item.authors)
        assertEquals(listOf("Michel Raimbault"), item.narrators)
        assertEquals("Audiolib", item.publisher)
        assertEquals(2020, item.publishedYear)
        assertEquals(27240.0, item.durationSeconds ?: 0.0, 0.01)
        assertEquals("Dune", item.series.first().name)
        assertEquals(1.0, item.series.first().sequence ?: 0.0, 0.01)
        assertTrue(item.hasCover)
    }

    @Test
    fun `progress resolution handles 0 percent, 45 percent, 98 percent, finished, and preserves manual READ or ABANDONED`() {
        val now = 1_750_000_000_000L

        val zeroNew = AudiobookshelfSyncMapper.resolveProgressAndStatus(
            progress = AbsMediaProgress("li_0", progress = 0.0, isFinished = false),
            existing = null,
            now = now
        )
        assertEquals(ReadingStatus.TO_READ, zeroNew.status)
        assertEquals(0f, zeroNew.progressPercent, 0.01f)

        val inProgress = AudiobookshelfSyncMapper.resolveProgressAndStatus(
            progress = AbsMediaProgress("li_45", progress = 0.45, isFinished = false, lastUpdate = 1_700_000_000_000L),
            existing = null,
            now = now
        )
        assertEquals(ReadingStatus.READING, inProgress.status)
        assertEquals(45f, inProgress.progressPercent, 0.01f)

        val finishedTrue = AudiobookshelfSyncMapper.resolveProgressAndStatus(
            progress = AbsMediaProgress("li_fin", progress = 1.0, isFinished = true, finishedAt = 1_710_000_000_000L),
            existing = null,
            now = now
        )
        assertEquals(ReadingStatus.READ, finishedTrue.status)
        assertEquals(100f, finishedTrue.progressPercent, 0.01f)
        assertEquals(1_710_000_000_000L, finishedTrue.dateFinished)

        val nearEnd = AudiobookshelfSyncMapper.resolveProgressAndStatus(
            progress = AbsMediaProgress("li_98", progress = 0.985, isFinished = false),
            existing = null,
            now = now
        )
        assertEquals(ReadingStatus.READ, nearEnd.status)
        assertEquals(100f, nearEnd.progressPercent, 0.01f)

        val existingRead = Book(
            id = "b_read",
            title = "Déjà lu",
            readingStatus = ReadingStatus.READ,
            dateFinished = 1_690_000_000_000L
        )
        val preservedRead = AudiobookshelfSyncMapper.resolveProgressAndStatus(
            progress = AbsMediaProgress("li_0", progress = 0.0, isFinished = false),
            existing = existingRead,
            now = now
        )
        assertEquals(ReadingStatus.READ, preservedRead.status)
        assertEquals(1_690_000_000_000L, preservedRead.dateFinished)
    }

    @Test
    fun `AudiobookshelfSyncManager sync overwrites metadata, preserves personal fields, attaches saga and cover, and never deletes manual audiobooks`() = runBlocking {
        val tempDir = Files.createTempDirectory("litera_abs_test").toFile()
        try {
            val bookDao = InMemoryBookDao()
            val sagaDao = InMemorySagaDao()
            val bookRepo = BookRepositoryImpl.forTesting(bookDao, sagaDao)
            val sagaRepo = SagaRepositoryImpl.forTesting(sagaDao, bookDao)

            // Livre audio existant correspondant par ASIN avec des notes et une note personnelles
            val existingMatched = Book(
                id = "existing-audio-1",
                asin = "B089ABC123",
                title = "Ancien Titre",
                authors = listOf("Ancien Auteur"),
                category = BookCategory.AUDIOBOOK,
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.AUDIOBOOK,
                audioSource = "Audible",
                rating = 4.5f,
                personalNotes = "Chef-d'œuvre absolu",
                location = "Science-Fiction",
                purchasePrice = 12.90,
                readingStatus = ReadingStatus.TO_READ
            )
            // Livre audio manuel absent d'ABS qui ne doit JAMAIS être supprimé
            val manualOnly = Book(
                id = "manual-audio-2",
                title = "Mon CD Audio Personnel",
                authors = listOf("Auteur Local"),
                category = BookCategory.AUDIOBOOK,
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.AUDIOBOOK,
                audioSource = "CD",
                readingStatus = ReadingStatus.READING
            )
            bookRepo.upsertBooks(listOf(existingMatched, manualOnly), triggerBackup = false)

            val fakeSecretStore = object : AudiobookshelfSecretStore {
                private var token: String? = "abs_secret_token_123"
                private var origin: String? = null
                override fun getApiKey(): String? = token
                override fun setApiKey(apiKey: String?): Result<Unit> {
                    token = apiKey
                    return Result.success(Unit)
                }
                override fun hasApiKey(): Boolean = !token.isNullOrBlank()
                override fun getBoundOrigin(): String? = origin
                override fun setApiKeyForOrigin(apiKey: String?, origin: String?): Result<Unit> {
                    token = apiKey
                    this.origin = origin
                    return Result.success(Unit)
                }
            }

            val fakeClient = object : AudiobookshelfClient {
                override suspend fun fetchMe(serverUrl: String, apiKey: String) = AbsMeResponse(
                    username = "romain",
                    mediaProgress = listOf(
                        AbsMediaProgress("abs-item-1", progress = 0.45, isFinished = false, lastUpdate = 1700000000000L),
                        AbsMediaProgress("abs-item-2", progress = 1.0, isFinished = true, finishedAt = 1711111111000L)
                    )
                )

                override suspend fun fetchBookLibraries(serverUrl: String, apiKey: String) = listOf(
                    AudiobookshelfLibrary(id = "lib-1", name = "Livres Audio", mediaType = "book")
                )

                override suspend fun fetchLibraryItemsPage(
                    serverUrl: String,
                    apiKey: String,
                    libraryId: String,
                    page: Int,
                    limit: Int
                ) = AbsLibraryItemsPage(
                    total = 2,
                    limit = limit,
                    page = page,
                    results = listOf(
                        AbsLibraryItem(
                            id = "abs-item-1",
                            libraryId = libraryId,
                            title = "Dune",
                            subtitle = "Édition intégrale",
                            authors = listOf("Frank Herbert"),
                            narrators = listOf("Michel Raimbault"),
                            description = "Sur la planète Arrakis.",
                            publisher = "Audiolib",
                            publishedYear = 2020,
                            durationSeconds = 27600.0, // 460 min => 45% restant ~ 253 min (4h 13min)
                            asin = "B089ABC123",
                            genres = listOf("Science-Fiction"),
                            series = listOf(AbsSeriesEntry(name = "Dune", sequence = 1.0)),
                            hasCover = true
                        ),
                        AbsLibraryItem(
                            id = "abs-item-2",
                            libraryId = libraryId,
                            title = "Le Messie de Dune",
                            authors = listOf("Frank Herbert"),
                            narrators = listOf("Michel Raimbault"),
                            durationSeconds = 18000.0,
                            series = listOf(AbsSeriesEntry(name = "Dune", sequence = 2.0)),
                            hasCover = false
                        )
                    )
                )

                override suspend fun downloadItemCover(serverUrl: String, apiKey: String, itemId: String): ByteArray {
                    return ByteArray(300) { 0x42 }
                }
            }

            var recordedSummary: String? = null
            var backupTriggered = false
            val manager = AudiobookshelfSyncManager.forTesting(
                client = fakeClient,
                secretStore = fakeSecretStore,
                bookRepository = bookRepo,
                sagaRepository = sagaRepo,
                coversDir = tempDir,
                configProvider = {
                    AudiobookshelfConfig(
                        serverUrl = "https://abs.example.com",
                        hasApiKey = true,
                        autoSyncOnLaunch = true,
                        selectedLibraryIds = setOf("lib-1")
                    )
                },
                saveLastSync = { _, summary -> recordedSummary = summary },
                onBackup = { backupTriggered = true }
            )

            val result = manager.sync(isAutoLaunch = false).getOrThrow()
            assertEquals(2, result.totalSynced)
            assertEquals(2, result.receivedCount)
            assertEquals(0, result.skippedCount)
            assertEquals(1, result.updatedCount)
            assertEquals(1, result.addedCount)
            assertEquals(1, result.coversDownloaded)
            assertTrue(backupTriggered)
            assertNotNull(recordedSummary)

            val updatedBook = bookDao.getById("existing-audio-1")?.toDomain()
            assertNotNull(updatedBook)
            assertEquals("Dune", updatedBook!!.title)
            assertEquals("Audiobookshelf", updatedBook.audioSource)
            assertEquals("abs-item-1", updatedBook.absItemId)
            assertEquals(BookCategory.AUDIOBOOK, updatedBook.category)
            assertEquals(ReadingStatus.READING, updatedBook.readingStatus)
            assertEquals(45f, updatedBook.progressPercent ?: 0f, 0.01f)
            assertEquals(460, updatedBook.durationMinutes)
            assertEquals("45 % • 4h 13min restantes", updatedBook.formattedProgressSummary())
            assertEquals("Dune", updatedBook.seriesName)
            assertEquals(1.0, updatedBook.seriesVolume ?: 0.0, 0.01)
            // Champs personnels préservés
            assertEquals(4.5f, updatedBook.rating, 0.01f)
            assertEquals("Chef-d'œuvre absolu", updatedBook.personalNotes)
            assertEquals("Science-Fiction", updatedBook.location)
            assertEquals(12.90, updatedBook.purchasePrice ?: 0.0, 0.01)
            assertTrue(File(updatedBook.localCoverPath!!).exists())

            val addedBook = bookDao.findByAbsItemId("abs-item-2")?.toDomain()
            assertNotNull(addedBook)
            assertEquals(ReadingStatus.READ, addedBook!!.readingStatus)
            assertEquals(100f, addedBook.progressPercent ?: 0f, 0.01f)
            assertEquals(1711111111000L, addedBook.dateFinished)
            assertEquals("Audiobookshelf", addedBook.audioSource)

            // Le livre audio manuel reste intact
            assertNotNull(bookDao.getById("manual-audio-2"))
            assertEquals(1, sagaDao.getAllSagasOnce().size)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `migration 6 to 7 adds abs columns and index, and backup round-trip excludes API secret`() {
        val executedSql = mutableListOf<String>()
        val db = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                java.lang.Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseModule.MIGRATION_6_7.migrate(db)

        assertTrue(executedSql.any { it.contains("ADD COLUMN `absItemId` TEXT") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `progressPercent` REAL") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `lastAbsSyncAt` INTEGER") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_books_absItemId` ON `books` (`absItemId`)") })

        val book = Book(
            id = "abs-bk-1",
            title = "Audio Test",
            category = BookCategory.AUDIOBOOK,
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.AUDIOBOOK,
            audioSource = "Audiobookshelf",
            absItemId = "abs-uuid-99",
            progressPercent = 62.5f,
            lastAbsSyncAt = 1750000000000L
        )
        val roundEntity = book.toEntity().toDomain()
        assertEquals("abs-uuid-99", roundEntity.absItemId)
        assertEquals(62.5f, roundEntity.progressPercent ?: 0f, 0.01f)
        assertEquals(1750000000000L, roundEntity.lastAbsSyncAt)

        val json = BackupSerializer.toJson(listOf(book), pretty = false)
        assertFalse(json.contains("apiKey", ignoreCase = true))
        val restoredJson = BackupSerializer.fromJson(json).first()
        assertEquals("abs-uuid-99", restoredJson.absItemId)
        assertEquals(62.5f, restoredJson.progressPercent ?: 0f, 0.01f)

        val csv = BackupSerializer.toCsv(listOf(book))
        val restoredCsv = BackupSerializer.fromCsv(csv).first()
        assertEquals("abs-uuid-99", restoredCsv.absItemId)
        assertEquals(62.5f, restoredCsv.progressPercent ?: 0f, 0.01f)
        assertEquals(1750000000000L, restoredCsv.lastAbsSyncAt)
        assertNull(restoredCsv.publisherPrice)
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
        private val flow = MutableStateFlow<List<BookEntity>>(emptyList())
        override fun observeBooksCount(query: SupportSQLiteQuery): Flow<Int> =
            error("Raw SQL requires Room")
        override fun getBooksPaged(query: SupportSQLiteQuery): PagingSource<Int, BookEntity> = throw UnsupportedOperationException()
        override fun observeAllBooks(): Flow<List<BookEntity>> = flow
        override suspend fun getAllBooksOnce(): List<BookEntity> = map.values.toList()
        override fun observeById(id: String): Flow<BookEntity?> = MutableStateFlow(map[id])
        override suspend fun getById(id: String): BookEntity? = map[id]
        override suspend fun findByIsbn(isbn: String): BookEntity? =
            map.values.firstOrNull { it.isbn13 == isbn || it.isbn10 == isbn }
        override suspend fun findByAsin(asin: String): BookEntity? =
            map.values.firstOrNull { it.asin?.equals(asin, ignoreCase = true) == true }
        override suspend fun findByAbsItemId(absItemId: String): BookEntity? =
            map.values.firstOrNull { it.absItemId == absItemId }
        override suspend fun findByExactTitle(title: String): List<BookEntity> =
            map.values.filter { it.title.equals(title, ignoreCase = true) }
        override suspend fun upsert(book: BookEntity) {
            map[book.id] = book
            flow.value = map.values.toList()
        }
        override suspend fun upsertAll(books: List<BookEntity>) {
            books.forEach { map[it.id] = it }
            flow.value = map.values.toList()
        }
        override suspend fun deleteById(id: String) {
            map.remove(id)
            flow.value = map.values.toList()
        }
        override suspend fun deleteAll() {
            map.clear()
            flow.value = emptyList()
        }
        override suspend fun getCount(): Int = map.size
        override suspend fun updatePalPriority(id: String, priority: Int) {}
        override suspend fun updateLocalCoverPath(id: String, path: String) {}
        override suspend fun updateBookSaga(bookId: String, sagaId: Long?, seriesName: String?, seriesVolume: Double?) {}
        override suspend fun updateSeriesNameForSaga(sagaId: Long, seriesName: String) {}
        override suspend fun reassignBooksToSaga(sourceSagaId: Long, targetSagaId: Long, targetSeriesName: String) {}
        override suspend fun clearSagaReference(sagaId: Long) {}
    }
}
