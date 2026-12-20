package com.litera.app.domain.model

data class AudiobookshelfLibrary(
    val id: String,
    val name: String,
    val mediaType: String = "book"
)

data class AudiobookshelfConfig(
    val serverUrl: String = "",
    val hasApiKey: Boolean = false,
    val autoSyncOnLaunch: Boolean = true,
    val selectedLibraryIds: Set<String> = emptySet(),
    val availableLibraries: List<AudiobookshelfLibrary> = emptyList(),
    val connectedUsername: String? = null,
    val lastSyncAt: Long? = null,
    val lastSyncSummary: String? = null,
    val lastSyncCounts: AbsSyncCounts? = null
)

data class AudiobookshelfConnectionResult(
    val username: String,
    val libraries: List<AudiobookshelfLibrary>
)

data class AudiobookshelfSyncResult(
    val totalSynced: Int,
    val addedCount: Int,
    val updatedCount: Int,
    val coversDownloaded: Int,
    val syncedAt: Long,
    val summaryText: String,
    val receivedCount: Int = totalSynced,
    val skippedCount: Int = 0,
    val skippedMissingTitleCount: Int = 0,
    val skippedMalformedCount: Int = 0
)

data class AudiobookshelfSyncState(
    val isSyncing: Boolean = false,
    val progressMessage: String? = null,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0,
    val lastError: String? = null
)

data class AbsSyncCounts(
    val received: Int,
    val synced: Int,
    val added: Int,
    val updated: Int,
    val skipped: Int,
    val missingTitle: Int
)
