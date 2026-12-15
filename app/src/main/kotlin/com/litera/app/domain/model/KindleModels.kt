package com.litera.app.domain.model

enum class KindleSource(val storageValue: String, val badgeLabel: String) {
    KINDLE_STORE("kindle_store", "Store"),
    KINDLE_PDOC("kindle_pdoc", "Cloud");

    companion object {
        fun fromRaw(raw: String?): KindleSource {
            val norm = raw?.trim()?.lowercase() ?: return KINDLE_STORE
            return when {
                norm == "kindle_pdoc" ||
                    norm == "pdoc" ||
                    norm == "kindlepdoc" ||
                    norm == "personal_document" ||
                    norm == "personal_doc" ||
                    norm == "cloud" -> KINDLE_PDOC
                else -> KINDLE_STORE
            }
        }
    }
}

data class KindleSyncConfig(
    val lastSyncAt: Long? = null,
    val lastBookCount: Int = 0,
    val lastSyncSummary: String? = null,
    val syncStoreBooks: Boolean = true,
    val syncPersonalDocs: Boolean = true
)

data class KindleScrapedBook(
    val asin: String? = null,
    val title: String,
    val authors: List<String> = emptyList(),
    val coverUrl: String? = null,
    val isRead: Boolean = false,
    val progressPercent: Float? = null,
    val contentId: String? = null,
    val source: KindleSource = KindleSource.KINDLE_STORE
)

data class KindleReviewItem(
    val key: String,
    val book: KindleScrapedBook,
    val isExcluded: Boolean = false,
    val existsInLibrary: Boolean = false
)

data class KindleSyncResult(
    val totalExtracted: Int,
    val addedCount: Int,
    val updatedCount: Int,
    val excludedCount: Int = 0,
    val removedCount: Int = 0,
    val syncedAt: Long,
    val summaryText: String
)
