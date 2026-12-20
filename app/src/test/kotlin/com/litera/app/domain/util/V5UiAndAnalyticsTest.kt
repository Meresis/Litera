package com.litera.app.domain.util

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookEntity
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.BookQueryBuilder
import com.litera.app.data.local.PreferencesManager
import com.litera.app.di.DatabaseModule
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.ResaleEstimate
import com.litera.app.domain.model.Saga
import com.litera.app.domain.repository.BookRepository
import com.litera.app.domain.repository.ResalePriceEstimator
import com.litera.app.domain.repository.SagaRepository
import com.litera.app.ui.screens.pal.PalFormatFilter
import com.litera.app.ui.screens.pal.PalLengthFilter
import com.litera.app.ui.screens.pal.PalSortMode
import com.litera.app.ui.screens.pal.PalStatusFilter
import com.litera.app.ui.screens.pal.PalViewModel
import com.litera.app.ui.screens.series.SeriesSortMode
import com.litera.app.ui.screens.series.SeriesViewModel
import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.time.ZoneOffset

class V5UiAndAnalyticsTest {

    @Test
    fun `genre normalization excludes format tags and unifies duplicates`() {
        assertNull(GenreShelfCatalog.sanitizeGenre("Audiobook"))
        assertNull(GenreShelfCatalog.sanitizeGenre("Livre Audio"))
        assertNull(GenreShelfCatalog.sanitizeGenre("LIVRE_AUDIO"))
        assertNull(GenreShelfCatalog.sanitizeGenre("epub"))
        assertNull(GenreShelfCatalog.sanitizeGenre("Kindle"))

        val normalized = GenreShelfCatalog.normalizeGenreList(
            listOf(
                "  Audiobook ",
                "Livre Audio",
                "LIVRE_AUDIO",
                "science_fiction",
                "Science-Fiction",
                "roman_policier",
                "thriller",
                "fantasy",
                "Urban_Fantasy",
                "Steampunk_Victorien",
                "steampunk victorien"
            )
        )
        assertEquals(
            listOf("Science-Fiction", "Thriller / Policier", "Fantasy", "Steampunk Victorien"),
            normalized
        )
    }

    @Test
    fun `stats separate format vs source and keep unique Juin and Juil month labels`() {
        val books = listOf(
            Book(
                id = "1",
                title = "Dune Audio",
                category = BookCategory.AUDIOBOOK,
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.AUDIOBOOK,
                audioSource = "Audiobookshelf",
                absItemId = "abs-1",
                genres = listOf("Audiobook", "Science-Fiction", "LIVRE_AUDIO"),
                durationMinutes = 1200,
                readingStatus = ReadingStatus.READ,
                rating = 4.5f,
                dateFinished = LocalDate.of(2026, 6, 15).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
            ),
            Book(
                id = "2",
                title = "EPUB Kindle",
                category = BookCategory.BOOK,
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.KINDLE_AZW,
                platform = "Kindle",
                kindleSource = "kindle_store",
                genres = listOf("EPUB", "romance"),
                readingStatus = ReadingStatus.READ,
                rating = 4.0f,
                dateFinished = LocalDate.of(2026, 7, 10).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
            ),
            Book(
                id = "3",
                title = "Broché Manuel",
                category = BookCategory.BOOK,
                mediaType = MediaType.PHYSICAL,
                physicalFormat = PhysicalFormat.BROCHE,
                genres = listOf("Thriller"),
                readingStatus = ReadingStatus.TO_READ
            )
        )

        val now = LocalDate.of(2026, 12, 14).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        val stats = LibraryAnalytics.computeStats(books, nowMillis = now, zoneId = ZoneOffset.UTC)

        // Format labels propres et distincts des sources
        assertEquals(mapOf("Audio" to 1, "EPUB" to 1, "Papier" to 1), stats.formatDistribution.associate { it.label to it.count })
        assertEquals(
            mapOf("Audiobookshelf" to 1, "Kindle" to 1, "Ajout manuel" to 1),
            stats.sourceDistribution.associate { it.label to it.count }
        )

        // Genres nettoyés sans tags techniques
        val genreKeys = stats.genreDistribution.map { it.label }
        assertTrue(genreKeys.contains("Science-Fiction"))
        assertTrue(genreKeys.contains("Romance"))
        assertTrue(genreKeys.contains("Thriller / Policier"))
        assertFalse(genreKeys.any { it.contains("Audio", ignoreCase = true) || it.equals("EPUB", ignoreCase = true) })

        // Mois distincts (Juin et Juil jamais tronqués en Jui/Jui)
        val labels = stats.monthlyReadingPace.map { it.monthLabel }
        assertTrue(labels.contains("Juin"))
        assertTrue(labels.contains("Juil"))
        assertFalse(labels.contains("Jui"))
        assertEquals(12, labels.distinct().size)
        assertEquals(2, stats.ratedCount)
    }

