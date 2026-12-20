package com.litera.app.data.remote.kindle

import androidx.paging.PagingSource
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.local.BookDao
import com.litera.app.data.local.BookEntity
import com.litera.app.data.local.BookMappers.toDomain
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.SagaDao
import com.litera.app.data.local.SagaEntity
import com.litera.app.data.remote.ResolvedCover
import com.litera.app.data.repository.BookRepositoryImpl
import com.litera.app.di.DatabaseModule
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.KindleScrapedBook
import com.litera.app.domain.model.KindleSource
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.repository.MetadataRepository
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

class KindleSyncTest {

    @Test
    fun `KindleJsonParser extracts asin, cleans authors, upgrades HD cover and detects read state`() {
        val rawJson = """
            [
              {
                "asin": "b089xyz123",
                "title": "Fourth Wing",
                "authors": ["Par Rebecca Yarros"],
                "coverUrl": "http://m.media-amazon.com/images/I/51abc._SY160_.jpg",
                "isRead": false,
                "progressPercent": 42.5
              },
              {
                "asin": "",
                "title": "La Passe-Miroir",
                "authors": ["By Christelle Dabos"],
                "coverUrl": "https://m.media-amazon.com/images/I/61xyz._AC_UL320_.jpg",
                "isRead": true,
                "progressPercent": null
              },
              {
                "asin": "B099FINISHED",
                "title": "Projet Dernière Chance",
                "authors": ["Andy Weir"],
                "isRead": false,
                "progressPercent": 98.5
              }
            ]
        """.trimIndent()

        val parsed = KindleJsonParser.parseScrapedBooks(rawJson)
        assertEquals(3, parsed.size)

        val first = parsed[0]
        assertEquals("B089XYZ123", first.asin)
        assertEquals("Fourth Wing", first.title)
        assertEquals(listOf("Rebecca Yarros"), first.authors)
        assertEquals("https://m.media-amazon.com/images/I/51abc._SL800_.jpg", first.coverUrl)
        assertFalse(first.isRead)
        assertEquals(42.5f, first.progressPercent ?: 0f, 0.01f)

        val second = parsed[1]
        assertEquals(listOf("Christelle Dabos"), second.authors)
        assertEquals("https://m.media-amazon.com/images/I/61xyz._SL800_.jpg", second.coverUrl)
        assertTrue(second.isRead)
        assertEquals(100f, second.progressPercent ?: 0f, 0.01f)

        val third = parsed[2]
        assertTrue(third.isRead)
        assertEquals(100f, third.progressPercent ?: 0f, 0.01f)
    }

    @Test
    fun `isAmazonAuthUrl identifies signin and MFA pages`() {
        assertTrue(KindleWebScraper.isAmazonAuthUrl("https://www.amazon.fr/ap/signin?openid.pape.max_auth_age=0"))
        assertTrue(KindleWebScraper.isAmazonAuthUrl("https://www.amazon.fr/ap/mfa?arb=123"))
        assertFalse(KindleWebScraper.isAmazonAuthUrl("https://lire.amazon.fr/kindle-library"))
        assertFalse(KindleWebScraper.isAmazonAuthUrl(KindleWebScraper.AMAZON_MYCD_BOOKS_URL))
        assertTrue(KindleWebScraper.AMAZON_MYCD_BOOKS_URL.contains("amazon.fr/hz/mycd/"))
        assertTrue(KindleWebScraper.KINDLE_EXTRACTION_JS.contains("/kindle-library/search"))
        assertTrue(KindleWebScraper.KINDLE_EXTRACTION_JS.contains("extractMycdBooks"))
    }

    @Test
    fun `KindleJsonParser normalizes Amazon inverted author format and deduplicates with existing book`() = runBlocking {
        val raw = """
            [
              {
                "asin": "B089XYZ123",
                "title": "Fourth Wing",
                "authors": ["Yarros, Rebecca:"],
                "coverUrl": "https://m.media-amazon.com/images/I/51abc._SY160_.jpg",
                "isRead": false,
                "progressPercent": 35
              },
              {
                "asin": "B089DUNE99",
                "title": "Dune",
                "authors": ["Herbert, Frank:"],
                "isRead": true,
                "progressPercent": 100
              }
            ]
        """.trimIndent()
        val parsed = KindleJsonParser.parseScrapedBooks(raw)
        assertEquals(listOf("Rebecca Yarros"), parsed[0].authors)
        assertEquals(listOf("Frank Herbert"), parsed[1].authors)

        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val repo = BookRepositoryImpl.forTesting(bookDao, sagaDao)
        repo.upsertBook(
            Book(
                id = "bk-rebecca",
                asin = null,
                title = "Fourth Wing",
                authors = listOf("Rebecca Yarros"),
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.KINDLE_AZW,
                platform = "Kindle",
                rating = 4.5f,
                personalNotes = "Note conservée"
            ),
            triggerBackup = false
        )

        val mgr = KindleSyncManager.forTesting(bookRepository = repo)
        val res = mgr.syncExtractedJson(raw).getOrThrow()
        assertEquals(1, res.updatedCount)
        assertEquals(1, res.addedCount)
        val matched = bookDao.getById("bk-rebecca")?.toDomain()
        assertEquals("B089XYZ123", matched?.asin)
        assertEquals(4.5f, matched?.rating ?: 0f, 0.01f)
        assertEquals("Note conservée", matched?.personalNotes)
    }

