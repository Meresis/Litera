package com.litera.app.data.remote.audiobookshelf

data class AbsMediaProgress(
    val libraryItemId: String,
    val progress: Double = 0.0,
    val isFinished: Boolean = false,
    val finishedAt: Long? = null,
    val lastUpdate: Long? = null
)

data class AbsMeResponse(
    val username: String,
    val mediaProgress: List<AbsMediaProgress> = emptyList()
)

data class AbsSeriesEntry(
    val name: String,
    val sequence: Double? = null
)

data class AbsLibraryItem(
    val id: String,
    val libraryId: String? = null,
    val title: String,
    val subtitle: String? = null,
    val authors: List<String> = emptyList(),
    val narrators: List<String> = emptyList(),
    val description: String? = null,
    val publisher: String? = null,
    val publishedYear: Int? = null,
    val durationSeconds: Double? = null,
    val asin: String? = null,
    val isbn: String? = null,
    val genres: List<String> = emptyList(),
    val series: List<AbsSeriesEntry> = emptyList(),
    val hasCover: Boolean = false
)

enum class AbsSkipReason { MISSING_ID, MISSING_MEDIA_METADATA, MISSING_TITLE }

data class AbsSkippedItem(val rawId: String?, val reason: AbsSkipReason)

data class AbsLibraryItemsPage(
    val results: List<AbsLibraryItem> = emptyList(),
    val total: Int = 0,
    val limit: Int = 100,
    val page: Int = 0,
    val rawResultsCount: Int = results.size,
    val skippedItems: List<AbsSkippedItem> = emptyList()
)