    @Test
    fun `migration 8 to 9 normalizes legacy genresJson without losing valid genres`() {
        val updates = mutableListOf<Pair<String, String>>()
        val rows = listOf(
            arrayOf<Any?>("b1", """["Audiobook","LIVRE_AUDIO","science_fiction"]"""),
            arrayOf<Any?>("b2", """["Romance"]""")
        )
        val fakeDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            when (method.name) {
                "query" -> createCursorProxy(rows)
                "execSQL" -> {
                    val sql = args?.getOrNull(0) as? String ?: ""
                    @Suppress("UNCHECKED_CAST")
                    val bind = args?.getOrNull(1) as? Array<out Any?>
                    if (sql.contains("UPDATE `books` SET `genresJson`") && bind != null && bind.size >= 2) {
                        updates.add(bind[1].toString() to bind[0].toString())
                    }
                    Unit
                }
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseModule.MIGRATION_8_9.migrate(fakeDb)

        assertEquals(1, updates.size)
        assertEquals("b1", updates.first().first)
        assertEquals("""["Science-Fiction"]""", updates.first().second)
    }

    @Test
    fun `romance de noel genre and shelf are configured and normalized everywhere`() {
        assertTrue(GenreShelfCatalog.DEFAULT_GENRES.contains(GenreShelfCatalog.GENRE_ROMANCE_NOEL))
        assertTrue(GenreShelfCatalog.DEFAULT_SHELVES.contains(GenreShelfCatalog.GENRE_ROMANCE_NOEL))
        assertEquals("Romance de Noël", GenreShelfCatalog.normalizeGenre("Romance de Noël"))
        assertEquals("Romance de Noël", GenreShelfCatalog.normalizeGenre("romance de noel"))
        assertEquals("Romance de Noël", GenreShelfCatalog.normalizeGenre("Christmas Romance"))
        assertEquals("Romance de Noël", GenreShelfCatalog.suggestShelf(listOf("Romance de Noël")))
        assertEquals("Romance de Noël", GenreShelfCatalog.shelfForGenre("Roman de Noël"))
        assertTrue(SeriesNameGuard.isBlacklisted("Romance de Noël"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `pal view model logical filters narrow down books by author format length status saga and reset`() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val sampleBooks = listOf(
                Book(
                    id = "p1",
                    title = "Court Roman Papier",
                    authors = listOf("Amélie Nothomb"),
                    category = BookCategory.BOOK,
                    mediaType = MediaType.PHYSICAL,
                    physicalFormat = PhysicalFormat.POCHE,
                    pageCount = 140,
                    location = "Contemporain",
                    seriesName = "Saga Alpha",
                    readingStatus = ReadingStatus.TO_READ,
                    isLent = false
                ),
                Book(
                    id = "p2",
                    title = "Long EPUB",
                    authors = listOf("Brandon Sanderson"),
                    category = BookCategory.BOOK,
                    mediaType = MediaType.DIGITAL,
                    digitalFormat = DigitalFormat.KINDLE_AZW,
                    pageCount = 920,
                    location = "Fantasy",
                    readingStatus = ReadingStatus.TO_READ,
                    isLent = true
                ),
                Book(
                    id = "p3",
                    title = "Audio Moyen",
                    authors = listOf("Brandon Sanderson"),
                    category = BookCategory.AUDIOBOOK,
                    mediaType = MediaType.DIGITAL,
                    digitalFormat = DigitalFormat.AUDIOBOOK,
                    durationMinutes = 480,
                    readingStatus = ReadingStatus.READING
                )
            )
            val repo = FakeBookRepository(sampleBooks)
            val vm = PalViewModel(repo, DummyResaleEstimator())

            val collectorJob = launch { vm.toReadBooks.collect {} }
            val initialIds = withTimeout(3000) { vm.toReadBooks.first { it.size == 2 } }.map { it.id }
            assertEquals(listOf("p1", "p2"), initialIds.sorted())

            // Filtre par auteur
            vm.setSelectedAuthor("Amélie Nothomb")
            val byAuthor = withTimeout(3000) { vm.toReadBooks.first { it.size == 1 && it[0].id == "p1" } }
            assertEquals(listOf("p1"), byAuthor.map { it.id })

            // Réinitialisation
            vm.resetFilters()
            val resetList = withTimeout(3000) { vm.toReadBooks.first { it.size == 2 } }
            assertEquals(2, resetList.size)

            // Filtre par format EPUB + longueur Long
            vm.setFormatFilter(PalFormatFilter.EPUB)
            vm.setLengthFilter(PalLengthFilter.LONG)
            val longEpub = withTimeout(3000) { vm.toReadBooks.first { it.size == 1 && it[0].id == "p2" } }
            assertEquals(listOf("p2"), longEpub.map { it.id })

            // Filtre par statut En cours + format Audio
            vm.resetFilters()
            vm.setStatusFilter(PalStatusFilter.READING_ONLY)
            vm.setFormatFilter(PalFormatFilter.AUDIO)
            val audioReading = withTimeout(3000) { vm.toReadBooks.first { it.size == 1 && it[0].id == "p3" } }
            assertEquals(listOf("p3"), audioReading.map { it.id })

            // Filtre par saga + disponibilité non prêté
            vm.resetFilters()
            vm.setStatusFilter(PalStatusFilter.AVAILABLE_ONLY)
            vm.setSagaFilter("Saga Alpha")
            val sagaAvail = withTimeout(3000) { vm.toReadBooks.first { it.size == 1 && it[0].id == "p1" } }
            assertEquals(listOf("p1"), sagaAvail.map { it.id })

            collectorJob.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `pal view model supports all biblio sort options`() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val books = listOf(
                Book(
                    id = "b1",
                    title = "Zéphyr",
                    authors = listOf("Victor Hugo"),
                    publishedYear = 2025,
                    rating = 5.0f,
                    purchasePrice = 10.0,
                    estimatedResalePrice = 18.0,
                    readingStatus = ReadingStatus.TO_READ
                ),
                Book(
                    id = "b2",
                    title = "Alpha",
                    authors = listOf("Albert Camus"),
                    publishedYear = 2024,
                    rating = 3.0f,
                    purchasePrice = 24.0,
                    estimatedResalePrice = 12.0,
                    readingStatus = ReadingStatus.TO_READ
                )
            )
            val vm = PalViewModel(FakeBookRepository(books), DummyResaleEstimator())
            val job = launch { vm.toReadBooks.collect {} }

            vm.setSortMode(PalSortMode.TITLE_ASC)
            assertEquals(listOf("b2", "b1"), withTimeout(3000) { vm.toReadBooks.first { it.firstOrNull()?.id == "b2" } }.map { it.id })

            vm.setSortMode(PalSortMode.YEAR_DESC)
            assertEquals(listOf("b1", "b2"), withTimeout(3000) { vm.toReadBooks.first { it.firstOrNull()?.id == "b1" } }.map { it.id })

            vm.setSortMode(PalSortMode.AUTHOR_ASC)
            assertEquals(listOf("b2", "b1"), withTimeout(3000) { vm.toReadBooks.first { it.firstOrNull()?.id == "b2" } }.map { it.id })

            vm.setSortMode(PalSortMode.RATING_DESC)
            assertEquals(listOf("b1", "b2"), withTimeout(3000) { vm.toReadBooks.first { it.firstOrNull()?.id == "b1" } }.map { it.id })

            vm.setSortMode(PalSortMode.PURCHASE_PRICE_DESC)
            assertEquals(listOf("b2", "b1"), withTimeout(3000) { vm.toReadBooks.first { it.firstOrNull()?.id == "b2" } }.map { it.id })

            vm.setSortMode(PalSortMode.RESALE_VALUE_DESC)
            assertEquals(listOf("b1", "b2"), withTimeout(3000) { vm.toReadBooks.first { it.firstOrNull()?.id == "b1" } }.map { it.id })

            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `series view model sorts both sagas and shelves consistently`() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val books = listOf(
                Book(
                    id = "s1",
                    title = "Livre Z",
                    authors = listOf("Victor Hugo"),
                    seriesName = "Saga Alpha",
                    seriesVolume = 1.0,
                    location = "Étagère A",
                    publishedYear = 2020,
                    rating = 3.0f,
                    readingStatus = ReadingStatus.TO_READ,
                    dateAdded = 100L
                ),
                Book(
                    id = "s2",
                    title = "Livre A",
                    authors = listOf("Albert Camus"),
                    seriesName = "Saga Zéta",
                    seriesVolume = 1.0,
                    location = "Étagère Z",
                    publishedYear = 2025,
                    rating = 5.0f,
                    readingStatus = ReadingStatus.READ,
                    dateAdded = 300L
                ),
                Book(
                    id = "s3",
                    title = "Livre B",
                    authors = listOf("Albert Camus"),
                    seriesName = "Saga Zéta",
                    seriesVolume = 2.0,
                    location = "Étagère Z",
                    publishedYear = 2025,
                    rating = 5.0f,
                    readingStatus = ReadingStatus.READ,
                    dateAdded = 400L
                )
            )
            val vm = SeriesViewModel(FakeBookRepository(books), FakeSagaRepository())
            val j1 = launch { vm.seriesSummaries.collect {} }
            val j2 = launch { vm.shelfGroups.collect {} }

            // Par défaut : Nom A-Z
            val defaultSagas = withTimeout(3000) { vm.seriesSummaries.first { it.size == 2 } }
            assertEquals(listOf("Saga Alpha", "Saga Zéta"), defaultSagas.map { it.seriesName })

            // Tri par nombre de livres ou note ou année -> Saga Zéta en premier et Étagère Z en premier
            vm.setSortMode(SeriesSortMode.BOOK_COUNT_DESC)
            val byCountSagas = withTimeout(3000) { vm.seriesSummaries.first { it.firstOrNull()?.seriesName == "Saga Zéta" } }
            assertEquals(listOf("Saga Zéta", "Saga Alpha"), byCountSagas.map { it.seriesName })
            val byCountShelves = withTimeout(3000) { vm.shelfGroups.first { it.firstOrNull()?.first == "Étagère Z" } }
            assertEquals("Étagère Z", byCountShelves.first().first)

            // Tri par Nom Z-A
            vm.setSortMode(SeriesSortMode.NAME_DESC)
            val descSagas = withTimeout(3000) { vm.seriesSummaries.first { it.firstOrNull()?.seriesName == "Saga Zéta" } }
            assertEquals("Saga Zéta", descSagas.first().seriesName)

            // Revenir à A-Z puis vérifier Auteur A-Z -> Albert Camus ("Saga Zéta") avant Victor Hugo ("Saga Alpha")
            vm.setSortMode(SeriesSortMode.NAME_ASC)
            withTimeout(3000) { vm.seriesSummaries.first { it.firstOrNull()?.seriesName == "Saga Alpha" } }
            vm.setSortMode(SeriesSortMode.AUTHOR_ASC)
            val authorSagas = withTimeout(3000) { vm.seriesSummaries.first { it.firstOrNull()?.seriesName == "Saga Zéta" } }
            assertEquals("Saga Zéta", authorSagas.first().seriesName)

            j1.cancel()
            j2.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `wishlist items are strictly isolated from sagas shelves biblio and pal toRead until purchased`() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val sagaOnlyWishlist = Saga(id = 10L, name = "Saga Envie Pure", mediaType = BookCategory.COMIC, totalExpectedVolumes = 3)
            val sagaMixed = Saga(id = 20L, name = "Saga Mixte", mediaType = BookCategory.BOOK, totalExpectedVolumes = 3)

            val wishlistOnlyComic = Book(
                id = "w-comic",
                title = "BD Envie Tome 1",
                category = BookCategory.COMIC,
                sagaId = 10L,
                seriesName = "Saga Envie Pure",
                seriesVolume = 1.0,
                location = "BD / Manga",
                readingStatus = ReadingStatus.WISHLIST,
                publisherPrice = 15.0
            )
            val ownedVol1 = Book(
                id = "owned-1",
                title = "Roman Mixte T1",
                category = BookCategory.BOOK,
                sagaId = 20L,
                seriesName = "Saga Mixte",
                seriesVolume = 1.0,
                location = "Fantasy",
                readingStatus = ReadingStatus.TO_READ,
                publisherPrice = 20.0
            )
            val wishlistVol2 = Book(
                id = "w-roman-2",
                title = "Roman Mixte T2",
                category = BookCategory.BOOK,
                sagaId = 20L,
                seriesName = "Saga Mixte",
                seriesVolume = 2.0,
                location = "Fantasy",
                readingStatus = ReadingStatus.WISHLIST,
                publisherPrice = 20.0
            )
            val ownedVol3 = Book(
                id = "owned-3",
                title = "Roman Mixte T3",
                category = BookCategory.BOOK,
                sagaId = 20L,
                seriesName = "Saga Mixte",
                seriesVolume = 3.0,
                location = "Fantasy",
                readingStatus = ReadingStatus.READ,
                publisherPrice = 20.0
            )
            val wishlistAudio = Book(
                id = "w-audio",
                title = "Audio Envie",
                category = BookCategory.AUDIOBOOK,
                sagaId = 10L,
                seriesName = "Saga Envie Pure",
                seriesVolume = 2.0,
                durationMinutes = 300,
                readingStatus = ReadingStatus.WISHLIST
            )

            val all = listOf(wishlistOnlyComic, ownedVol1, wishlistVol2, ownedVol3, wishlistAudio)

            // 1. Sagas : Saga Envie Pure totalement masquée, Saga Mixte n'affiche que T1 et T3, T2 reste manquant
            val groupedSeries = LibraryAnalytics.groupBySeries(all, listOf(sagaOnlyWishlist, sagaMixed))
            assertEquals(listOf("Saga Mixte"), groupedSeries.map { it.seriesName })
            val mixedSummary = groupedSeries.first()
            assertEquals(listOf("owned-1", "owned-3"), mixedSummary.books.map { it.id })
            assertEquals(listOf(1.0, 3.0), mixedSummary.ownedVolumes)
            assertEquals(listOf(2), mixedSummary.missingIntegerVolumes)

            // 2. Étagères : aucun item WISHLIST présent
            val shelfBooks = LibraryAnalytics.groupByShelf(all).flatMap { it.second }.map { it.id }
            assertFalse("w-comic" in shelfBooks)
            assertFalse("w-roman-2" in shelfBooks)
            assertFalse("w-audio" in shelfBooks)
            assertTrue("owned-1" in shelfBooks)

            // 3. Stats : exclut strictement WISHLIST des totaux possédés et du temps d'écoute
            val stats = LibraryAnalytics.computeStats(all)
            assertEquals(2, stats.totalBooks)
            assertEquals(3, stats.wishlistCount)
            assertEquals(0, stats.audiobookCount)
            assertEquals(0, stats.comicCount)
            assertEquals(40.0, stats.totalPublisherValue, 0.01)

            // 4. Requête SQL Biblio : exclut toujours WISHLIST même si statut passé en filtre
            val sqlDefault = BookQueryBuilder.build(BookFilter(), BookSort.DATE_ADDED_DESC).sql
            val sqlForcedStatus = BookQueryBuilder.build(BookFilter(readingStatus = ReadingStatus.WISHLIST), BookSort.DATE_ADDED_DESC).sql
            assertTrue(sqlDefault.contains("readingStatus != 'WISHLIST'"))
            assertTrue(sqlForcedStatus.contains("readingStatus != 'WISHLIST'"))

            // 5. ViewModels PAL & Sagas + transition hors WISHLIST -> réapparition immédiate
            val repo = FakeBookRepository(all)
            val sagaRepo = FakeSagaRepository(listOf(sagaOnlyWishlist, sagaMixed))
            val palVm = PalViewModel(repo, DummyResaleEstimator())
            val seriesVm = SeriesViewModel(repo, sagaRepo)

            val jPal1 = launch { palVm.toReadBooks.collect {} }
            val jPal2 = launch { palVm.wishlistBooks.collect {} }
            val jSer = launch { seriesVm.seriesSummaries.collect {} }

            val initialToRead = withTimeout(3000) { palVm.toReadBooks.first { it.isNotEmpty() } }
            assertEquals(listOf("owned-1"), initialToRead.map { it.id })

            val initialWishlist = withTimeout(3000) { palVm.wishlistBooks.first { it.size == 3 } }
            assertTrue(initialWishlist.map { it.id }.containsAll(listOf("w-comic", "w-roman-2", "w-audio")))

            val initialSagas = withTimeout(3000) { seriesVm.seriesSummaries.first { it.size == 1 } }
            assertEquals(listOf("Saga Mixte"), initialSagas.map { it.seriesName })

            // Transition de wishlistOnlyComic -> TO_READ : quitte la Wishlist et réapparaît en Sagas & PAL À lire
            repo.upsertBook(wishlistOnlyComic.copy(readingStatus = ReadingStatus.TO_READ), triggerBackup = false)

            val updatedSagas = withTimeout(3000) { seriesVm.seriesSummaries.first { it.size == 2 } }
            assertEquals(listOf("Saga Envie Pure", "Saga Mixte"), updatedSagas.map { it.seriesName })

            val updatedToRead = withTimeout(3000) { palVm.toReadBooks.first { it.size == 2 } }
            assertTrue("w-comic" in updatedToRead.map { it.id })

            val updatedWishlist = withTimeout(3000) { palVm.wishlistBooks.first { it.size == 2 } }
            assertFalse("w-comic" in updatedWishlist.map { it.id })

            jPal1.cancel()
            jPal2.cancel()
            jSer.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeSagaRepository(initialSagas: List<Saga> = emptyList()) : SagaRepository {
        private val flow = MutableStateFlow(initialSagas)
        override fun observeAllSagas(): Flow<List<Saga>> = flow
        override suspend fun getAllSagasOnce(): List<Saga> = flow.value
        override fun observeSagaById(id: Long): Flow<Saga?> = MutableStateFlow(flow.value.firstOrNull { it.id == id })
        override suspend fun getSagaById(id: Long): Saga? = flow.value.firstOrNull { it.id == id }
        override suspend fun findOrCreateSaga(name: String, mediaType: BookCategory, totalExpectedVolumes: Int?, coverUrl: String?): Saga =
            Saga(id = 1L, name = name, mediaType = mediaType)
        override suspend fun createSagaWithBooks(name: String, mediaType: BookCategory, totalExpectedVolumes: Int?, description: String?, selectedBooksWithVolumes: List<Pair<String, Double?>>): Saga =
            Saga(id = 1L, name = name, mediaType = mediaType)
        override suspend fun updateSaga(saga: Saga): Saga = saga
        override suspend fun attachBooksToSaga(sagaId: Long, selectedBooksWithVolumes: List<Pair<String, Double?>>) {}
        override suspend fun removeBookFromSaga(bookId: String) {}
        override suspend fun addMissingVolumesToWishlist(sagaId: Long, volumeNumbers: List<Int>) =
            volumeNumbers.distinct().map { addMissingVolumeToWishlist(sagaId, it) }
        override suspend fun addMissingVolumeToWishlist(sagaId: Long, volumeNumber: Int): Book = Book(title = "")
        override suspend fun deleteSaga(sagaId: Long) {}
    }

    private class DummyResaleEstimator : ResalePriceEstimator {
        override suspend fun estimateResalePrice(book: Book): ResaleEstimate =
            ResaleEstimate(0.0, 0.0, 0.0, "test", 0, false)
    }

    private class FakeBookRepository(initial: List<Book>) : BookRepository {
        private val flow = MutableStateFlow(initial)
        override fun observeFilteredBookCount(filter: BookFilter): Flow<Int> =
            error("Raw SQL requires Room")
        override fun getPagedBooks(filter: com.litera.app.domain.model.BookFilter, sort: com.litera.app.domain.model.BookSort) =
            throw UnsupportedOperationException()
        override fun observeAllBooks(): Flow<List<Book>> = flow
        override fun observeBookById(id: String): Flow<Book?> = MutableStateFlow(flow.value.firstOrNull { it.id == id })
        override suspend fun getBookById(id: String): Book? = flow.value.firstOrNull { it.id == id }
        override suspend fun findDuplicateByIsbn(isbn: String): Book? = null
        override suspend fun findDuplicateByAsin(asin: String): Book? = null
        override suspend fun findDuplicateByTitleAndAuthor(title: String, author: String?): Book? = null
        override suspend fun upsertBook(book: Book, triggerBackup: Boolean) {
            flow.value = flow.value.filterNot { it.id == book.id } + book
        }
        override suspend fun upsertBooks(books: List<Book>, triggerBackup: Boolean) {}
        override suspend fun updatePalPriority(id: String, priority: Int) {}
        override suspend fun deleteBook(id: String) {}
        override suspend fun getBookCount(): Int = flow.value.size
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
                "getColumnIndex" -> when (args?.getOrNull(0)?.toString()) {
                    "id" -> 0
                    "genresJson" -> 1
                    else -> -1
                }
                "getString" -> rows[pos][(args!![0] as Int)]?.toString()
                "close" -> Unit
                else -> null
            }
        } as Cursor
    }
}
