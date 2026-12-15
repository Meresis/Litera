package com.litera.app.domain.util

import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MetadataSearchCandidate

object TitleRelevanceScorer {

    fun rankByQueryRelevance(
        candidates: List<MetadataSearchCandidate>,
        query: String,
        preferredCategory: BookCategory? = null
    ): List<MetadataSearchCandidate> {
        val normQuery = SagaNameNormalizer.normalizeKey(query)
        if (normQuery.isBlank() || candidates.size <= 1) return candidates
        val queryTokens = normQuery.split(" ").filter { it.length >= 2 }

        return candidates.sortedWith(
            compareByDescending<MetadataSearchCandidate> { candidate ->
                scoreCandidate(candidate, normQuery, queryTokens, preferredCategory)
            }.thenByDescending { !it.coverUrl.isNullOrBlank() }
        )
    }

    internal fun scoreCandidate(
        candidate: MetadataSearchCandidate,
        normQuery: String,
        queryTokens: List<String>,
        preferredCategory: BookCategory?
    ): Int {
        val normTitle = SagaNameNormalizer.normalizeKey(candidate.title)
        val normSeries = SagaNameNormalizer.normalizeKey(candidate.seriesName.orEmpty())
        val normAuthors = candidate.authors.joinToString(" ") { SagaNameNormalizer.normalizeKey(it) }
        val haystack = "$normTitle $normSeries $normAuthors".trim()

        var score = when {
            normTitle == normQuery -> 100
            normTitle.startsWith(normQuery) -> 75
            normTitle.contains(normQuery) -> 55
            normSeries == normQuery -> 50
            else -> 0
        }

        if (queryTokens.isNotEmpty()) {
            val matchedCount = queryTokens.count { token ->
                haystack.contains(token)
            }
            score += (matchedCount * 40) / queryTokens.size
        }

        if (preferredCategory != null && candidate.bookCategory == preferredCategory) {
            score += 35
        }
        if (!candidate.coverUrl.isNullOrBlank()) score += 10
        if (!candidate.description.isNullOrBlank()) score += 5
        return score
    }
}