    @Test
    fun `Kindle exclusion blacklist skips excluded books, optionally deletes existing ones, and allows later uncheck re-inclusion`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val repo = BookRepositoryImpl.forTesting(bookDao, sagaDao)

        val persistedBlacklist = mutableSetOf("asin:B089EXCLUD")
        val syncManager = KindleSyncManager.forTesting(
            bookRepository = repo,
            readExcludedKeys = { persistedBlacklist.toSet() },
            saveExcludedKeys = { updated ->
                persistedBlacklist.clear()
                persistedBlacklist.addAll(updated)
            }
        )

        val rawScan = """
            [
              {
                "asin": "B089EXCLUD",
                "title": "Roman Exclu",
                "authors": ["Auteur A"],
                "isRead": false,
                "progressPercent": 10
              },
              {
                "asin": "B089KEEPIT",
                "title": "Roman Inclus",
                "authors": ["Auteur B"],
                "isRead": false,
                "progressPercent": 25
              }
            ]
        """.trimIndent()

        // Pré-présence en bibliothèque du livre pourtant exclu
        repo.upsertBook(
            Book(
                id = "already-here",
                asin = "B089EXCLUD",
                title = "Roman Exclu",
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.KINDLE_AZW,
                platform = "Kindle"
            ),
            triggerBackup = false
        )

        // Étape 1 : buildReviewList pré-coche la blacklist sans modifier Room
        val review = syncManager.buildReviewList(rawScan).getOrThrow()
        assertEquals(2, review.size)
        val excludedReview = review.first { it.key == "asin:B089EXCLUD" }
        val keptReview = review.first { it.key == "asin:B089KEEPIT" }
        assertTrue(excludedReview.isExcluded)
        assertTrue(excludedReview.existsInLibrary)
        assertFalse(keptReview.isExcluded)
        assertFalse(keptReview.existsInLibrary)

        // Étape 2 : syncSelectedBooks ignore le livre exclu et le retire si demandé
        val syncRes = syncManager.syncSelectedBooks(
            scrapedBooks = review.map { it.book },
            excludedKeys = persistedBlacklist.toSet(),
            removeExcludedFromLibrary = true
        ).getOrThrow()

        assertEquals(1, syncRes.addedCount)
        assertEquals(1, syncRes.excludedCount)
        assertEquals(1, syncRes.removedCount)
        assertEquals(null, bookDao.findByAsin("B089EXCLUD"))
        assertNotNull(bookDao.findByAsin("B089KEEPIT"))

        // Étape 3 : décocher plus tard ré-inclut le livre lors de la prochaine synchro
        persistedBlacklist.remove("asin:B089EXCLUD")
        val reReview = syncManager.buildReviewList(rawScan).getOrThrow()
        assertFalse(reReview.first { it.key == "asin:B089EXCLUD" }.isExcluded)

