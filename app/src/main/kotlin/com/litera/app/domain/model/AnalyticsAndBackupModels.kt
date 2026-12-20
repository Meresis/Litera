package com.litera.app.domain.model

class InvalidBackupArchiveException(val reason: Reason, cause: Throwable? = null) :
    java.io.IOException(reason.name, cause) {
    enum class Reason { EMPTY_FILE, NOT_A_ZIP, MISSING_MANIFEST, CORRUPTED_JSON, OVERSIZED_ARCHIVE }
}

data class LibraryStats(
    val totalBooks: Int = 0,
    val physicalCount: Int = 0,
    val digitalCount: Int = 0,
    val readThisYearCount: Int = 0,
    val toReadCount: Int = 0,
    val readingCount: Int = 0,
    val readCount: Int = 0,
    val wishlistCount: Int = 0,
    val lentCount: Int = 0,
    val averageRating: Float = 0f,
    val totalPublisherValue: Double = 0.0,
    val totalPurchaseSpent: Double = 0.0,
    val totalSavings: Double = 0.0,
    val totalEstimatedResale: Double = 0.0,
    val genreDistribution: List<CategoryStat> = emptyList(),
    val formatDistribution: List<CategoryStat> = emptyList(),
    val sourceDistribution: List<CategoryStat> = emptyList(),
    val monthlyReadingPace: List<MonthlyReadStat> = emptyList(),
    val novelCount: Int = 0,
    val comicCount: Int = 0,
    val audiobookCount: Int = 0,
    val totalListeningMinutes: Int = 0,
    val mediaCategoryDistribution: List<CategoryStat> = emptyList(),
    val confirmedPurchaseCount: Int = 0,
    val estimatedPurchasePriceCount: Int = 0,
    val unknownPurchasePriceCount: Int = 0,
    val estimatedAdditionalSpend: Double = 0.0,
    val ratedCount: Int = 0
)

data class CategoryStat(
    val label: String,
    val count: Int
)

data class MonthlyReadStat(
    val monthLabel: String,
    val count: Int,
    val yearMonthIso: String? = null
)

enum class ResaleEstimateSourceKind {
    DIGITAL_NOT_RESALABLE,
    NO_LISTINGS,
    LISTING_MEDIAN,
    MARKET_DISCOUNT
}

data class ResaleEstimate(
    val minPrice: Double,
    val averagePrice: Double,
    val maxPrice: Double,
    val sourceDescription: String,
    val sampleCount: Int,
    val isResalable: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis(),
    val sourceKind: ResaleEstimateSourceKind = ResaleEstimateSourceKind.NO_LISTINGS,
    val conditionDiscountPercent: Int? = null
)

data class SeriesSummary(
    val seriesName: String,
    val books: List<Book>,
    val ownedVolumes: List<Double>,
    val missingIntegerVolumes: List<Int>,
    val highestVolume: Double?,
    val sagaId: Long? = null,
    val mediaType: BookCategory = BookCategory.BOOK,
    val totalExpectedVolumes: Int? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val readCount: Int = 0
)

data class MetadataSearchCandidate(
    val source: String,
    val isbn13: String? = null,
    val isbn10: String? = null,
    val asin: String? = null,
    val title: String,
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val publisher: String? = null,
    val publishedYear: Int? = null,
    val pageCount: Int? = null,
    val language: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val fallbackCoverUrls: List<String> = emptyList(),
    val bnfArk: String? = null,
    val genres: List<String> = emptyList(),
    val publisherPrice: Double? = null,
    val mediaType: MediaType? = null,
    val physicalFormat: PhysicalFormat? = null,
    val digitalFormat: DigitalFormat? = null,
    val platform: String? = null,
    val seriesName: String? = null,
    val seriesVolume: Double? = null,
    val bookCategory: BookCategory? = null,
    val illustrator: String? = null,
    val colorist: String? = null,
    val narrator: String? = null,
    val durationMinutes: Int? = null,
    val audioSource: String? = null,
    val seriesTotalVolumes: Int? = null
)

enum class BackupStatusCode {
    READY, RUNNING, LOCAL_ONLY, DRIVE_OK, DRIVE_CONFLICT_REMOTE, DRIVE_DROP_GUARD,
    DRIVE_PENDING_ERROR, DRIVE_PENDING_SESSION_EXPIRED, WORKER_ERROR
}

data class BackupStatusInfo(
    val isDriveConnected: Boolean = false,
    val connectedEmail: String? = null,
    val userDriveFolderId: String? = null,
    val lastLocalBackupAt: Long? = null,
    val lastDriveBackupAt: Long? = null,
    val lastStatusMessage: String = "",
    val isSyncing: Boolean = false,
    val isDriveSyncPending: Boolean = false,
    val driveConflictMessage: String? = null,
    val statusCode: BackupStatusCode? = null,
    val bookCount: Int = 0,
    val deletedCovers: Int = 0,
    val lastKnownCount: Int = 0,
    val errorDetail: String? = null
)

data class DriveBackupFileInfo(
    val id: String,
    val name: String,
    val modifiedTime: String? = null,
    val sizeBytes: Long = 0L,
    val isMaster: Boolean = false,
    val isLikelyEmpty: Boolean = false
)

data class VersionChangelogEntry(
    val version: String,
    val date: String,
    val changes: List<String>
)
