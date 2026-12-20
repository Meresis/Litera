package com.litera.app.domain.util

import com.litera.app.domain.model.Book

data class BackupRestorePreview(
    val sourceLabel: String,
    val isReplaceMode: Boolean,
    val currentBookCount: Int,
    val incomingBookCount: Int,
    val addedCount: Int,
    val updatedCount: Int,
    val unchangedCount: Int,
    val removedCount: Int,
    val incomingSagaCount: Int,
    val sampleAddedTitles: List<String> = emptyList(),
    val sampleRemovedTitles: List<String> = emptyList(),
    val sourceSizeBytes: Long? = null,
    val sourceLastModifiedAt: Long? = null,
    val archiveExportedAt: Long? = null
) {
    val isEmptyArchive get() = incomingBookCount == 0 && incomingSagaCount == 0
}

object BackupDiffAnalyzer {

    fun computePreview(
        currentBooks: List<Book>,
        incomingBooks: List<Book>,
        incomingSagaCount: Int,
        sourceLabel: String,
        replaceExisting: Boolean
    ): BackupRestorePreview {
        val currentById = currentBooks.associateBy { it.id }
        val incomingById = incomingBooks.associateBy { it.id }

        val addedTitles = mutableListOf<String>()
        var addedCount = 0
        var updatedCount = 0
        var unchangedCount = 0

        for (incoming in incomingById.values) {
            val existing = currentById[incoming.id]
            if (existing == null) {
                addedCount++
                if (addedTitles.size < 5) {
                    addedTitles.add(incoming.title)
                }
            } else if (hasMeaningfulChanges(existing, incoming)) {
                updatedCount++
            } else {
                unchangedCount++
            }
        }

        val removedTitles = mutableListOf<String>()
        var removedCount = 0
        if (replaceExisting) {
            for (existing in currentById.values) {
                if (existing.id !in incomingById) {
                    removedCount++
                    if (removedTitles.size < 5) {
                        removedTitles.add(existing.title)
                    }
                }
            }
        }

        return BackupRestorePreview(
            sourceLabel = sourceLabel,
            isReplaceMode = replaceExisting,
            currentBookCount = currentBooks.size,
            incomingBookCount = incomingBooks.size,
            addedCount = addedCount,
            updatedCount = updatedCount,
            unchangedCount = unchangedCount,
            removedCount = removedCount,
            incomingSagaCount = incomingSagaCount,
            sampleAddedTitles = addedTitles,
            sampleRemovedTitles = removedTitles
        )
    }

    private fun hasMeaningfulChanges(current: Book, incoming: Book): Boolean {
        return current.title != incoming.title ||
            current.subtitle != incoming.subtitle ||
            current.authors != incoming.authors ||
            current.readingStatus != incoming.readingStatus ||
            current.rating != incoming.rating ||
            current.personalNotes != incoming.personalNotes ||
            current.location != incoming.location ||
            current.seriesName != incoming.seriesName ||
            current.seriesVolume != incoming.seriesVolume ||
            current.progressPercent != incoming.progressPercent ||
            current.genres != incoming.genres ||
            current.coverUrl != incoming.coverUrl ||
            current.publisherPrice != incoming.publisherPrice ||
            current.purchasePrice != incoming.purchasePrice
    }
}