        val reSync = syncManager.syncSelectedBooks(
            scrapedBooks = reReview.map { it.book },
            excludedKeys = emptySet(),
            removeExcludedFromLibrary = false
        ).getOrThrow()
        assertEquals(1, reSync.addedCount)
        assertEquals(0, reSync.excludedCount)
        assertNotNull(bookDao.findByAsin("B089EXCLUD"))
    }

    @Test
    fun `KindleSyncManager creates new Kindle books, deduplicates by ASIN or normalized title+author, updates READ and READING status, and preserves personal fields`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val bookRepo = BookRepositoryImpl.forTesting(bookDao, sagaDao)

        // Livre existant matché par ASIN (en cours de lecture -> passe à READ)
        val existingByAsin = Book(
            id = "bk-asin-1",
            asin = "B089XYZ123",
            title = "Fourth Wing",
            authors = listOf("Rebecca Yarros"),
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.KINDLE_AZW,
            platform = "Kindle",
            category = BookCategory.BOOK,
            readingStatus = ReadingStatus.TO_READ,
            rating = 4.5f,
            personalNotes = "Incroyable lecture !",
            location = "Fantasy / Romantasy",
            purchasePrice = 9.99,
            sagaId = 10L,
            seriesName = "The Empyrean",
            seriesVolume = 1.0
        )

        // Livre existant matché par Titre + Auteur normalisés (sans ASIN initialement -> passe à READING 64%)
        val existingByTitleAuthor = Book(
            id = "bk-title-2",
            asin = null,
            title = "La Passe Miroir",
            authors = listOf("Christelle Dabos"),
            coverUrl = "https://existing-cover.example/1.jpg",
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.KINDLE_AZW,
            platform = "Kindle",
            category = BookCategory.BOOK,
            readingStatus = ReadingStatus.TO_READ,
            rating = 5.0f,
            personalNotes = "Coup de cœur",
            location = "Fantastique",
            purchasePrice = 7.99
        )

        // Livre physique homonyme qui NE doit pas être écrasé par la correspondance Titre+Auteur numérique
        val physicalBook = Book(
            id = "bk-phys-3",
            title = "Nouvel Ebook Inédit",
            authors = listOf("Auteur Test"),
            mediaType = MediaType.PHYSICAL,
            physicalFormat = PhysicalFormat.BROCHE,
            category = BookCategory.BOOK
        )

        sagaDao.insert(SagaEntity(id = 10L, name = "The Empyrean", mediaType = BookCategory.BOOK.name))
        bookRepo.upsertBooks(listOf(existingByAsin, existingByTitleAuthor, physicalBook), triggerBackup = false)

        val extractedJson = """
            [
              {
                "asin": "B089XYZ123",
                "title": "Fourth Wing",
                "authors": ["Rebecca Yarros"],
                "coverUrl": "https://m.media-amazon.com/images/I/fw._SY160_.jpg",
                "isRead": true,
                "progressPercent": 100
              },
              {
                "asin": "B01PASSEDA",
                "title": "La Passe-Miroir",
                "authors": ["Christelle Dabos"],
                "coverUrl": "https://m.media-amazon.com/images/I/pm._SY160_.jpg",
                "isRead": false,
                "progressPercent": 64
              },
              {
                "asin": "B0NEWBOOK9",
                "title": "Nouvel Ebook Inédit",
                "authors": ["Auteur Test"],
                "coverUrl": "https://m.media-amazon.com/images/I/new._SY160_.jpg",
                "isRead": false,
                "progressPercent": 0
              }
            ]
        """.trimIndent()

        var savedCount = 0
        var backupTriggered = false
        val syncManager = KindleSyncManager.forTesting(
            bookRepository = bookRepo,
            saveLastSync = { _, count, _ -> savedCount = count },
            onBackup = { backupTriggered = true }
        )

        val result = syncManager.syncExtractedJson(extractedJson).getOrThrow()
        assertEquals(3, result.totalExtracted)
        assertEquals(1, result.addedCount)
        assertEquals(2, result.updatedCount)
        assertEquals(3, savedCount)
        assertTrue(backupTriggered)
        assertEquals("Synchronisation Kindle terminée : 1 ajouté, 2 mis à jour", result.summaryText)

        // Vérifie livre 1 (Lu + données personnelles strictement préservées)
        val updated1 = bookDao.getById("bk-asin-1")?.toDomain()
        assertNotNull(updated1)
        assertEquals(ReadingStatus.READ, updated1!!.readingStatus)
        assertEquals(100f, updated1.progressPercent ?: 0f, 0.01f)
        assertNotNull(updated1.dateFinished)
        assertEquals("https://m.media-amazon.com/images/I/fw._SL800_.jpg", updated1.coverUrl)
        assertEquals(4.5f, updated1.rating, 0.01f)
        assertEquals("Incroyable lecture !", updated1.personalNotes)
        assertEquals("Fantasy / Romantasy", updated1.location)
        assertEquals(9.99, updated1.purchasePrice ?: 0.0, 0.01)
        assertEquals(10L, updated1.sagaId)
        assertEquals("The Empyrean", updated1.seriesName)

        // Vérifie livre 2 (En cours 64% + ASIN complété + couverture existante préservée)
        val updated2 = bookDao.getById("bk-title-2")?.toDomain()
        assertNotNull(updated2)
        assertEquals(ReadingStatus.READING, updated2!!.readingStatus)
        assertEquals(64f, updated2.progressPercent ?: 0f, 0.01f)
        assertEquals("B01PASSEDA", updated2.asin)
        assertEquals("https://existing-cover.example/1.jpg", updated2.coverUrl)
        assertEquals(5.0f, updated2.rating, 0.01f)
        assertEquals("Coup de cœur", updated2.personalNotes)
        assertEquals("Fantastique", updated2.location)

        // Vérifie création du nouvel ebook Kindle sans écraser le livre physique homonyme
        val created = bookDao.findByAsin("B0NEWBOOK9")?.toDomain()
        assertNotNull(created)
        assertEquals(BookCategory.BOOK, created!!.category)
        assertEquals(MediaType.DIGITAL, created.mediaType)
        assertEquals(DigitalFormat.KINDLE_AZW, created.digitalFormat)
        assertEquals("Kindle", created.platform)
        assertEquals(ReadingStatus.TO_READ, created.readingStatus)
        assertEquals(0f, created.progressPercent ?: -1f, 0.01f)
        assertNotNull(bookDao.getById("bk-phys-3"))
    }

    @Test
    fun `PDOC json parsing cleans raw EPUB filename titles and authors while preserving long non-ASIN contentIds`() {
        val rawJson = """
            [
              {
                "asin": null,
                "contentId": "9F8E7D6C5B4A3210-PDOC-001",
                "source": "kindle_pdoc",
                "title": "Les_Ombres_d_Eldoria_Tome_2.epub",
                "authors": ["Unknown", "Dupont_Jean.epub"],
                "coverUrl": null,
                "isRead": false,
                "progressPercent": 32.0
              },
              {
                "contentId": "A1B2C3D4E5F6G7H8",
                "originType": "PDOC",
                "title": "Guide-Pratique-Send-To-Kindle.pdf",
                "authors": ["calibre"],
                "isRead": true,
                "progressPercent": 100
              }
            ]
        """.trimIndent()

        val parsed = KindleJsonParser.parseScrapedBooks(rawJson)
        assertEquals(2, parsed.size)

        val first = parsed[0]
        assertEquals(KindleSource.KINDLE_PDOC, first.source)
        assertNull(first.asin)
        assertEquals("9F8E7D6C5B4A3210-PDOC-001", first.contentId)
        assertEquals("Les Ombres d Eldoria Tome 2", first.title)
        assertEquals(listOf("Dupont Jean"), first.authors)
        assertFalse(first.isRead)
        assertEquals(32.0f, first.progressPercent ?: 0f, 0.01f)

        val second = parsed[1]
        assertEquals(KindleSource.KINDLE_PDOC, second.source)
        assertNull(second.asin)
        assertEquals("A1B2C3D4E5F6G7H8", second.contentId)
        assertEquals("Guide Pratique Send To Kindle", second.title)
        assertTrue(second.authors.isEmpty())
        assertTrue(second.isRead)
    }

    @Test
    fun `exclusion keys avoid Store vs PDOC collisions and preserve backward compatibility with legacy blacklists`() {
        val storeBook = com.litera.app.domain.model.KindleScrapedBook(
            asin = "B089SAMEID",
            contentId = "B089SAMEID",
            source = KindleSource.KINDLE_STORE,
            title = "Titre Test",
            authors = listOf("Auteur Test")
        )
        val pdocSameId = com.litera.app.domain.model.KindleScrapedBook(
            asin = null,
            contentId = "B089SAMEID",
            source = KindleSource.KINDLE_PDOC,
            title = "Titre Test",
            authors = listOf("Auteur Test")
        )

        val storeKey = KindleSyncMapper.exclusionKey(storeBook)
        val pdocKey = KindleSyncMapper.exclusionKey(pdocSameId)
        assertEquals("asin:B089SAMEID", storeKey)
        assertEquals("pdoc:B089SAMEID", pdocKey)

        // Rétrocompatibilité d'une ancienne blacklist basée sur le titre
        val legacyBlacklist = setOf("title:titre test|auteur test")
        assertTrue(KindleSyncMapper.matchesBlacklist(pdocSameId, legacyBlacklist))
        // Mais l'exclusion d'un achat Store par ASIN n'exclut pas un PDOC distinct
        assertFalse(KindleSyncMapper.matchesBlacklist(pdocSameId, setOf("asin:B089SAMEID")))
    }

    @Test
    fun `mutualized Store and PDOC sync imports Cloud EPUBs, deduplicates by contentId or title+author, and supports local removal when excluded`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val repo = BookRepositoryImpl.forTesting(bookDao, sagaDao)

        // Document personnel déjà présent (sera marqué exclu et retiré localement)
        repo.upsertBook(
            Book(
                id = "pdoc-existing-del",
                asin = null,
                kindleSource = KindleSource.KINDLE_PDOC.storageValue,
                kindleContentId = "PDOC_REMOVE_999999",
                title = "Brouillon Exclu",
                authors = listOf("Moi"),
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.EPUB,
                platform = "Kindle"
            ),
            triggerBackup = false
        )

        // EPUB ajouté manuellement sans contentId (doit dédupliquer par titre+auteur et enrichir le contentId)
        repo.upsertBook(
            Book(
                id = "pdoc-manual-match",
                asin = null,
                title = "Mon Roman Cloud",
                authors = listOf("Auteur Indé"),
                mediaType = MediaType.DIGITAL,
                digitalFormat = DigitalFormat.EPUB,
                platform = "Kindle",
                rating = 4.0f,
                personalNotes = "Envoyé via @kindle.com"
            ),
            triggerBackup = false
        )

        val scanJson = """
            [
              {
                "asin": "B089STORE1",
                "contentId": "B089STORE1",
                "source": "kindle_store",
                "title": "Achat Kindle Store",
                "authors": ["Auteur Store"],
                "isRead": false,
                "progressPercent": 20
              },
              {
                "contentId": "PDOC_NEW_1234567890",
                "source": "kindle_pdoc",
                "title": "Nouveau_Doc_Perso.epub",
                "authors": ["Auteur_Cloud"],
                "isRead": true,
                "progressPercent": 100
              },
              {
                "contentId": "PDOC_MANUAL_MATCH_777",
                "source": "kindle_pdoc",
                "title": "Mon_Roman_Cloud.epub",
                "authors": ["Auteur Indé"],
                "isRead": false,
                "progressPercent": 55
              },
              {
                "contentId": "PDOC_REMOVE_999999",
                "source": "kindle_pdoc",
                "title": "Brouillon Exclu",
                "authors": ["Moi"],
                "isRead": false,
                "progressPercent": 5
              }
            ]
        """.trimIndent()

        val blacklist = mutableSetOf("pdoc:PDOC_REMOVE_999999")
        val manager = KindleSyncManager.forTesting(
            bookRepository = repo,
            readExcludedKeys = { blacklist.toSet() },
            saveExcludedKeys = { updated ->
                blacklist.clear()
                blacklist.addAll(updated)
            }
        )

        val review = manager.buildReviewList(scanJson).getOrThrow()
        assertEquals(4, review.size)
        assertEquals(1, review.count { it.book.source == KindleSource.KINDLE_STORE })
        assertEquals(3, review.count { it.book.source == KindleSource.KINDLE_PDOC })

        val removedReview = review.first { it.key == "pdoc:PDOC_REMOVE_999999" }
        assertTrue(removedReview.isExcluded)
        assertTrue(removedReview.existsInLibrary)

        val matchedReview = review.first { it.key == "pdoc:PDOC_MANUAL_MATCH_777" }
        assertFalse(matchedReview.isExcluded)
        assertTrue(matchedReview.existsInLibrary)

        val syncRes = manager.syncSelectedBooks(
            scrapedBooks = review.map { it.book },
            excludedKeys = blacklist.toSet(),
            removeExcludedFromLibrary = true
        ).getOrThrow()

        assertEquals(2, syncRes.addedCount)
        assertEquals(1, syncRes.updatedCount)
        assertEquals(1, syncRes.excludedCount)
        assertEquals(1, syncRes.removedCount)

        // Vérifie la suppression locale du PDOC exclu
        assertNull(bookDao.getById("pdoc-existing-del"))

        // Vérifie le PDOC créé (format EPUB, asin null, kindleSource=kindle_pdoc, status READ)
        val createdPdoc = bookDao.getAllBooksOnce()
            .firstOrNull { it.kindleContentId == "PDOC_NEW_1234567890" }
            ?.toDomain()
        assertNotNull(createdPdoc)
        assertNull(createdPdoc!!.asin)
        assertEquals(KindleSource.KINDLE_PDOC.storageValue, createdPdoc.kindleSource)
        assertEquals(DigitalFormat.EPUB, createdPdoc.digitalFormat)
        assertEquals("Nouveau Doc Perso", createdPdoc.title)
        assertEquals(ReadingStatus.READ, createdPdoc.readingStatus)

        // Vérifie le PDOC dédupliqué (notes/note conservées + contentId complété + 55%)
        val updatedManual = bookDao.getById("pdoc-manual-match")?.toDomain()
        assertNotNull(updatedManual)
        assertEquals("PDOC_MANUAL_MATCH_777", updatedManual!!.kindleContentId)
        assertEquals(KindleSource.KINDLE_PDOC.storageValue, updatedManual.kindleSource)
        assertEquals(ReadingStatus.READING, updatedManual.readingStatus)
        assertEquals(55f, updatedManual.progressPercent ?: 0f, 0.01f)
        assertEquals(4.0f, updatedManual.rating, 0.01f)
        assertEquals("Envoyé via @kindle.com", updatedManual.personalNotes)
    }

    @Test
    fun `KindleWebScraper visiblePortals orders Kindle Cloud first, hides single-source tab bar, and always targets pdocs for Contenu Amazon`() {
        // Les deux cochés : [Kindle Cloud, Contenu Amazon] avec Kindle Cloud actif par défaut
        val bothPortals = KindleWebScraper.visiblePortals(includeStore = true, includePdocs = true)
        assertEquals(listOf(KindlePortal.KINDLE_CLOUD, KindlePortal.AMAZON_PDOCS), bothPortals)
        assertEquals(KindleWebScraper.KINDLE_READER_URL, KindleWebScraper.initialUrlFor(KindlePortal.KINDLE_CLOUD))
        assertEquals(KindleWebScraper.AMAZON_MYCD_PDOCS_URL, KindleWebScraper.initialUrlFor(KindlePortal.AMAZON_PDOCS))

        // Seul Livres achetés coché : uniquement Kindle Cloud
        assertEquals(
            listOf(KindlePortal.KINDLE_CLOUD),
            KindleWebScraper.visiblePortals(includeStore = true, includePdocs = false)
        )

        // Seul Documents personnels coché : uniquement Contenu Amazon (pdocs)
        assertEquals(
            listOf(KindlePortal.AMAZON_PDOCS),
            KindleWebScraper.visiblePortals(includeStore = false, includePdocs = true)
        )

        // Aucun coché : liste vide
        assertTrue(KindleWebScraper.visiblePortals(includeStore = false, includePdocs = false).isEmpty())

        // Contenu Amazon pointe toujours sur pdocs
        assertEquals(
            KindleWebScraper.AMAZON_MYCD_PDOCS_URL,
            KindleWebScraper.defaultMycdUrl(includeStore = true, includePdocs = true)
        )

        val extractionJs = KindleWebScraper.buildExtractionJs(includeStore = false, includePdocs = true)
        assertTrue(extractionJs.contains("window.__literaScanJob"))
        assertTrue(extractionJs.contains("GetContentOwnershipData"))
        assertTrue(extractionJs.contains("KindlePDoc"))
        assertTrue(extractionJs.contains("digital_entity_title"))
        assertTrue(extractionJs.contains("information_row"))
        assertTrue(extractionJs.contains("resolveMycdCsrfToken"))
        assertFalse(extractionJs.contains("LiteraKindleBridge"))
        assertFalse(extractionJs.contains("window.fetch ="))
        assertFalse(extractionJs.contains("XMLHttpRequest.prototype"))

        val runningPoll = KindleWebScraper.parsePollResultJson(
            "\"{\\\"status\\\":\\\"running\\\",\\\"progress\\\":\\\"Scan en cours...\\\"}\""
        )
        assertEquals("running", runningPoll.status)
        assertEquals("Scan en cours...", runningPoll.progress)

        val donePoll = KindleWebScraper.parsePollResultJson(
            "\"{\\\"status\\\":\\\"done\\\",\\\"booksJson\\\":\\\"[{\\\\\\\"title\\\\\\\":\\\\\\\"Dune\\\\\\\"}]\\\"}\""
        )
        assertEquals("done", donePoll.status)
        assertEquals("[{\"title\":\"Dune\"}]", donePoll.booksJson)

        val idlePoll = KindleWebScraper.parsePollResultJson("null")
        assertEquals("idle", idlePoll.status)
    }

    @Test
    fun `PDOC query cleanup strips extensions, underscores, brackets and edition noise before metadata search`() {
        assertEquals(
            "Quicksilver Tome 1",
            KindleJsonParser.cleanTitleForMetadataSearch("Quicksilver_Tome_1_[EPUB]_(French Edition).epub")
        )
        assertEquals(
            "Le Prieuré de l'Oranger",
            KindleJsonParser.cleanTitleForMetadataSearch("Le_Prieuré_de_l'Oranger (Format Kindle) [Z-Lib].pdf")
        )
        assertEquals(
            "Callie Hart",
            KindleJsonParser.cleanAuthorForMetadataSearch("Par Hart, Callie [EPUB]")
        )
    }

    @Test
    fun `PDOC import enriches full metadata and local covers with live progress, survives failures, and preserves personal fields`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val repo = BookRepositoryImpl.forTesting(bookDao, sagaDao)

        val queriedTerms = mutableListOf<String>()
        val fakeMetadataRepo = object : MetadataRepository {
            override suspend fun fetchByIsbn(rawIsbn: String, preferredCategory: BookCategory?): MetadataSearchCandidate? = null

            override suspend fun searchByQuery(
                query: String,
                includeAmazon: Boolean,
                preferredCategory: BookCategory?
            ): List<MetadataSearchCandidate> {
                queriedTerms.add(query)
                return when {
                    query.contains("Dune", ignoreCase = true) -> listOf(
                        MetadataSearchCandidate(
                            source = "Google Books",
                            isbn13 = "9782266320542",
                            isbn10 = "2266320548",
                            title = "Dune : Le cycle de Dune, tome 1",
                            authors = listOf("Frank Herbert"),
                            publisher = "Pocket",
                            publishedYear = 2021,
                            pageCount = 928,
                            language = "fr",
                            description = "Sur la planète désertique Arrakis se joue le destin de Paul Atréides et de l'épice.",
                            coverUrl = "https://books.google.com/dune_hd.jpg",
                            genres = listOf("Science-Fiction", "Classique")
                        )
                    )
                    query.contains("Introuvable", ignoreCase = true) -> {
                        throw RuntimeException("HTTP 429 / Timeout simulé")
                    }
                    else -> emptyList()
                }
            }

            override suspend fun enrichCandidate(
                candidate: MetadataSearchCandidate,
                preferredCategory: BookCategory?
            ): MetadataSearchCandidate = candidate
        }

        val syncManager = KindleSyncManager.forTesting(
            bookRepository = repo,
            metadataRepository = fakeMetadataRepo,
            customCoverResolver = { book, meta ->
                if (meta?.coverUrl != null) {
                    ResolvedCover(
                        localPath = "/data/covers/${book.id}.jpg",
                        sourceUrl = meta.coverUrl!!,
                        sourceName = "Google Books"
                    )
                } else {
                    null
                }
            }
        )

        val progressUpdates = mutableListOf<String>()
        val scraped = listOf(
            KindleScrapedBook(
                contentId = "PDOC_DUNE_001",
                source = KindleSource.KINDLE_PDOC,
                title = "Dune [EPUB] (French Edition)",
                authors = listOf("Frank_Herbert.epub"),
                isRead = true,
                progressPercent = 100f
            ),
            KindleScrapedBook(
                contentId = "PDOC_TIMEOUT_002",
                source = KindleSource.KINDLE_PDOC,
                title = "Manuscrit Introuvable [PDF]",
                authors = listOf("Auteur Inconnu"),
                isRead = false,
                progressPercent = 15f
            )
        )

        val res = syncManager.syncSelectedBooks(
            scrapedBooks = scraped,
            excludedKeys = emptySet(),
            removeExcludedFromLibrary = false,
            onProgress = { progressUpdates.add(it) },
            rateLimitDelayMs = 0L
        ).getOrThrow()

        assertEquals(2, res.addedCount)
        assertEquals(
            listOf(
                "Import et récupération des métadonnées (1/2)…",
                "Import et récupération des métadonnées (2/2)…"
            ),
            progressUpdates
        )
        assertTrue(queriedTerms.any { it.contains("Dune") && !it.contains("[EPUB]") && !it.contains("French Edition") })

        val enrichedDune = bookDao.getAllBooksOnce()
            .first { it.kindleContentId == "PDOC_DUNE_001" }
            .toDomain()
        assertEquals("Dune", enrichedDune.title)
        assertEquals("Le cycle de Dune, tome 1", enrichedDune.subtitle)
        assertEquals("Pocket", enrichedDune.publisher)
        assertEquals(2021, enrichedDune.publishedYear)
        assertEquals(928, enrichedDune.pageCount)
        assertEquals("fr", enrichedDune.language)
        assertEquals("9782266320542", enrichedDune.isbn13)
        assertEquals(
            "Sur la planète désertique Arrakis se joue le destin de Paul Atréides et de l'épice.",
            enrichedDune.description
        )
        assertTrue(enrichedDune.genres.contains("Science-Fiction"))
        assertEquals("https://books.google.com/dune_hd.jpg", enrichedDune.coverUrl)
        assertEquals("/data/covers/${enrichedDune.id}.jpg", enrichedDune.localCoverPath)
        assertEquals(KindleSource.KINDLE_PDOC.storageValue, enrichedDune.kindleSource)

        // Le livre en erreur / introuvable reste bien importé sans bloquer le lot, avec titre nettoyé
        val fallbackBook = bookDao.getAllBooksOnce()
            .firstOrNull { it.kindleContentId == "PDOC_TIMEOUT_002" }
            ?.toDomain()
        assertNotNull(fallbackBook)
        assertEquals("Manuscrit Introuvable", fallbackBook!!.title)
    }

    @Test
    fun `cleanBookTitleAndAuthor handles dot separators, Auteur-Titre patterns, emails and display case normalization`() {
        val dotted = KindleJsonParser.cleanBookTitleAndAuthor(
            rawTitle = "les.ombres.d.eldoria.tome.2.[EPUB].epub",
            rawAuthor = "romain.perso@gmail.com"
        )
        assertEquals("Les Ombres d Eldoria Tome 2", dotted.title)
        assertNull(dotted.author)

        val authorFirst = KindleJsonParser.cleanBookTitleAndAuthor(
            rawTitle = "Rebecca Yarros - Fourth Wing [EPUB] (Z-Library).epub",
            rawAuthor = "calibre"
        )
        assertEquals("Fourth Wing", authorFirst.title)
        assertEquals("Rebecca Yarros", authorFirst.author)

        val titleFirst = KindleJsonParser.cleanBookTitleAndAuthor(
            rawTitle = "La Passe-Miroir - Christelle Dabos (French Edition).pdf",
            rawAuthor = null
        )
        assertEquals("La Passe-Miroir", titleFirst.title)
        assertEquals("Christelle Dabos", titleFirst.author)

        val caps = KindleJsonParser.cleanBookTitleAndAuthor(
            rawTitle = "LES MISÉRABLES (EDITION FRANCAISE).epub",
            rawAuthor = "VICTOR HUGO"
        )
        assertEquals("Les Misérables", caps.title)
        assertEquals("Victor Hugo", caps.author)
    }

    @Test
    fun `PDOC progressive cascade replaces raw filename with official API title, rejects generic pdoc placeholders, and falls back to clean title`() = runBlocking {
        val bookDao = InMemoryBookDao()
        val sagaDao = InMemorySagaDao()
        val repo = BookRepositoryImpl.forTesting(bookDao, sagaDao)

        val progressiveCalls = mutableListOf<Pair<String, String?>>()
        val capturedCoverUrls = mutableListOf<String?>()

        val fakeMetaRepo = object : MetadataRepository {
            override suspend fun fetchByIsbn(rawIsbn: String, preferredCategory: BookCategory?): MetadataSearchCandidate? = null
            override suspend fun searchByQuery(query: String, includeAmazon: Boolean, preferredCategory: BookCategory?): List<MetadataSearchCandidate> = emptyList()
            override suspend fun enrichCandidate(candidate: MetadataSearchCandidate, preferredCategory: BookCategory?): MetadataSearchCandidate = candidate

            override suspend fun findBestMatchForTitleAuthor(
                cleanTitle: String,
                cleanAuthor: String?,
                preferredCategory: BookCategory
            ): MetadataSearchCandidate? {
                progressiveCalls.add(cleanTitle to cleanAuthor)
                return if (cleanTitle.contains("Fourth Wing", ignoreCase = true)) {
                    MetadataSearchCandidate(
                        source = "Google Books + Apple Books",
                        isbn13 = "9782386170001",
                        title = "Fourth Wing",
                        authors = listOf("Rebecca Yarros"),
                        publisher = "Hugo Roman",
                        publishedYear = 2024,
                        pageCount = 540,
                        language = "fr",
                        description = "Violet Sorrengail intègre l'académie militaire de Basgiath malgré sa fragilité physique.",
                        coverUrl = "http://books.google.com/fourth_wing_hd.jpg",
                        genres = listOf("Romantasy")
                    )
                } else {
                    null
                }
            }
        }

        val syncManager = KindleSyncManager.forTesting(
            bookRepository = repo,
            metadataRepository = fakeMetaRepo,
            customCoverResolver = { book, meta ->
                capturedCoverUrls.add(meta?.coverUrl)
                if (meta?.coverUrl != null) {
                    ResolvedCover(
                        localPath = "/data/covers/${book.id}.jpg",
                        sourceUrl = meta.coverUrl!!.replace("http://", "https://"),
                        sourceName = "Google Books"
                    )
                } else {
                    null
                }
            }
        )

        val scraped = listOf(
            KindleScrapedBook(
                contentId = "PDOC_FW_100",
                source = KindleSource.KINDLE_PDOC,
                title = "Rebecca Yarros - Fourth Wing [EPUB] (Z-Library).epub",
                authors = listOf("user.mail@gmail.com"),
                coverUrl = "https://www.amazon.fr/hz/mycd/pdoc-generic-thumb.png",
                isRead = false,
                progressPercent = 40f
            ),
            KindleScrapedBook(
                contentId = "PDOC_LOCAL_200",
                source = KindleSource.KINDLE_PDOC,
                title = "roman_independant_inexistant_[EPUB].epub",
                authors = listOf("moi@outlook.fr"),
                coverUrl = null,
                isRead = false,
                progressPercent = 0f
            )
        )

        val res = syncManager.syncSelectedBooks(
            scrapedBooks = scraped,
            excludedKeys = emptySet(),
            removeExcludedFromLibrary = false,
            rateLimitDelayMs = 0L
        ).getOrThrow()

        assertEquals(2, res.addedCount)
        assertTrue(progressiveCalls.any { it.first == "Fourth Wing" && it.second == "Rebecca Yarros" })
        assertTrue("http://books.google.com/fourth_wing_hd.jpg" in capturedCoverUrls)

        val fw = bookDao.getAllBooksOnce().first { it.kindleContentId == "PDOC_FW_100" }.toDomain()
        assertEquals("Fourth Wing", fw.title)
        assertEquals(listOf("Rebecca Yarros"), fw.authors)
        assertEquals("Hugo Roman", fw.publisher)
        assertEquals(2024, fw.publishedYear)
        assertEquals(540, fw.pageCount)
        assertEquals("9782386170001", fw.isbn13)
        assertEquals("https://books.google.com/fourth_wing_hd.jpg", fw.coverUrl)
        assertEquals("/data/covers/${fw.id}.jpg", fw.localCoverPath)

        // Aucun résultat API : titre nettoyé avec casse propre et email retiré
        val localOnly = bookDao.getAllBooksOnce().first { it.kindleContentId == "PDOC_LOCAL_200" }.toDomain()
        assertEquals("Roman Independant Inexistant", localOnly.title)
        assertTrue(localOnly.authors.isEmpty())

        // pickBestMetadataCandidate gère les suffixes de tome
        val candidateMatch = syncManager.pickBestMetadataCandidate(
            cleanTitle = "Fourth Wing - Tome 1",
            cleanAuthor = "Rebecca Yarros",
            candidates = listOf(
                MetadataSearchCandidate(
                    source = "Google Books",
                    title = "Fourth Wing",
                    authors = listOf("Rebecca Yarros")
                )
            )
        )
        assertNotNull(candidateMatch)
        assertEquals("Fourth Wing", candidateMatch?.title)
    }

    @Test
    fun `KindleWebScraper buildExtractionJs toggles Store and PDOC sources cleanly across Cloud Reader and MYCD`() {
        val storeOnlyJs = KindleWebScraper.buildExtractionJs(includeStore = true, includePdocs = false)
        assertTrue(storeOnlyJs.contains("var INCLUDE_STORE = true;"))
        assertTrue(storeOnlyJs.contains("var INCLUDE_PDOCS = false;"))
        assertTrue(storeOnlyJs.contains("KindleEBook"))
        assertTrue(storeOnlyJs.contains("KindlePDoc"))

        val pdocsOnlyJs = KindleWebScraper.buildExtractionJs(includeStore = false, includePdocs = true)
        assertTrue(pdocsOnlyJs.contains("var INCLUDE_STORE = false;"))
        assertTrue(pdocsOnlyJs.contains("var INCLUDE_PDOCS = true;"))
        assertTrue(pdocsOnlyJs.contains("/hz/mycd/digital-console/ajax"))
        assertTrue(pdocsOnlyJs.contains("/kindle-library/search"))
    }

    @Test
    fun `migration 7 to 8 adds kindleSource and kindleContentId columns and backup round-trip preserves them`() {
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

        DatabaseModule.MIGRATION_7_8.migrate(db)

        assertTrue(executedSql.any { it.contains("ADD COLUMN `kindleSource` TEXT") })
        assertTrue(executedSql.any { it.contains("ADD COLUMN `kindleContentId` TEXT") })
        assertTrue(executedSql.any { it.contains("CREATE INDEX IF NOT EXISTS `index_books_kindleContentId` ON `books` (`kindleContentId`)") })

        val book = Book(
            id = "pdoc-roundtrip-1",
            title = "Document Personnel Test",
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.EPUB,
            platform = "Kindle",
            kindleSource = KindleSource.KINDLE_PDOC.storageValue,
            kindleContentId = "PDOC_ROUND_987654321"
        )
        val roundEntity = book.toEntity().toDomain()
        assertEquals("kindle_pdoc", roundEntity.kindleSource)
        assertEquals("PDOC_ROUND_987654321", roundEntity.kindleContentId)

        val json = BackupSerializer.toJson(listOf(book), pretty = false)
        val restoredJson = BackupSerializer.fromJson(json).first()
        assertEquals("kindle_pdoc", restoredJson.kindleSource)
        assertEquals("PDOC_ROUND_987654321", restoredJson.kindleContentId)

        val csv = BackupSerializer.toCsv(listOf(book))
        val restoredCsv = BackupSerializer.fromCsv(csv).first()
        assertEquals("kindle_pdoc", restoredCsv.kindleSource)
        assertEquals("PDOC_ROUND_987654321", restoredCsv.kindleContentId)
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
        override suspend fun findByIsbn(isbn: String): BookEntity? = null
        override suspend fun findByAsin(asin: String): BookEntity? =
            map.values.firstOrNull { it.asin?.equals(asin, ignoreCase = true) == true }
        override suspend fun findByAbsItemId(absItemId: String): BookEntity? =
            map.values.firstOrNull { it.absItemId == absItemId }
        override suspend fun findByExactTitle(title: String): List<BookEntity> = emptyList()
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
