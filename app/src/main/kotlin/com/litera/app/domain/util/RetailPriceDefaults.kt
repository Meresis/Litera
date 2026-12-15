package com.litera.app.domain.util

import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import java.util.Locale

/**
 * Référentiel des prix neufs éditeur français par défaut selon le format et le type de média.
 */
object RetailPriceDefaults {

    private val mangaKeywords = listOf(
        "manga", "shonen", "seinen", "shojo", "josei", "webtoon",
        "kana", "pika", "ki-oon", "ki oon", "kurokawa", "akata", "glenat manga"
    )

    fun defaultRetailPrice(book: Book): Double = defaultRetailPrice(
        mediaType = book.mediaType,
        physicalFormat = book.physicalFormat,
        category = book.category,
        genres = book.genres,
        title = book.title,
        publisher = book.publisher
    )

    fun defaultRetailPrice(
        mediaType: MediaType,
        physicalFormat: PhysicalFormat?,
        category: BookCategory = BookCategory.BOOK,
        genres: List<String> = emptyList(),
        title: String = "",
        publisher: String? = null
    ): Double {
        if (mediaType == MediaType.DIGITAL) {
            return if (category == BookCategory.AUDIOBOOK) 14.95 else 9.99
        }
        return when (physicalFormat) {
            PhysicalFormat.POCHE -> 8.50
            PhysicalFormat.BROCHE -> 19.90
            PhysicalFormat.RELIE, PhysicalFormat.COLLECTOR -> 24.90
            PhysicalFormat.GRAND_FORMAT -> 21.90
            PhysicalFormat.BD_MANGA -> if (isManga(genres, title, publisher)) 7.20 else 14.50
            PhysicalFormat.AUTRE -> if (category == BookCategory.COMIC) {
                if (isManga(genres, title, publisher)) 7.20 else 14.50
            } else 19.90
            null -> when (category) {
                BookCategory.COMIC -> if (isManga(genres, title, publisher)) 7.20 else 14.50
                BookCategory.AUDIOBOOK -> 14.95
                BookCategory.BOOK -> 19.90
            }
        }
    }

    fun retailPriceBounds(
        mediaType: MediaType,
        physicalFormat: PhysicalFormat?,
        category: BookCategory = BookCategory.BOOK,
        genres: List<String> = emptyList(),
        title: String = "",
        publisher: String? = null
    ): ClosedFloatingPointRange<Double> {
        if (mediaType == MediaType.DIGITAL) {
            return if (category == BookCategory.AUDIOBOOK) 5.00..35.00 else 0.99..19.99
        }
        return when (physicalFormat) {
            PhysicalFormat.POCHE -> 4.00..13.50
            PhysicalFormat.BROCHE -> 12.00..28.00
            PhysicalFormat.RELIE -> 16.00..38.00
            PhysicalFormat.GRAND_FORMAT -> 15.00..32.00
            PhysicalFormat.BD_MANGA -> if (isManga(genres, title, publisher)) 4.50..15.00 else 8.00..30.00
            PhysicalFormat.COLLECTOR -> 15.00..150.00
            PhysicalFormat.AUTRE -> if (category == BookCategory.COMIC) {
                if (isManga(genres, title, publisher)) 4.50..15.00 else 8.00..30.00
            } else 5.00..45.00
            null -> when (category) {
                BookCategory.COMIC -> if (isManga(genres, title, publisher)) 4.50..15.00 else 8.00..30.00
                BookCategory.AUDIOBOOK -> 5.00..35.00
                BookCategory.BOOK -> 5.00..45.00
            }
        }
    }

    fun isCoherentRetailPrice(
        price: Double?,
        mediaType: MediaType,
        physicalFormat: PhysicalFormat?,
        category: BookCategory = BookCategory.BOOK,
        genres: List<String> = emptyList(),
        title: String = "",
        publisher: String? = null
    ): Boolean {
        if (price == null || price <= 0.0) return false
        return price in retailPriceBounds(mediaType, physicalFormat, category, genres, title, publisher)
    }

    fun validateOrDefaultRetailPrice(
        apiPrice: Double?,
        mediaType: MediaType,
        physicalFormat: PhysicalFormat?,
        category: BookCategory = BookCategory.BOOK,
        genres: List<String> = emptyList(),
        title: String = "",
        publisher: String? = null
    ): Pair<Double, Boolean> {
        if (apiPrice != null && isCoherentRetailPrice(apiPrice, mediaType, physicalFormat, category, genres, title, publisher)) {
            return apiPrice to false
        }
        return defaultRetailPrice(mediaType, physicalFormat, category, genres, title, publisher) to true
    }

    data class RetailPriceWarningInfo(
        val formatKey: String,
        val minPrice: Double,
        val maxPrice: Double,
        val refPrice: Double,
        val physicalFormat: PhysicalFormat? = null
    )

    fun retailPriceWarningInfo(
        price: Double?,
        mediaType: MediaType,
        physicalFormat: PhysicalFormat?,
        category: BookCategory = BookCategory.BOOK,
        genres: List<String> = emptyList(),
        title: String = "",
        publisher: String? = null
    ): RetailPriceWarningInfo? {
        if (price == null || price <= 0.0) return null
        val bounds = retailPriceBounds(mediaType, physicalFormat, category, genres, title, publisher)
        if (price in bounds) return null
        val formatKey = when {
            mediaType == MediaType.DIGITAL -> if (category == BookCategory.AUDIOBOOK) "AUDIOBOOK" else "KINDLE"
            physicalFormat != null -> physicalFormat.name
            category == BookCategory.COMIC -> "COMIC"
            else -> "BOOK"
        }
        val ref = defaultRetailPrice(mediaType, physicalFormat, category, genres, title, publisher)
        return RetailPriceWarningInfo(
            formatKey = formatKey,
            minPrice = bounds.start,
            maxPrice = bounds.endInclusive,
            refPrice = ref,
            physicalFormat = physicalFormat
        )
    }

    fun retailPriceWarning(
        price: Double?,
        mediaType: MediaType,
        physicalFormat: PhysicalFormat?,
        category: BookCategory = BookCategory.BOOK,
        genres: List<String> = emptyList(),
        title: String = "",
        publisher: String? = null
    ): String? {
        val info = retailPriceWarningInfo(price, mediaType, physicalFormat, category, genres, title, publisher)
            ?: return null
        val formatName = when {
            mediaType == MediaType.DIGITAL -> if (category == BookCategory.AUDIOBOOK) "Livre audio" else "Kindle"
            physicalFormat != null -> physicalFormat.label
            category == BookCategory.COMIC -> "BD / Manga"
            else -> "Roman"
        }
        return "Prix inhabituel pour le format $formatName (habituellement ${formatFr(info.minPrice)} – ${formatFr(info.maxPrice)}, réf. ${formatFr(info.refPrice)})"
    }

    fun formatEuroInput(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun formatFr(value: Double): String = String.format(Locale.FRANCE, "%.2f €", value)

    private fun isManga(genres: List<String>, title: String, publisher: String?): Boolean {
        val haystack = SagaNameNormalizer.normalizeKey(
            (genres + listOfNotNull(title, publisher)).joinToString(" ")
        )
        return mangaKeywords.any { kw -> haystack.contains(SagaNameNormalizer.normalizeKey(kw)) }
    }
}
