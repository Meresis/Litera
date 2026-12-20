package com.litera.app.data.remote.audiobookshelf

import com.litera.app.domain.model.PurchasePriceSource
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.RetailPriceDefaults
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.SeriesNameGuard
import com.litera.app.domain.util.TitleSubtitleNormalizer
import java.util.UUID
import kotlin.math.roundToInt

data class AbsProgressResolution(
    val status: ReadingStatus,
    val progressPercent: Float,
    val dateStarted: Long?,
    val dateFinished: Long?
)

class AudiobookshelfBookIndex(initialBooks: List<Book>) {
    private val byAbsItemId = LinkedHashMap<String, Book>(initialBooks.size)
    private val byAsin = LinkedHashMap<String, Book>()
    private val byIsbn13 = LinkedHashMap<String, Book>()
    private val byIsbn10 = LinkedHashMap<String, Book>()
    private val byNormalizedTitle = LinkedHashMap<String, MutableList<Book>>()
    private val byId = LinkedHashMap<String, Book>(initialBooks.size)

    init {
        initialBooks.forEach { indexBook(it) }
    }

    fun indexBook(book: Book) {
        val previous = byId.put(book.id, book)
        if (previous != null && previous.localCoverPath != book.localCoverPath) {
            // Rien de plus requis, byId garde la référence la plus récente
        }
        book.absItemId?.takeIf { it.isNotBlank() }?.let { byAbsItemId[it] = book }
        if (book.category == BookCategory.AUDIOBOOK) {
            book.asin?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()?.let { byAsin[it] = book }
            book.isbn13?.takeIf { it.isNotBlank() }?.let { byIsbn13[it] = book }
            book.isbn10?.takeIf { it.isNotBlank() }?.let { byIsbn10[it] = book }
            val titleKey = SagaNameNormalizer.normalizeKey(book.title)
            if (titleKey.isNotBlank()) {
                val bucket = byNormalizedTitle.getOrPut(titleKey) { mutableListOf() }
                bucket.removeAll { it.id == book.id }
                bucket.add(book)
            }
        }
    }

    fun isCoverPathUsedByOther(bookId: String, coverPath: String): Boolean {
        return byId.values.any { it.id != bookId && it.localCoverPath == coverPath }
    }

    fun findMatchingBook(item: AbsLibraryItem): Book? {
        byAbsItemId[item.id]?.let { return it }

        val cleanAsin = item.asin?.let { IsbnUtils.extractAsin(it) }?.lowercase()
        if (cleanAsin != null) {
            byAsin[cleanAsin]?.let { return it }
        }
        val parsedIsbn = item.isbn?.let { IsbnUtils.parseIdentifier(it) }
        parsedIsbn?.isbn13?.let { isbn13 ->
            byIsbn13[isbn13]?.let { return it }
        }
        parsedIsbn?.isbn10?.let { isbn10 ->
            byIsbn10[isbn10]?.let { return it }
        }

        val normTitle = SagaNameNormalizer.normalizeKey(item.title)
        if (normTitle.isBlank()) return null
        val candidates = byNormalizedTitle[normTitle].orEmpty()
        if (candidates.isEmpty()) return null
        val itemAuthorKeys = item.authors.map { SagaNameNormalizer.normalizeKey(it) }
            .filter { it.isNotEmpty() }
            .toSet()

        return candidates.firstOrNull { book ->
            if (itemAuthorKeys.isEmpty() || book.authors.isEmpty()) return@firstOrNull true
            val bookAuthorKeys = book.authors.map { SagaNameNormalizer.normalizeKey(it) }
                .filter { it.isNotEmpty() }
            bookAuthorKeys.any { it in itemAuthorKeys }
        }
    }
}

object AudiobookshelfSyncMapper {

    const val AUDIO_SOURCE_AUDIOBOOKSHELF = "Audiobookshelf"

