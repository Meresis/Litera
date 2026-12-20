package com.litera.app.data.remote

import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookEntity
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.repository.BookRepositoryImpl
import com.litera.app.di.DatabaseModule
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.util.IsbnUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class AmazonAsinSupportTest {

    @Test
    fun `validates and extracts ASIN from raw codes and Amazon URLs`() {
        assertTrue(IsbnUtils.isValidAsin("B0DF4Y9N1Q"))
        assertTrue(IsbnUtils.isValidAsin(" b0df4y9n1q "))
        assertTrue(IsbnUtils.isKindleAsin("B0DF4Y9N1Q"))
        assertFalse(IsbnUtils.isValidAsin("B0SHORT"))
        assertFalse(IsbnUtils.isValidAsin("B0TOOLONG123"))

        val dpUrl = "https://www.amazon.fr/Proie-sous-contrat/dp/B0DK2M8P9Q/ref=sr_1_1?crid=123"
        val parsedDp = IsbnUtils.parseIdentifier(dpUrl)
        assertEquals("B0DK2M8P9Q", parsedDp.asin)
        assertTrue(parsedDp.isAmazonUrl)
        assertTrue(parsedDp.isKindleAsin)
        assertNull(parsedDp.isbn13)

        val gpUrl = "https://www.amazon.fr/gp/product/b0abc12345"
        assertEquals("B0ABC12345", IsbnUtils.extractAsin(gpUrl))

        val mobileUrl = "https://www.amazon.fr/gp/aw/d/B0XYZ98765/"
        assertEquals("B0XYZ98765", IsbnUtils.extractAsin(mobileUrl))

        val isbn10Url = "https://www.amazon.fr/L-etranger/dp/207036822X"
        val parsedIsbnUrl = IsbnUtils.parseIdentifier(isbn10Url)
        assertEquals("207036822X", parsedIsbnUrl.asin)
        assertEquals("207036822X", parsedIsbnUrl.isbn10)
        assertEquals("9782070368228", parsedIsbnUrl.isbn13)
        assertFalse(parsedIsbnUrl.isKindleAsin)
    }

    @Test
    fun `Room MIGRATION_2_3 alters books table, indexes asin, and rebuilds FTS4`() {
        val migration = DatabaseModule.MIGRATION_2_3
        assertEquals(2, migration.startVersion)
        assertEquals(3, migration.endVersion)

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        migration.migrate(dbProxy)

        assertTrue(executedSql.any { it.contains("ALTER TABLE `books` ADD COLUMN `asin` TEXT") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_books_asin` ON `books` (`asin`)") })
        assertTrue(executedSql.any { it.contains("DROP TABLE IF EXISTS `books_fts`") })
        assertTrue(executedSql.any { it.contains("CREATE VIRTUAL TABLE IF NOT EXISTS `books_fts` USING FTS4") && it.contains("`asin` TEXT") })
        assertTrue(executedSql.any { it.contains("INSERT INTO `books_fts`(`books_fts`) VALUES('rebuild')") })
    }

    @Test
    fun `duplicate detection finds existing books by ASIN, Amazon URL, or ISBN`() = runBlocking {
        val kindleBook = Book(
            id = "kindle-1",
            asin = "B0DK2M8P9Q",
            title = "Chroniques de Minuit",
            authors = listOf("Claire Martin"),
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.KINDLE_AZW,
            platform = "Kindle"
        )
        val fakeDao = InMemoryBookDao(listOf(kindleBook.toEntity()))
        val repo = BookRepositoryImpl.forTesting(fakeDao)

        assertEquals("kindle-1", repo.findDuplicateByAsin("b0dk2m8p9q")?.id)
        assertEquals("kindle-1", repo.findDuplicateByAsin("https://www.amazon.fr/dp/B0DK2M8P9Q")?.id)
        assertEquals("kindle-1", repo.findDuplicateByIsbn("B0DK2M8P9Q")?.id)
        assertNull(repo.findDuplicateByAsin("B000000000"))
    }

    @Test
    fun `BackupSerializer preserves asin in JSON and CSV roundtrips`() {
        val book = Book(
            id = "b1",
            asin = "B0DF4Y9N1Q",
            title = "Roman Kindle Exclusif",
            authors = listOf("Jeanne Dupont"),
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.KINDLE_AZW,
            platform = "Kindle"
        )
        val jsonBooks = BackupSerializer.fromJson(BackupSerializer.toJson(listOf(book)))
        assertEquals("B0DF4Y9N1Q", jsonBooks.single().asin)

        val csvBooks = BackupSerializer.fromCsv(BackupSerializer.toCsv(listOf(book)))
        assertEquals("B0DF4Y9N1Q", csvBooks.single().asin)
    }

    @Test
    fun `AmazonHtmlParser extracts product metadata, handles CAPTCHA, search cards, and WebView JSON`() {
        val captchaHtml = """
            <html><head><title>Robot Check</title></head>
            <body><form action="/errors/validateCaptcha"><p>Saisissez les caractères que vous voyez</p></form></body></html>
        """.trimIndent()
        assertTrue(AmazonHtmlParser.isBlockedOrCaptcha(captchaHtml))
        assertNull(AmazonHtmlParser.parseProductHtml(captchaHtml, "B0DF4Y9N1Q"))

        val productHtml = """
            <html>
              <head><meta property="og:title" content="L'Ombre du Lys: Amazon.fr: Livres" /></head>
              <body>
                <span id="productTitle">L&#39;Ombre du Lys (Tome 1)</span>
                <div id="bylineInfo">
                  <span class="author"><a class="a-link-normal contributorNameID" href="#">Camille Laurent</a></span>
                </div>
                <span class="a-offscreen">6,99 €</span>
                <img id="ebooksImgBlkFront" data-a-dynamic-image="{&quot;https://m.media-amazon.com/images/I/small.jpg&quot;:[200,300],&quot;https://m.media-amazon.com/images/I/hd.jpg&quot;:[900,1400]}" />
                <div id="bookDescription_feature_div">
                  <div data-a-expander-content="1">Dans un Paris hivernal, &Eacute;lise d&eacute;couvre un carnet oubli&eacute; qui bouleverse son destin et r&eacute;v&egrave;le un lourd secret familial.</div>
                </div>
                <div id="detailBullets_feature_div">
                  <ul>
                    <li>Éditeur : Auto-édition KDP (14 octobre 2026)</li>
                    <li>Langue : Français</li>
                    <li>Nombre de pages de l'édition imprimée : 342 pages</li>
                    <li>ASIN : B0DF4Y9N1Q</li>
                    <li>Format Kindle</li>
                  </ul>
                </div>
              </body>
            </html>
        """.trimIndent()

        val parsed = AmazonHtmlParser.parseProductHtml(productHtml, "B0DF4Y9N1Q")
        assertNotNull(parsed)
        assertEquals("L'Ombre du Lys (Tome 1)", parsed!!.title)
        assertEquals(listOf("Camille Laurent"), parsed.authors)
        assertEquals("B0DF4Y9N1Q", parsed.asin)
        assertEquals("https://m.media-amazon.com/images/I/hd.jpg", parsed.coverUrl)
        assertEquals(MediaType.DIGITAL, parsed.mediaType)
        assertEquals(DigitalFormat.KINDLE_AZW, parsed.digitalFormat)
        assertEquals("Kindle", parsed.platform)
        assertEquals(6.99, parsed.publisherPrice!!, 0.01)
        assertEquals(342, parsed.pageCount)
        assertEquals(2026, parsed.publishedYear)
        assertTrue(parsed.description!!.contains("Élise découvre un carnet oublié"))

        val searchHtml = """
            <div data-asin="B0DF4Y9N1Q" data-index="1" data-component-type="s-search-result">
              <h2><span>L&#39;Ombre du Lys</span></h2>
              <span>de </span><a href="#">Camille Laurent</a>
              <img class="s-image" src="https://m.media-amazon.com/images/I/51abc._AC_UY218_.jpg" />
              <span>Format Kindle</span>
              <span class="a-offscreen">6,99 €</span>
            </div>
        """.trimIndent()
        val searchHits = AmazonHtmlParser.parseSearchResultsHtml(searchHtml, limit = 5)
        assertEquals(1, searchHits.size)
        assertEquals("B0DF4Y9N1Q", searchHits.first().asin)
        assertEquals("https://m.media-amazon.com/images/I/51abc._SL600_.jpg", searchHits.first().coverUrl)

        val webViewPayload = """"{\"url\":\"https://www.amazon.fr/dp/B0DF4Y9N1Q\",\"title\":\"L'Ombre du Lys\",\"authors\":[\"Camille Laurent\"],\"description\":\"Un thriller romantique palpitant au cœur de Paris durant l'hiver 2026.\",\"coverUrl\":\"https://m.media-amazon.com/images/I/hd.jpg\",\"bullets\":\"ASIN : B0DF4Y9N1Q\\nÉditeur : KDP (2026)\\n342 pages\",\"priceText\":\"6,99 €\",\"formatText\":\"Format Kindle\"}" """
        val webCandidate = AmazonHtmlParser.parseWebViewJson(webViewPayload)
        assertNotNull(webCandidate)
        assertEquals("Amazon.fr (Web)", webCandidate!!.source)
        assertEquals("B0DF4Y9N1Q", webCandidate.asin)
        assertEquals(MediaType.DIGITAL, webCandidate.mediaType)
    }

    private class InMemoryBookDao(initial: List<BookEntity>) : BookDao {
        private val store = initial.associateBy { it.id }.toMutableMap()
        private val flow = MutableStateFlow(store.values.toList())

        override fun observeBooksCount(query: SupportSQLiteQuery): Flow<Int> =
            error("Raw SQL requires Room")
        override fun getBooksPaged(query: SupportSQLiteQuery): PagingSource<Int, BookEntity> {
            throw UnsupportedOperationException()
        }

        override fun observeAllBooks(): Flow<List<BookEntity>> = flow
        override suspend fun getAllBooksOnce(): List<BookEntity> = store.values.toList()
        override fun observeById(id: String): Flow<BookEntity?> = MutableStateFlow(store[id])
        override suspend fun getById(id: String): BookEntity? = store[id]
        override suspend fun findByIsbn(isbn: String): BookEntity? =
            store.values.firstOrNull { it.isbn13 == isbn || it.isbn10 == isbn }

        override suspend fun findByAsin(asin: String): BookEntity? =
            store.values.firstOrNull { it.asin?.equals(asin, ignoreCase = true) == true }

        override suspend fun findByAbsItemId(absItemId: String): BookEntity? =
            store.values.firstOrNull { it.absItemId == absItemId }

        override suspend fun findByExactTitle(title: String): List<BookEntity> =
            store.values.filter { it.title.equals(title, ignoreCase = true) }

        override suspend fun upsert(book: BookEntity) {
            store[book.id] = book
            flow.value = store.values.toList()
        }

        override suspend fun upsertAll(books: List<BookEntity>) {
            books.forEach { store[it.id] = it }
            flow.value = store.values.toList()
        }

        override suspend fun deleteById(id: String) {
            store.remove(id)
            flow.value = store.values.toList()
        }

        override suspend fun deleteAll() {
            store.clear()
            flow.value = emptyList()
        }

        override suspend fun getCount(): Int = store.size
        override suspend fun updatePalPriority(id: String, priority: Int) {}
        override suspend fun updateLocalCoverPath(id: String, path: String) {}
        override suspend fun updateBookSaga(bookId: String, sagaId: Long?, seriesName: String?, seriesVolume: Double?) {
            store[bookId]?.let { existing ->
                store[bookId] = existing.copy(sagaId = sagaId, seriesName = seriesName, seriesVolume = seriesVolume)
                flow.value = store.values.toList()
            }
        }
        override suspend fun updateSeriesNameForSaga(sagaId: Long, seriesName: String) {
            store.values.filter { it.sagaId == sagaId }.forEach {
                store[it.id] = it.copy(seriesName = seriesName)
            }
            flow.value = store.values.toList()
        }
        override suspend fun reassignBooksToSaga(sourceSagaId: Long, targetSagaId: Long, targetSeriesName: String) {
            store.values.filter { it.sagaId == sourceSagaId }.forEach {
                store[it.id] = it.copy(sagaId = targetSagaId, seriesName = targetSeriesName)
            }
            flow.value = store.values.toList()
        }
        override suspend fun clearSagaReference(sagaId: Long) {
            store.values.filter { it.sagaId == sagaId }.forEach {
                store[it.id] = it.copy(sagaId = null, seriesName = null)
            }
            flow.value = store.values.toList()
        }
    }
}
