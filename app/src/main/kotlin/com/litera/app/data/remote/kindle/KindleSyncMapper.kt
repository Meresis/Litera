package com.litera.app.data.remote.kindle

import com.litera.app.domain.model.PurchasePriceSource
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.KindleScrapedBook
import com.litera.app.domain.model.KindleSource
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.TitleSubtitleNormalizer
import java.util.UUID

data class KindleProgressResolution(
    val readingStatus: ReadingStatus,
    val progressPercent: Float?,
    val dateStarted: Long?,
    val dateFinished: Long?
)

object KindleSyncMapper {

    const val PLATFORM_KINDLE = "Kindle"

    /**
     * Identifiant canonique persistant utilisé pour mémoriser les exclusions Kindle (blacklist),
     * sans collision possible entre les achats Kindle Store et les documents personnels (PDOC).
     */
    fun exclusionKey(scraped: KindleScrapedBook): String {
        val cid = KindleJsonParser.sanitizeKindleContentId(scraped.contentId ?: scraped.asin)
        val normTitle = SagaNameNormalizer.normalizeKey(scraped.title)
        val normAuthor = scraped.authors.firstOrNull()?.let { SagaNameNormalizer.normalizeKey(it) }.orEmpty()

        return if (scraped.source == KindleSource.KINDLE_PDOC) {
            if (cid != null) "pdoc:$cid" else "pdoc_title:$normTitle|$normAuthor"
        } else {
            val cleanAsin = scraped.asin?.let { IsbnUtils.extractAsin(it) }
            when {
                cleanAsin != null -> "asin:${cleanAsin.uppercase()}"
                cid != null -> "store:$cid"
                else -> "title:$normTitle|$normAuthor"
            }
        }
    }

    /**
     * Vérifie si un élément scanné figure dans la liste d'exclusion, en conservant
     * la rétrocompatibilité avec les anciennes clés `title:...` / `asin:...`.
     */
    fun allCandidateKeys(scraped: KindleScrapedBook): Set<String> {
        val canonical = exclusionKey(scraped)
        val normTitle = SagaNameNormalizer.normalizeKey(scraped.title)
        val normAuthor = scraped.authors.firstOrNull()?.let { SagaNameNormalizer.normalizeKey(it) }.orEmpty()
        val legacyTitleKey = "title:$normTitle|$normAuthor"
        val cid = KindleJsonParser.sanitizeKindleContentId(scraped.contentId ?: scraped.asin)
        return buildSet {
            add(canonical)
            if (scraped.source == KindleSource.KINDLE_PDOC) {
                add(legacyTitleKey)
            } else if (cid != null) {
                add("store:$cid")
                IsbnUtils.extractAsin(cid)?.let { add("asin:${it.uppercase()}") }
            }
        }
    }

    fun matchesBlacklist(scraped: KindleScrapedBook, excludedKeys: Set<String>): Boolean {
        return allCandidateKeys(scraped).any { it in excludedKeys }
    }

    /**
     * Recherche un livre existant dans Litera :
     * 1. `kindleContentId` exact (sans croiser un achat Store avec un PDOC explicite)
     * 2. ASIN exact (pour les achats Kindle Store)
     * 3. Titre + Auteur normalisés parmi les livres numériques compatibles
     */
    fun findMatchingBook(scraped: KindleScrapedBook, existingBooks: List<Book>): Book? {
        val cid = KindleJsonParser.sanitizeKindleContentId(scraped.contentId ?: scraped.asin)
        val expectedSource = scraped.source.storageValue

        if (cid != null) {
            existingBooks.firstOrNull { book ->
                val matchesId = book.kindleContentId?.equals(cid, ignoreCase = true) == true
                matchesId && (book.kindleSource == null || book.kindleSource == expectedSource)
            }?.let { return it }
        }

        if (scraped.source == KindleSource.KINDLE_STORE) {
            val cleanAsin = scraped.asin?.let { IsbnUtils.extractAsin(it) }
            if (cleanAsin != null) {
                existingBooks.firstOrNull { book ->
                    book.asin?.equals(cleanAsin, ignoreCase = true) == true &&
                        (book.kindleSource == null || book.kindleSource == expectedSource)
                }?.let { return it }
            }
        }

        val normTitle = SagaNameNormalizer.normalizeKey(scraped.title)
        if (normTitle.isBlank()) return null
        val scrapedAuthorKeys = scraped.authors.map { SagaNameNormalizer.normalizeKey(it) }
            .filter { it.isNotBlank() }
            .toSet()

        val digitalBooks = existingBooks.filter { book ->
            book.mediaType == MediaType.DIGITAL &&
                (book.kindleSource == null || book.kindleSource == expectedSource) &&
                (cid == null || book.kindleContentId.isNullOrBlank() || book.kindleContentId.equals(cid, ignoreCase = true))
        }
        return digitalBooks.firstOrNull { book ->
            val bookTitleKey = SagaNameNormalizer.normalizeKey(book.title)
            if (bookTitleKey != normTitle) return@firstOrNull false
            if (scrapedAuthorKeys.isEmpty() || book.authors.isEmpty()) return@firstOrNull true
            val bookAuthorKeys = book.authors.map { SagaNameNormalizer.normalizeKey(it) }
                .filter { it.isNotBlank() }
            bookAuthorKeys.any { it in scrapedAuthorKeys }
        }
    }