    /**
     * Recherche un livre existant dans Litera selon l'ordre imposé :
     * 1. absItemId exact
     * 2. ASIN ou ISBN parmi les livres de catégorie AUDIOBOOK
     * 3. Titre + Auteur normalisés parmi les livres de catégorie AUDIOBOOK
     */
    fun findMatchingBook(item: AbsLibraryItem, existingBooks: List<Book>): Book? {
        existingBooks.firstOrNull { it.absItemId == item.id }?.let { return it }

        val audiobooks = existingBooks.filter { it.category == BookCategory.AUDIOBOOK }
        val cleanAsin = item.asin?.let { IsbnUtils.extractAsin(it) }
        val parsedIsbn = item.isbn?.let { IsbnUtils.parseIdentifier(it) }
        val itemIsbn13 = parsedIsbn?.isbn13
        val itemIsbn10 = parsedIsbn?.isbn10

        if (cleanAsin != null || itemIsbn13 != null || itemIsbn10 != null) {
            audiobooks.firstOrNull { book ->
                (cleanAsin != null && book.asin?.equals(cleanAsin, ignoreCase = true) == true) ||
                    (itemIsbn13 != null && book.isbn13 == itemIsbn13) ||
                    (itemIsbn10 != null && book.isbn10 == itemIsbn10)
            }?.let { return it }
        }

        val normTitle = SagaNameNormalizer.normalizeKey(item.title)
        if (normTitle.isBlank()) return null
        val itemAuthorKeys = item.authors.map { SagaNameNormalizer.normalizeKey(it) }.filter { it.isNotEmpty() }.toSet()

        return audiobooks.firstOrNull { book ->
            val bookTitleKey = SagaNameNormalizer.normalizeKey(book.title)
            if (bookTitleKey != normTitle) return@firstOrNull false
            if (itemAuthorKeys.isEmpty() || book.authors.isEmpty()) return@firstOrNull true
            val bookAuthorKeys = book.authors.map { SagaNameNormalizer.normalizeKey(it) }.filter { it.isNotEmpty() }
            bookAuthorKeys.any { it in itemAuthorKeys }
        }
    }

    fun resolveProgressAndStatus(
        progress: AbsMediaProgress?,
        existing: Book?,
        now: Long = System.currentTimeMillis()
    ): AbsProgressResolution {
        val ratio = progress?.progress?.coerceIn(0.0, 1.0) ?: 0.0
        val finished = progress != null && (progress.isFinished || ratio >= 0.98)

        return when {
            finished -> {
                val finishedAt = progress!!.finishedAt?.takeIf { it > 0L }
                    ?: existing?.dateFinished
                    ?: now
                val startedAt = existing?.dateStarted
                    ?: progress.lastUpdate?.takeIf { it > 0L }
                    ?: finishedAt
                AbsProgressResolution(
                    status = ReadingStatus.READ,
                    progressPercent = 100f,
                    dateStarted = startedAt,
                    dateFinished = finishedAt
                )
            }
            ratio > 0.0 -> {
                val pct = (ratio * 100.0).toFloat().coerceIn(0f, 100f)
                val startedAt = existing?.dateStarted
                    ?: progress?.lastUpdate?.takeIf { it > 0L }
                    ?: now
                AbsProgressResolution(
                    status = ReadingStatus.READING,
                    progressPercent = pct,
                    dateStarted = startedAt,
                    dateFinished = existing?.dateFinished
                )
            }
            else -> {
                if (existing != null &&
                    (existing.readingStatus == ReadingStatus.READ || existing.readingStatus == ReadingStatus.ABANDONED)
                ) {
                    AbsProgressResolution(
                        status = existing.readingStatus,
                        progressPercent = existing.progressPercent ?: if (existing.readingStatus == ReadingStatus.READ) 100f else 0f,
                        dateStarted = existing.dateStarted,
                        dateFinished = existing.dateFinished
                    )
                } else {
                    AbsProgressResolution(
                        status = ReadingStatus.TO_READ,
                        progressPercent = 0f,
                        dateStarted = existing?.dateStarted,
                        dateFinished = existing?.dateFinished
                    )
                }
            }
        }
    }

    fun extractSafeSeries(item: AbsLibraryItem): AbsSeriesEntry? {
        for (entry in item.series) {
            val safe = SeriesNameGuard.sanitize(entry.name, item.publisher) ?: continue
            return entry.copy(name = safe)
        }
        return null
    }

