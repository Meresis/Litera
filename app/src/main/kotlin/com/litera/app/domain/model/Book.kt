package com.litera.app.domain.model

import com.litera.app.domain.util.SagaNameNormalizer
import java.util.UUID
import kotlin.math.roundToInt

enum class MediaType(val label: String) {
    PHYSICAL("Physique"),
    DIGITAL("Numérique")
}

enum class BookCategory(val label: String, val shortLabel: String) {
    BOOK("Roman / Livre", "Romans"),
    COMIC("BD / Comics / Manga", "BD"),
    AUDIOBOOK("Livre audio", "Audio")
}

data class Saga(
    val id: Long = 0L,
    val name: String,
    val mediaType: BookCategory = BookCategory.BOOK,
    val totalExpectedVolumes: Int? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

enum class PhysicalFormat(val label: String) {
    POCHE("Poche"),
    BROCHE("Broché"),
    RELIE("Relié"),
    GRAND_FORMAT("Grand format"),
    BD_MANGA("BD / Manga"),
    COLLECTOR("Collector"),
    AUTRE("Autre")
}

enum class BookCondition(val label: String) {
    NEW("Neuf"),
    VERY_GOOD("Très bon"),
    GOOD("Bon"),
    FAIR("Correct")
}

enum class DigitalFormat(val label: String) {
    EPUB("EPUB"),
    KINDLE_AZW("Kindle"),
    PDF("PDF"),
    AUDIOBOOK("Livre audio"),
    AUTRE("Autre")
}

enum class ReadingStatus(val label: String) {
    TO_READ("À lire (PAL)"),
    READING("En cours"),
    READ("Lu"),
    ABANDONED("Abandonné"),
    WISHLIST("Wishlist")
}

enum class PurchasePriceSource { CONFIRMED, ESTIMATED, UNKNOWN }

enum class PurchaseType(val label: String) {
    NEW("Neuf"),
    USED("Occasion"),
    GIFT("Cadeau"),
    BORROWED("Emprunté")
}

data class Book(
    val id: String = UUID.randomUUID().toString(),
    val isbn13: String? = null,
    val isbn10: String? = null,
    val asin: String? = null,
    val title: String = "",
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val publishedYear: Int? = null,
    val pageCount: Int? = null,
    val language: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val localCoverPath: String? = null,
    val genres: List<String> = emptyList(),
    val seriesName: String? = null,
    val seriesVolume: Double? = null,
    val customTags: List<String> = emptyList(),
    val mediaType: MediaType = MediaType.PHYSICAL,
    val physicalFormat: PhysicalFormat? = PhysicalFormat.BROCHE,
    val condition: BookCondition? = BookCondition.VERY_GOOD,
    val location: String? = null,
    val digitalFormat: DigitalFormat? = null,
    val platform: String? = null,
    val readingStatus: ReadingStatus = ReadingStatus.TO_READ,
    val rating: Float = 0f,
    val personalNotes: String? = null,
    val dateAdded: Long = System.currentTimeMillis(),
    val dateStarted: Long? = null,
    val dateFinished: Long? = null,
    val publisherPrice: Double? = null,
    val purchasePrice: Double? = null,
    val purchaseType: PurchaseType = PurchaseType.NEW,
    val estimatedResalePrice: Double? = null,
    val resalePriceLastUpdated: Long? = null,
    val isLent: Boolean = false,
    val lentTo: String? = null,
    val lentDate: Long? = null,
    val palPriority: Int = 0,
    val category: BookCategory = BookCategory.BOOK,
    val illustrator: String? = null,
    val colorist: String? = null,
    val narrator: String? = null,
    val durationMinutes: Int? = null,
    val audioSource: String? = null,
    val sagaId: Long? = null,
    val metadataLocked: Boolean = false,
    val absItemId: String? = null,
    val progressPercent: Float? = null,
    val lastAbsSyncAt: Long? = null,
    val kindleSource: String? = null,
    val kindleContentId: String? = null,
    val purchasePriceSource: PurchasePriceSource? = null
) {
    val primaryIsbn: String?
        get() = isbn13?.takeIf { it.isNotBlank() } ?: isbn10?.takeIf { it.isNotBlank() }

    val primaryIdentifier: String?
        get() = primaryIsbn ?: asin?.takeIf { it.isNotBlank() }

    val isMetadataProtected: Boolean
        get() = metadataLocked || primaryIsbn.isNullOrBlank()

    val formattedDuration: String?
        get() = SagaNameNormalizer.formatDurationMinutes(durationMinutes)

    val isAudiobookshelfSource: Boolean
        get() = audioSource.equals("Audiobookshelf", ignoreCase = true) || !absItemId.isNullOrBlank()

    val clampedProgressPercent: Float?
        get() = progressPercent?.coerceIn(0f, 100f)

    fun formattedRemainingDuration(): String? {
        val total = durationMinutes?.takeIf { it > 0 } ?: return null
        val pct = clampedProgressPercent ?: return null
        val remaining = ((total * (100f - pct)) / 100f).roundToInt().coerceAtLeast(0)
        return SagaNameNormalizer.formatDurationMinutes(remaining)
    }

    fun formattedProgressSummary(): String? {
        val pct = clampedProgressPercent ?: return null
        val pctInt = pct.roundToInt()
        val remaining = formattedRemainingDuration()
        return if (!remaining.isNullOrBlank()) "$pctInt % • $remaining restantes" else "$pctInt %"
    }

    val displayFormat: String
        get() = when {
            category == BookCategory.AUDIOBOOK -> audioSource?.takeIf { it.isNotBlank() } ?: DigitalFormat.AUDIOBOOK.label
            category == BookCategory.COMIC && mediaType == MediaType.PHYSICAL ->
                physicalFormat?.label ?: PhysicalFormat.BD_MANGA.label
            mediaType == MediaType.PHYSICAL -> physicalFormat?.label ?: PhysicalFormat.BROCHE.label
            else -> digitalFormat?.label ?: DigitalFormat.EPUB.label
        }
}
