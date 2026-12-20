package com.litera.app.domain.util

import com.litera.app.domain.model.PurchasePriceSource
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.CategoryStat
import com.litera.app.domain.model.LibraryStats
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MonthlyReadStat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.Saga
import com.litera.app.domain.model.SeriesSummary
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.floor

object LibraryAnalytics {

    fun computeStats(
        books: List<Book>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): LibraryStats {
        if (books.isEmpty()) return LibraryStats()

        val wishlistCount = books.count { it.readingStatus == ReadingStatus.WISHLIST }
        val ownedBooks = books.filter { it.readingStatus != ReadingStatus.WISHLIST }
        if (ownedBooks.isEmpty()) return LibraryStats(wishlistCount = wishlistCount)

        val currentYear = Instant.ofEpochMilli(nowMillis).atZone(zoneId).year
        val currentYm = YearMonth.from(Instant.ofEpochMilli(nowMillis).atZone(zoneId))

        var physical = 0
        var digital = 0
        var novelCount = 0
        var comicCount = 0
        var audiobookCount = 0
        var totalListeningMinutes = 0
        var readThisYear = 0
        var toRead = 0
        var reading = 0
        var read = 0
        var lent = 0
        var ratingSum = 0f
        var ratedCount = 0
        var totalPublisher = 0.0
        var totalSpent = 0.0
        var confirmedRetailValue = 0.0
        var confirmedCount = 0
        var estimatedCount = 0
        var unknownCount = 0
        var estimatedSpend = 0.0
        var totalResale = 0.0

        val genreCounts = mutableMapOf<String, Int>()
        val genreCache = HashMap<String, String?>(64)
        val formatCounts = mutableMapOf<String, Int>()
        val sourceCounts = mutableMapOf<String, Int>()
        val monthBuckets = mutableMapOf<YearMonth, Int>()

        for (book in ownedBooks) {
            when (book.mediaType) {
                MediaType.PHYSICAL -> physical++
                MediaType.DIGITAL -> digital++
            }
            when (book.category) {
                BookCategory.BOOK -> novelCount++
                BookCategory.COMIC -> comicCount++
                BookCategory.AUDIOBOOK -> {
                    audiobookCount++
                    totalListeningMinutes += (book.durationMinutes ?: 0)
                }
            }
            when (book.readingStatus) {
                ReadingStatus.TO_READ -> toRead++
                ReadingStatus.READING -> reading++
                ReadingStatus.READ -> read++
                ReadingStatus.WISHLIST, ReadingStatus.ABANDONED -> Unit
            }
            if (book.isLent) lent++

            if (book.rating > 0f) {
                ratingSum += book.rating
                ratedCount++
            }

            val finishedAt = book.dateFinished
            if (book.readingStatus == ReadingStatus.READ && finishedAt != null) {
                val finishedZoned = Instant.ofEpochMilli(finishedAt).atZone(zoneId)
                if (finishedZoned.year == currentYear) {
                    readThisYear++
                }
                val ym = YearMonth.from(finishedZoned)
                monthBuckets[ym] = (monthBuckets[ym] ?: 0) + 1
            }

            val pubPrice = book.publisherPrice?.takeIf { it > 0.0 }
                ?: RetailPriceDefaults.defaultRetailPrice(book)
            totalPublisher += pubPrice
            val free = book.purchaseType == PurchaseType.GIFT || book.purchaseType == PurchaseType.BORROWED
            when {
                free -> {
                    confirmedCount++
                    confirmedRetailValue += pubPrice
                }
                book.purchasePrice == null || book.purchasePriceSource == PurchasePriceSource.UNKNOWN -> {
                    unknownCount++
                    estimatedSpend += if (book.purchaseType == PurchaseType.USED) pubPrice * 0.5 else pubPrice
                }
                book.purchasePriceSource == PurchasePriceSource.ESTIMATED -> {
                    estimatedCount++
                    estimatedSpend += book.purchasePrice
                }
                else -> {
                    confirmedCount++
                    confirmedRetailValue += pubPrice
                    totalSpent += book.purchasePrice
                }
            }
            if (book.mediaType == MediaType.PHYSICAL) {
                totalResale += (book.estimatedResalePrice ?: 0.0).coerceAtLeast(0.0)
            }

            if (book.genres.isEmpty()) {
                genreCounts[UNCLASSIFIED_GENRE_LABEL] = (genreCounts[UNCLASSIFIED_GENRE_LABEL] ?: 0) + 1
            } else {
                var addedForBook = 0
                val seenInBook = HashSet<String>(4)
                for (rawGenre in book.genres) {
                    val normalized = genreCache.getOrPut(rawGenre) {
                        GenreShelfCatalog.sanitizeGenre(rawGenre)
                    } ?: continue
                    if (seenInBook.add(normalized)) {
                        genreCounts[normalized] = (genreCounts[normalized] ?: 0) + 1
                        addedForBook++
                    }
                }
                if (addedForBook == 0) {
                    genreCounts[UNCLASSIFIED_GENRE_LABEL] = (genreCounts[UNCLASSIFIED_GENRE_LABEL] ?: 0) + 1
                }
            }

            // Séparation stricte Format vs Source
            val formatLabel = when {
                book.category == BookCategory.AUDIOBOOK -> "Audio"
                book.mediaType == MediaType.DIGITAL -> "EPUB"
                else -> "Papier"
            }
            formatCounts[formatLabel] = (formatCounts[formatLabel] ?: 0) + 1

            val sourceLabel = when {
                book.isAudiobookshelfSource -> "Audiobookshelf"
                !book.kindleSource.isNullOrBlank() ||
                    !book.kindleContentId.isNullOrBlank() ||
                    book.platform.equals("Kindle", ignoreCase = true) -> "Kindle"
                else -> "Ajout manuel"
            }
            sourceCounts[sourceLabel] = (sourceCounts[sourceLabel] ?: 0) + 1
        }

        val topGenres = genreCounts.entries
            .sortedByDescending { it.value }
            .take(8)
            .map { CategoryStat(it.key, it.value) }

        val topFormats = formatCounts.entries
            .sortedByDescending { it.value }
            .map { CategoryStat(it.key, it.value) }

        val topSources = sourceCounts.entries
            .sortedByDescending { it.value }
            .map { CategoryStat(it.key, it.value) }

        val frenchMonths = listOf("Jan", "Fév", "Mar", "Avr", "Mai", "Juin", "Juil", "Aoû", "Sep", "Oct", "Nov", "Déc")
        val monthlyPace = (11 downTo 0).map { offset ->
            val ym = currentYm.minusMonths(offset.toLong())
            val label = frenchMonths.getOrElse(ym.monthValue - 1) { "${ym.monthValue}" }
            MonthlyReadStat(monthLabel = label, count = monthBuckets[ym] ?: 0, yearMonthIso = ym.toString())
        }

        val mediaCategoryDistribution = buildList {
            if (novelCount > 0) add(CategoryStat("Romans", novelCount))
            if (comicCount > 0) add(CategoryStat("BD / Manga", comicCount))
            if (audiobookCount > 0) add(CategoryStat("Livres audio", audiobookCount))
        }

        val computedSavings = maxOf(0.0, confirmedRetailValue - totalSpent)

        return LibraryStats(
            totalBooks = ownedBooks.size,
            physicalCount = physical,
            digitalCount = digital,
            readThisYearCount = readThisYear,
            toReadCount = toRead,
            readingCount = reading,
            readCount = read,
            wishlistCount = wishlistCount,
            lentCount = lent,
            averageRating = if (ratedCount > 0) ratingSum / ratedCount else 0f,
            totalPublisherValue = totalPublisher,
            totalPurchaseSpent = totalSpent,
            confirmedPurchaseCount = confirmedCount,
            estimatedPurchasePriceCount = estimatedCount,
            unknownPurchasePriceCount = unknownCount,
            estimatedAdditionalSpend = estimatedSpend,
            totalSavings = computedSavings,
            totalEstimatedResale = totalResale,
            genreDistribution = topGenres,
            formatDistribution = topFormats,
            sourceDistribution = topSources,
            monthlyReadingPace = monthlyPace,
            novelCount = novelCount,
            comicCount = comicCount,
            audiobookCount = audiobookCount,
            totalListeningMinutes = totalListeningMinutes,
            mediaCategoryDistribution = mediaCategoryDistribution,
            ratedCount = ratedCount
        )
    }