    fun mergeAbsItem(
        item: AbsLibraryItem,
        progress: AbsMediaProgress?,
        existing: Book?,
        resolvedSagaId: Long?,
        resolvedSagaName: String?,
        resolvedSeriesVolume: Double?,
        localCoverPath: String?,
        coverUrl: String?,
        now: Long = System.currentTimeMillis(),
        bookId: String? = null
    ): Book {
        val cleanedRawTitle = TitleSubtitleNormalizer.cleanImportedSeparators(item.title)
        val cleanedRawSubtitle = item.subtitle?.let { TitleSubtitleNormalizer.cleanImportedSeparators(it) }
        val normalizedTitles = TitleSubtitleNormalizer.normalize(cleanedRawTitle, cleanedRawSubtitle)
        val finalTitle = normalizedTitles.title.ifBlank { cleanedRawTitle.ifBlank { item.title.trim() } }
        val finalSubtitle = normalizedTitles.subtitle

        val parsedIsbn = item.isbn?.let { IsbnUtils.parseIdentifier(it) }
        val isbn13 = parsedIsbn?.isbn13 ?: existing?.isbn13
        val isbn10 = parsedIsbn?.isbn10 ?: isbn13?.let { IsbnUtils.isbn13ToIsbn10(it) } ?: existing?.isbn10
        val asin = item.asin?.let { IsbnUtils.extractAsin(it) } ?: parsedIsbn?.asin ?: existing?.asin

        val normalizedPrimary = GenreShelfCatalog.primaryGenre(item.genres)
        val mergedGenres = when {
            item.genres.isEmpty() -> existing?.genres.orEmpty()
            normalizedPrimary != null -> GenreShelfCatalog.withPrimaryGenre(item.genres, normalizedPrimary)
            else -> item.genres
        }

        val durationMinutes = item.durationSeconds
            ?.takeIf { it > 0.0 }
            ?.let { (it / 60.0).roundToInt().coerceAtLeast(1) }
            ?: existing?.durationMinutes

        val narrator = item.narrators.joinToString(", ").takeIf { it.isNotBlank() }
            ?: existing?.narrator

        val progressResolution = resolveProgressAndStatus(progress, existing, now)

        val defaultPublisherPrice = existing?.publisherPrice ?: RetailPriceDefaults.defaultRetailPrice(
            mediaType = MediaType.DIGITAL,
            physicalFormat = null,
            category = BookCategory.AUDIOBOOK,
            genres = mergedGenres,
            title = finalTitle,
            publisher = item.publisher
        )

        val preservedLocation = existing?.location?.takeIf { it.isNotBlank() }
            ?: GenreShelfCatalog.suggestShelf(mergedGenres, BookCategory.AUDIOBOOK)

        return Book(
            id = existing?.id ?: bookId ?: UUID.randomUUID().toString(),
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = asin,
            title = finalTitle,
            subtitle = finalSubtitle,
            authors = item.authors.ifEmpty { existing?.authors.orEmpty() },
            publisher = item.publisher ?: existing?.publisher,
            publishedYear = item.publishedYear ?: existing?.publishedYear,
            pageCount = existing?.pageCount,
            language = existing?.language ?: "fr",
            description = item.description ?: existing?.description,
            coverUrl = coverUrl ?: existing?.coverUrl,
            localCoverPath = localCoverPath ?: existing?.localCoverPath,
            genres = mergedGenres,
            seriesName = resolvedSagaName ?: existing?.seriesName,
            seriesVolume = resolvedSeriesVolume ?: existing?.seriesVolume,
            customTags = existing?.customTags.orEmpty(),
            mediaType = MediaType.DIGITAL,
            physicalFormat = null,
            condition = null,
            location = preservedLocation,
            digitalFormat = DigitalFormat.AUDIOBOOK,
            platform = AUDIO_SOURCE_AUDIOBOOKSHELF,
            readingStatus = progressResolution.status,
            rating = existing?.rating ?: 0f,
            personalNotes = existing?.personalNotes,
            dateAdded = existing?.dateAdded ?: now,
            dateStarted = progressResolution.dateStarted,
            dateFinished = progressResolution.dateFinished,
            publisherPrice = defaultPublisherPrice,
            purchasePrice = existing?.purchasePrice,
            purchasePriceSource = if (existing == null) PurchasePriceSource.UNKNOWN else existing.purchasePriceSource,
            purchaseType = existing?.purchaseType ?: PurchaseType.NEW,
            estimatedResalePrice = existing?.estimatedResalePrice,
            resalePriceLastUpdated = existing?.resalePriceLastUpdated,
            isLent = existing?.isLent ?: false,
            lentTo = existing?.lentTo,
            lentDate = existing?.lentDate,
            palPriority = existing?.palPriority ?: 0,
            category = BookCategory.AUDIOBOOK,
            illustrator = existing?.illustrator,
            colorist = existing?.colorist,
            narrator = narrator,
            durationMinutes = durationMinutes,
            audioSource = AUDIO_SOURCE_AUDIOBOOKSHELF,
            sagaId = resolvedSagaId ?: existing?.sagaId,
            metadataLocked = existing?.metadataLocked ?: true,
            absItemId = item.id,
            progressPercent = progressResolution.progressPercent,
            lastAbsSyncAt = now
        )
    }
}
