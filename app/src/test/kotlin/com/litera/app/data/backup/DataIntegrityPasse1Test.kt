package com.litera.app.data.backup

import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.local.AudiobookshelfOriginNormalizer
import com.litera.app.data.local.AudiobookshelfSecretStore
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookEntity
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.BookQueryBuilder
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.data.remote.audiobookshelf.AbsLibraryItemsPage
import com.litera.app.data.remote.audiobookshelf.AbsMeResponse
import com.litera.app.data.remote.audiobookshelf.AudiobookshelfClient
import com.litera.app.data.remote.audiobookshelf.AudiobookshelfJsonParser
import com.litera.app.data.remote.audiobookshelf.AudiobookshelfSyncManager
import com.litera.app.data.remote.drive.DriveFileItem
import com.litera.app.data.remote.drive.DriveFileListResponse
import com.litera.app.data.remote.drive.DriveSyncService
import com.litera.app.data.repository.BookRepositoryImpl
import com.litera.app.data.repository.SagaRepositoryImpl
import com.litera.app.domain.model.AudiobookshelfConfig
import com.litera.app.domain.model.AudiobookshelfLibrary
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ReadingStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DataIntegrityPasse1Test {

    @Test
    fun `D01 restoreBundleToDatabase executes inside transaction wrapper and does not touch data on empty bundle`() = runBlocking {
        val bookDao = TrackingBookDao()
        val sagaDao = TrackingSagaDao()
        val initial = Book(id = "keep-1", title = "Existing Book").toEntity()
        bookDao.upsert(initial)

        val emptyRes = BackupRestoreHelper.restoreBundleToDatabase(
            sagaDao = sagaDao,
            bookDao = bookDao,
            bundle = LiteraBackupBundle(emptyList(), emptyList()),
            replaceExisting = true,
            runInTransaction = { error("Should not start transaction on empty bundle") }
        )
        assertTrue(emptyRes.isEmpty())
        assertEquals(1, bookDao.getAllBooksOnce().size)

        var txEntered = false
        val thrown = runCatching {
            BackupRestoreHelper.restoreBundleToDatabase(
                sagaDao = sagaDao,
                bookDao = bookDao,
                bundle = LiteraBackupBundle(
                    books = listOf(Book(id = "new-1", title = "New Book", seriesName = "Cycle"))
                ),
                replaceExisting = true,
                runInTransaction = { block ->
                    txEntered = true
                    val snapshotBooks = bookDao.getAllBooksOnce()
                    val snapshotSagas = sagaDao.getAllSagasOnce()
                    try {
                        block()
                    } catch (t: Throwable) {
                        // Rollback exact comme SQLite Room transaction
                        bookDao.deleteAll()
                        bookDao.upsertAll(snapshotBooks)
                        sagaDao.deleteAll()
                        sagaDao.upsertAll(snapshotSagas)
                        throw t
                    }
                }
            )
        }
        assertTrue(txEntered)
        assertTrue(thrown.isSuccess)
        assertEquals("new-1", bookDao.getAllBooksOnce().single().id)

        // Simuler une exception pendant upsertAll -> rollback doit préserver "new-1"
        bookDao.failOnUpsertAll = true
        val failedRestore = runCatching {
            BackupRestoreHelper.restoreBundleToDatabase(
                sagaDao = sagaDao,
                bookDao = bookDao,
                bundle = LiteraBackupBundle(books = listOf(Book(id = "bad-2", title = "Corrupted"))),
                replaceExisting = true,
                runInTransaction = { block ->
                    val snapshotBooks = bookDao.getAllBooksOnce()
                    val snapshotSagas = sagaDao.getAllSagasOnce()
                    try {
                        block()
                    } catch (t: Throwable) {
                        bookDao.deleteAll()
                        bookDao.upsertAllUnchecked(snapshotBooks)
                        sagaDao.deleteAll()
                        sagaDao.upsertAll(snapshotSagas)
                        throw t
                    }
                }
            )
        }
        assertTrue(failedRestore.isFailure)
        assertEquals(listOf("new-1"), bookDao.getAllBooksOnce().map { it.id })
    }

    @Test
    fun `D04 collectPaginatedFiles retrieves 2500 covers across variable short pages and guards duplicate tokens`() = runBlocking {
        val allItems = (1..2500).map { idx ->
            DriveFileItem(id = "cover-$idx", name = "book-$idx.jpg", size = "12345")
        }
        var calls = 0
        val collected = DriveSyncService.collectPaginatedFiles { token ->
            calls++
            val start = token?.toInt() ?: 0
            val chunkSize = if (start == 0) 400 else 1000
            val end = (start + chunkSize).coerceAtMost(allItems.size)
            val next = if (end < allItems.size) end.toString() else null
            DriveFileListResponse(files = allItems.subList(start, end), nextPageToken = next)
        }
        assertEquals(2500, collected.size)
        assertEquals("cover-1", collected.first().id)
        assertEquals("cover-2500", collected.last().id)
        assertEquals(4, calls)

        // Token cyclique doit s'arrêter proprement
        var loopCalls = 0
        val guarded = DriveSyncService.collectPaginatedFiles {
            loopCalls++
            DriveFileListResponse(
                files = listOf(DriveFileItem(id = "same-1", name = "same-1.jpg")),
                nextPageToken = "stuck-token"
            )
        }
        assertEquals(1, guarded.size)
        assertEquals(2, loopCalls)
    }

    @Test
    fun `D02 D05 overwrite guards block remote revision mismatch and drop unless forced and transient errors trigger retry`() {
        assertEquals(
            BackupWorker.MasterOverwriteDecision.BLOCK_REMOTE_MODIFIED,
            BackupWorker.evaluateMasterOverwriteGuard(
                lastKnownMasterModified = "2026-12-16T10:00:00Z",
                remoteMasterModified = "2026-12-17T08:00:00Z",
                lastKnownBookCount = 20,
                currentBookCount = 20,
                forceOverwrite = false
            )
        )
        assertEquals(
            BackupWorker.MasterOverwriteDecision.BLOCK_UNEXPECTED_DROP,
            BackupWorker.evaluateMasterOverwriteGuard(
                lastKnownMasterModified = "2026-12-16T10:00:00Z",
                remoteMasterModified = "2026-12-16T10:00:00Z",
                lastKnownBookCount = 50,
                currentBookCount = 5,
                forceOverwrite = false
            )
        )
        assertEquals(
            BackupWorker.MasterOverwriteDecision.ALLOW,
            BackupWorker.evaluateMasterOverwriteGuard(
                lastKnownMasterModified = "2026-12-16T10:00:00Z",
                remoteMasterModified = "2026-12-17T08:00:00Z",
                lastKnownBookCount = 50,
                currentBookCount = 5,
                forceOverwrite = true
            )
        )

        assertTrue(BackupWorker.isTransientDriveFailure(IOException("timeout")))
        val err429 = HttpException(Response.error<String>(429, "rate".toResponseBody("text/plain".toMediaType())))
        val err503 = HttpException(Response.error<String>(503, "unavailable".toResponseBody("text/plain".toMediaType())))
        val err404 = HttpException(Response.error<String>(404, "not found".toResponseBody("text/plain".toMediaType())))
        assertTrue(BackupWorker.isTransientDriveFailure(err429))
        assertTrue(BackupWorker.isTransientDriveFailure(err503))
        assertFalse(BackupWorker.isTransientDriveFailure(err404))
    }

    @Test
    fun `ABS01 ABS02 ABS03 origin binding, cover UUID alignment with auto-repair, and raw pagination work`() = runBlocking {
        val tempDir = Files.createTempDirectory("litera_abs_passe1").toFile()
        try {
            val bookDao = TrackingBookDao()
            val sagaDao = TrackingSagaDao()
            val bookRepo = BookRepositoryImpl.forTesting(bookDao, sagaDao)
            val sagaRepo = SagaRepositoryImpl.forTesting(sagaDao, bookDao)

            // Ancien livre ABS ayant subi le bug du double UUID
            val wrongUuidCover = File(tempDir, "wrong-random-uuid.jpg").apply {
                writeBytes(ByteArray(250) { 0x11 })
            }
            val legacyBrokenBook = Book(
                id = "real-book-id-1",
                title = "Fondation",
                authors = listOf("Isaac Asimov"),
                category = BookCategory.AUDIOBOOK,
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.AUDIOBOOK,
                audioSource = "Audiobookshelf",
                absItemId = "abs-legacy-1",
                localCoverPath = wrongUuidCover.absolutePath
            )
            bookDao.upsert(legacyBrokenBook.toEntity())

            var fetchMeCalledCount = 0
            val secretStore = object : AudiobookshelfSecretStore {
                private var key: String? = "secret-origin-a"
                private var origin: String? = "https://abs-a.example.com"
                override fun getApiKey(): String? = key
                override fun setApiKey(apiKey: String?): Result<Unit> {
                    key = apiKey
                    return Result.success(Unit)
                }
                override fun hasApiKey(): Boolean = !key.isNullOrBlank()
                override fun getBoundOrigin(): String? = origin
                override fun setApiKeyForOrigin(apiKey: String?, origin: String?): Result<Unit> {
                    key = apiKey
                    this.origin = origin
                    return Result.success(Unit)
                }
            }

            // Page 0 contient 2 éléments bruts dont 1 sans titre valide -> rawResultsCount=2, results.size=1
            // Si limit=2 et total=3, la pagination doit quand même demander la page 1!
            val page0Json = """
                {
                  "total": 3,
                  "limit": 2,
                  "page": 0,
                  "results": [
                    {
                      "id": "abs-legacy-1",
                      "libraryId": "lib-1",
                      "media": {
                        "duration": 10000.0,
                        "metadata": { "title": "Fondation", "authors": [{"name": "Isaac Asimov"}] }
                      }
                    },
                    {
                      "id": "abs-broken-item",
                      "libraryId": "lib-1",
                      "media": { "metadata": { "title": "" } }
                    }
                  ]
                }
            """.trimIndent()
            val page1Json = """
                {
                  "total": 3,
                  "limit": 2,
                  "page": 1,
                  "results": [
                    {
                      "id": "abs-new-2",
                      "libraryId": "lib-1",
                      "media": {
                        "duration": 14400.0,
                        "coverPath": "/cover.jpg",
                        "metadata": { "title": "Fondation et Empire", "authors": [{"name": "Isaac Asimov"}] }
                      }
                    }
                  ]
                }
            """.trimIndent()

            val fakeClient = object : AudiobookshelfClient {
                override suspend fun fetchMe(serverUrl: String, apiKey: String): AbsMeResponse {
                    fetchMeCalledCount++
                    return AbsMeResponse(username = "romain", mediaProgress = emptyList())
                }

                override suspend fun fetchBookLibraries(serverUrl: String, apiKey: String) =
                    listOf(AudiobookshelfLibrary(id = "lib-1", name = "Audio", mediaType = "book"))

                override suspend fun fetchLibraryItemsPage(
                    serverUrl: String,
                    apiKey: String,
                    libraryId: String,
                    page: Int,
                    limit: Int
                ): AbsLibraryItemsPage = when (page) {
                    0 -> AudiobookshelfJsonParser.parseLibraryItemsPage(page0Json)
                    else -> AudiobookshelfJsonParser.parseLibraryItemsPage(page1Json)
                }

                override suspend fun downloadItemCover(serverUrl: String, apiKey: String, itemId: String): ByteArray =
                    ByteArray(320) { 0x33 }
            }

            val manager = AudiobookshelfSyncManager.forTesting(
                client = fakeClient,
                secretStore = secretStore,
                bookRepository = bookRepo,
                sagaRepository = sagaRepo,
                coversDir = tempDir,
                configProvider = {
                    AudiobookshelfConfig(
                        serverUrl = "https://abs-a.example.com",
                        hasApiKey = true,
                        selectedLibraryIds = setOf("lib-1")
                    )
                }
            )

            // ABS01 : changer d'origine sans ressaisir le token doit échouer AVANT tout appel réseau
            val mismatchRes = manager.testConnection("https://evil.example.org:8443", "")
            assertTrue(mismatchRes.isFailure)
            assertEquals(0, fetchMeCalledCount)

            assertEquals("http://192.168.1.50:13378", AudiobookshelfOriginNormalizer.extractOrigin("http://192.168.1.50:13378/foo"))
            assertEquals("https://abs.example.com", AudiobookshelfOriginNormalizer.extractOrigin("https://abs.example.com:443/"))

            // ABS02 + ABS03 : sync complète les 2 pages, répare le cover path existant et aligne l'UUID du nouvel item
            val syncRes = manager.sync(isAutoLaunch = false).getOrThrow()
            assertEquals(2, syncRes.totalSynced)

            val repairedLegacy = bookDao.getById("real-book-id-1")!!.toDomain()
            assertEquals("real-book-id-1.jpg", File(repairedLegacy.localCoverPath!!).name)
            assertTrue(File(repairedLegacy.localCoverPath!!).exists())
            assertFalse(wrongUuidCover.exists())

            val importedSecond = bookDao.findByAbsItemId("abs-new-2")!!.toDomain()
            assertNotNull(importedSecond.localCoverPath)
            assertEquals("${importedSecond.id}.jpg", File(importedSecond.localCoverPath!!).name)
            assertTrue(File(importedSecond.localCoverPath!!).exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `P01 upsertBooks loads sagas once per batch and P05 BookQueryBuilder uses id tie-breaker`() = runBlocking {
        val bookDao = TrackingBookDao()
        val sagaDao = TrackingSagaDao()
        val bookRepo = BookRepositoryImpl.forTesting(bookDao, sagaDao)

        val batch = (1..30).map { i ->
            Book(
                id = "b-$i",
                title = "Tome $i",
                seriesName = "Cycle ${i % 5}",
                seriesVolume = i.toDouble()
            )
        }
        bookRepo.upsertBooks(batch, triggerBackup = false)

        assertEquals(1, sagaDao.getAllSagasOnceCalls)
        assertEquals(5, sagaDao.getAllSagasOnce().size)

        BookSort.entries.forEach { sort ->
            val sql = BookQueryBuilder.build(BookFilter(), sort).sql
            assertTrue("Missing books.id tie-breaker in SQL for $sort: $sql", sql.contains("books.id ASC"))
        }
    }

    @Test
    fun `ZIP readZipBundle stages in temp directory and never overwrites covers when archive has no valid books`() {
        val tempRoot = Files.createTempDirectory("litera_zip_staging_test").toFile()
        try {
            val coversDir = File(tempRoot, "covers").apply { mkdirs() }
            val existingCover = File(coversDir, "b-existing.jpg").apply {
                writeText("REAL_COVER_BYTES")
            }

            // Archive ZIP avec couverture de même nom MAIS JSON vide (0 livre)
            val baos = ByteArrayOutputStream()
            ZipOutputStream(baos).use { zip ->
                zip.putNextEntry(ZipEntry("litera_backup.json"))
                zip.write("[]".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("covers/b-existing.jpg"))
                zip.write("MALICIOUS_EMPTY_OVERWRITE".toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            val result = BackupSerializer.readZipBundle(ByteArrayInputStream(baos.toByteArray()), coversDir)
            assertTrue(result.books.isEmpty())
            assertEquals("REAL_COVER_BYTES", existingCover.readText())
            // Aucun répertoire staging résiduel
            val leftovers = tempRoot.listFiles()?.filter { it.name.startsWith(".litera_zip_staging_") }.orEmpty()
            assertTrue(leftovers.isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    private class TrackingSagaDao : SagaDao {
        private val map = linkedMapOf<Long, SagaEntity>()
        private var nextId = 1L
        var getAllSagasOnceCalls = 0

        override fun observeAllSagas(): Flow<List<SagaEntity>> = MutableStateFlow(map.values.toList())
        override suspend fun getAllSagasOnce(): List<SagaEntity> {
            getAllSagasOnceCalls++
            return map.values.toList()
        }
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

    private class TrackingBookDao : BookDao {
        private val map = linkedMapOf<String, BookEntity>()
        private val flow = MutableStateFlow<List<BookEntity>>(emptyList())
        var failOnUpsertAll = false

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
            if (failOnUpsertAll) error("Simulated Room insertion failure")
            upsertAllUnchecked(books)
        }
        fun upsertAllUnchecked(books: List<BookEntity>) {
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
        override suspend fun updateLocalCoverPath(id: String, path: String) {
            map[id]?.let { map[id] = it.copy(localCoverPath = path) }
        }
        override suspend fun updateBookSaga(bookId: String, sagaId: Long?, seriesName: String?, seriesVolume: Double?) {}
        override suspend fun updateSeriesNameForSaga(sagaId: Long, seriesName: String) {}
        override suspend fun reassignBooksToSaga(sourceSagaId: Long, targetSagaId: Long, targetSeriesName: String) {}
        override suspend fun clearSagaReference(sagaId: Long) {}
    }
}