    fun resolveReadingProgress(
        scraped: KindleScrapedBook,
        existing: Book?,
        now: Long = System.currentTimeMillis()
    ): KindleProgressResolution {
        val pct = scraped.progressPercent?.coerceIn(0f, 100f)
        val finished = scraped.isRead || (pct != null && pct >= 98f)
        return when {
            finished -> {
                val finishedAt = existing?.dateFinished ?: now
                val startedAt = existing?.dateStarted ?: finishedAt
                KindleProgressResolution(
                    readingStatus = ReadingStatus.READ,
                    progressPercent = 100f,
                    dateStarted = startedAt,
                    dateFinished = finishedAt
                )
            }
            pct != null && pct > 0f -> {
                KindleProgressResolution(
                    readingStatus = ReadingStatus.READING,
                    progressPercent = pct,
                    dateStarted = existing?.dateStarted ?: now,
                    dateFinished = existing?.dateFinished
                )
            }
            existing != null -> {
                KindleProgressResolution(
                    readingStatus = existing.readingStatus,
                    progressPercent = existing.progressPercent,
                    dateStarted = existing.dateStarted,
                    dateFinished = existing.dateFinished
                )
            }
            else -> {
                KindleProgressResolution(
                    readingStatus = ReadingStatus.TO_READ,
                    progressPercent = 0f,
                    dateStarted = null,
                    dateFinished = null
                )
            }
        }
    }

    fun mergeKindleBook(
        scraped: KindleScrapedBook,
        existing: Book?,
        now: Long = System.currentTimeMillis()
    ): Book {
        val progress = resolveReadingProgress(scraped, existing, now)
        val cleanAsin = if (scraped.source == KindleSource.KINDLE_STORE) {
            scraped.asin?.let { IsbnUtils.extractAsin(it) }
        } else {
            null
        }
        val cleanContentId = KindleJsonParser.sanitizeKindleContentId(scraped.contentId ?: cleanAsin)
            ?: existing?.kindleContentId
        val defaultDigitalFormat = if (scraped.source == KindleSource.KINDLE_PDOC) {
            DigitalFormat.EPUB
        } else {
            DigitalFormat.KINDLE_AZW
        }

        if (existing != null) {
            return existing.copy(
                purchasePriceSource = existing.purchasePriceSource ?: PurchasePriceSource.UNKNOWN,
                asin = existing.asin?.takeIf { it.isNotBlank() } ?: cleanAsin,
                digitalFormat = existing.digitalFormat ?: defaultDigitalFormat,
                platform = existing.platform?.takeIf { it.isNotBlank() } ?: PLATFORM_KINDLE,
                coverUrl = existing.coverUrl?.takeIf { it.isNotBlank() } ?: scraped.coverUrl,
                readingStatus = progress.readingStatus,
                progressPercent = progress.progressPercent,
                dateStarted = progress.dateStarted,
                dateFinished = progress.dateFinished,
                kindleSource = scraped.source.storageValue,
                kindleContentId = cleanContentId
                // Champs personnels strictement préservés : rating, personalNotes, location, purchasePrice, sagaId/seriesName
            )
        }

        val normalized = TitleSubtitleNormalizer.normalize(scraped.title, null)
        val finalTitle = normalized.title.ifBlank { scraped.title.trim() }
        val defaultRetail = RetailPriceDefaults.defaultRetailPrice(
            mediaType = MediaType.DIGITAL,
            physicalFormat = null,
            category = BookCategory.BOOK,
            genres = emptyList(),
            title = finalTitle,
            publisher = null
        )

        return Book(
            id = UUID.randomUUID().toString(),
            asin = cleanAsin,
            title = finalTitle,
            subtitle = normalized.subtitle,
            authors = scraped.authors,
            language = "fr",
            coverUrl = scraped.coverUrl,
            mediaType = MediaType.DIGITAL,
            physicalFormat = null,
            condition = null,
            digitalFormat = defaultDigitalFormat,
            platform = PLATFORM_KINDLE,
            readingStatus = progress.readingStatus,
            dateAdded = now,
            dateStarted = progress.dateStarted,
            dateFinished = progress.dateFinished,
            publisherPrice = defaultRetail,
            purchasePrice = null,
            purchasePriceSource = PurchasePriceSource.UNKNOWN,
            purchaseType = PurchaseType.NEW,
            category = BookCategory.BOOK,
            metadataLocked = true,
            progressPercent = progress.progressPercent,
            kindleSource = scraped.source.storageValue,
            kindleContentId = cleanContentId
        )
    }
}