    fun groupBySeries(
        books: List<Book>,
        sagas: List<Saga> = emptyList()
    ): List<SeriesSummary> {
        val ownedBooks = books.filter { it.readingStatus != ReadingStatus.WISHLIST }
        val wishlistBooks = books.filter { it.readingStatus == ReadingStatus.WISHLIST }

        val sagaById = sagas.associateBy { it.id }
        val sagaByKey = sagas.associateBy { SagaNameNormalizer.normalizeKey(it.name) }

        val wishlistSagaKeys = mutableSetOf<String>()
        for (wb in wishlistBooks) {
            val byId = wb.sagaId?.let { sagaById[it] }
            val cleanSeries = wb.seriesName?.trim()?.takeIf { it.isNotEmpty() }
            val byKey = cleanSeries?.let { sagaByKey[SagaNameNormalizer.normalizeKey(it)] }
            val matched = byId ?: byKey
            val gk = when {
                matched != null -> "id:${matched.id}"
                cleanSeries != null -> "name:${SagaNameNormalizer.normalizeKey(cleanSeries)}"
                else -> null
            }
            if (gk != null) wishlistSagaKeys.add(gk)
        }

        val groupedBooks = linkedMapOf<String, MutableList<Book>>()
        val resolvedSagaForGroup = linkedMapOf<String, Saga?>()

        for (saga in sagas) {
            val key = "id:${saga.id}"
            groupedBooks.getOrPut(key) { mutableListOf() }
            resolvedSagaForGroup[key] = saga
        }

        for (book in ownedBooks) {
            val byId = book.sagaId?.let { sagaById[it] }
            val cleanSeries = book.seriesName?.trim()?.takeIf { it.isNotEmpty() }
            val byKey = cleanSeries?.let { sagaByKey[SagaNameNormalizer.normalizeKey(it)] }
            val matchedSaga = byId ?: byKey

            val groupKey = when {
                matchedSaga != null -> "id:${matchedSaga.id}"
                cleanSeries != null -> "name:${SagaNameNormalizer.normalizeKey(cleanSeries)}"
                else -> null
            } ?: continue

            groupedBooks.getOrPut(groupKey) { mutableListOf() }.add(book)
            if (groupKey !in resolvedSagaForGroup) {
                resolvedSagaForGroup[groupKey] = matchedSaga
            }
        }

        return groupedBooks.entries
            .mapNotNull { (key, groupBooks) ->
                // Exclure une saga si elle ne contient que des items en WISHLIST (aucun livre possédé)
                if (groupBooks.isEmpty() && key in wishlistSagaKeys) {
                    return@mapNotNull null
                }
                val saga = resolvedSagaForGroup[key]
                val seriesName = saga?.name
                    ?: groupBooks.firstNotNullOfOrNull { it.seriesName?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    ?: return@mapNotNull null

                val sorted = groupBooks.sortedWith(
                    compareBy<Book> { it.seriesVolume ?: Double.MAX_VALUE }.thenBy { it.title }
                )
                val volumes = sorted.mapNotNull { it.seriesVolume }.distinct().sorted()
                val ownedInts = volumes.map { floor(it).toInt() }.filter { it >= 1 }.toSet()
                val maxInt = maxOf(ownedInts.maxOrNull() ?: 0, saga?.totalExpectedVolumes ?: 0)
                val missing = if (maxInt >= 1) {
                    (1..maxInt).filter { it !in ownedInts }
                } else {
                    emptyList()
                }
                val category = saga?.mediaType
                    ?: sorted.groupingBy { it.category }.eachCount().maxByOrNull { it.value }?.key
                    ?: BookCategory.BOOK
                val readCount = sorted.count { it.readingStatus == ReadingStatus.READ }
                val coverUrl = saga?.coverUrl ?: sorted.firstNotNullOfOrNull { it.localCoverPath ?: it.coverUrl }

                SeriesSummary(
                    seriesName = seriesName,
                    books = sorted,
                    ownedVolumes = volumes,
                    missingIntegerVolumes = missing,
                    highestVolume = volumes.maxOrNull(),
                    sagaId = saga?.id,
                    mediaType = category,
                    totalExpectedVolumes = saga?.totalExpectedVolumes,
                    description = saga?.description,
                    coverUrl = coverUrl,
                    readCount = readCount
                )
            }
            .sortedBy { it.seriesName.lowercase(Locale.FRENCH) }
    }

    const val UNASSIGNED_SHELF_LABEL = "Sans étagère"
    const val UNCLASSIFIED_GENRE_LABEL = "Non classé"

    /**
     * Regroupe les livres (physiques ET numériques) par étagère paramétrée (`location`).
     * Toutes les étagères paramétrées (par défaut + personnalisées) sont listées, y compris vides ;
     * les étagères contenant des livres apparaissent en premier, puis « Sans étagère » si nécessaire.
     */
    fun groupByShelf(books: List<Book>): List<Pair<String, List<Book>>> {
        val ownedBooks = books.filter { it.readingStatus != ReadingStatus.WISHLIST }
        val shelves = GenreShelfCatalog.availableShelves(ownedBooks.map { it.location })
        val booksByKey = ownedBooks
            .filter { !it.location.isNullOrBlank() }
            .groupBy { SagaNameNormalizer.normalizeKey(it.location!!.trim()) }
        val groups = shelves.map { shelf ->
            shelf to booksByKey[SagaNameNormalizer.normalizeKey(shelf)].orEmpty()
                .sortedBy { it.title.lowercase(Locale.FRENCH) }
        }
        val filled = groups.filter { it.second.isNotEmpty() }
        val empty = groups.filter { it.second.isEmpty() }
        val unassigned = ownedBooks.filter { it.location.isNullOrBlank() }
            .sortedBy { it.title.lowercase(Locale.FRENCH) }
        return buildList {
            addAll(filled)
            addAll(empty)
            if (unassigned.isNotEmpty()) add(UNASSIGNED_SHELF_LABEL to unassigned)
        }
    }
}
