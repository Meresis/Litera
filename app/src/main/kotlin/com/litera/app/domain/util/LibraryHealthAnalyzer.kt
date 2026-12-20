package com.litera.app.domain.util

import com.litera.app.domain.model.Book
import com.litera.app.domain.model.ReadingStatus
import kotlin.math.roundToInt

enum class HealthIssueType {
    DUPLICATE_GROUP,
    MISSING_COVER,
    MISSING_SYNOPSIS,
    MISSING_GENRE,
    MISSING_ISBN_OR_ASIN,
    MISSING_PRICE
}

enum class DuplicateMatchReason {
    ISBN,
    ASIN,
    TITLE_AUTHOR
}

data class DuplicateBookGroup(
    val matchKey: String,
    val reason: String,
    val books: List<Book>,
    val reasonType: DuplicateMatchReason = DuplicateMatchReason.TITLE_AUTHOR
)

data class LibraryHealthReport(
    val totalOwnedBooks: Int = 0,
    val healthScorePercent: Int = 100,
    val duplicateGroups: List<DuplicateBookGroup> = emptyList(),
    val missingCovers: List<Book> = emptyList(),
    val missingSynopsis: List<Book> = emptyList(),
    val missingGenres: List<Book> = emptyList(),
    val missingIdentifiers: List<Book> = emptyList(),
    val missingPrices: List<Book> = emptyList(),
    val wishlistDuplicateGroups: List<DuplicateBookGroup> = emptyList()
) {
    val totalIssueItems: Int
        get() = duplicateGroups.sumOf { it.books.size } +
            wishlistDuplicateGroups.sumOf { it.books.size } +
            missingCovers.size +
            missingSynopsis.size +
            missingGenres.size +
            missingIdentifiers.size +
            missingPrices.size
}

object LibraryHealthAnalyzer {

    fun analyze(
        allBooks: List<Book>,
        ignoredDuplicateKeys: Set<String> = emptySet()
    ): LibraryHealthReport {
        val ownedBooks = allBooks.filter { it.readingStatus != ReadingStatus.WISHLIST }
        val wishlistGroups = if (ownedBooks.size == allBooks.size) emptyList() else detectDuplicateGroups(allBooks)
            .filter { group -> group.books.any { it.readingStatus == ReadingStatus.WISHLIST } }
            .map { it.copy(matchKey = "WL:" + it.matchKey) }
            .filterNot { it.matchKey in ignoredDuplicateKeys }
        if (ownedBooks.isEmpty()) return LibraryHealthReport(wishlistDuplicateGroups = wishlistGroups)

        val duplicateGroups = detectDuplicateGroups(ownedBooks)
            .filterNot { it.matchKey in ignoredDuplicateKeys }
        val duplicateBookIds = duplicateGroups.flatMap { group -> group.books.map { it.id } }.toSet()

        val missingCovers = ownedBooks.filter {
            it.localCoverPath.isNullOrBlank() && it.coverUrl.isNullOrBlank()
        }
        val missingSynopsis = ownedBooks.filter { it.description.isNullOrBlank() }
        val missingGenres = ownedBooks.filter { it.genres.isEmpty() }
        val missingIdentifiers = ownedBooks.filter {
            it.isbn13.isNullOrBlank() && it.isbn10.isNullOrBlank() && it.asin.isNullOrBlank()
        }
        val missingPrices = ownedBooks.filter {
            it.publisherPrice == null && it.purchasePrice == null
        }

        var earnedCriteria = 0
        for (book in ownedBooks) {
            if (!book.localCoverPath.isNullOrBlank() || !book.coverUrl.isNullOrBlank()) earnedCriteria++
            if (!book.description.isNullOrBlank()) earnedCriteria++
            if (book.genres.isNotEmpty()) earnedCriteria++
            if (!book.isbn13.isNullOrBlank() || !book.isbn10.isNullOrBlank() || !book.asin.isNullOrBlank()) {
                earnedCriteria++
            }
            if (book.id !in duplicateBookIds) earnedCriteria++
        }
        val score = ((earnedCriteria * 100.0) / (ownedBooks.size * 5.0)).roundToInt().coerceIn(0, 100)

        return LibraryHealthReport(
            totalOwnedBooks = ownedBooks.size,
            healthScorePercent = score,
            duplicateGroups = duplicateGroups,
            wishlistDuplicateGroups = wishlistGroups,
            missingCovers = missingCovers,
            missingSynopsis = missingSynopsis,
            missingGenres = missingGenres,
            missingIdentifiers = missingIdentifiers,
            missingPrices = missingPrices
        )
    }

    private fun detectDuplicateGroups(books: List<Book>): List<DuplicateBookGroup> {
        val n = books.size
        if (n < 2) return emptyList()

        val parent = IntArray(n) { it }
        val edgeReason = arrayOfNulls<Pair<DuplicateMatchReason, String>>(n)

        fun find(x: Int): Int {
            var cur = x
            while (parent[cur] != cur) {
                parent[cur] = parent[parent[cur]]
                cur = parent[cur]
            }
            return cur
        }

        fun union(a: Int, b: Int, reasonType: DuplicateMatchReason, matchKey: String) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) {
                parent[rb] = ra
                if (edgeReason[ra] == null) {
                    edgeReason[ra] = reasonType to matchKey
                }
            }
        }

        val byIsbn13 = mutableMapOf<String, Int>()
        val byAsin = mutableMapOf<String, Int>()
        val byTitleAuthor = mutableMapOf<String, Int>()

        books.forEachIndexed { idx, book ->
            val isbn13 = book.isbn13?.filter { it.isDigit() }?.takeIf { it.length == 13 }
            if (isbn13 != null) {
                val prev = byIsbn13.putIfAbsent(isbn13, idx)
                if (prev != null) union(prev, idx, DuplicateMatchReason.ISBN, "ISBN:$isbn13")
            }

            val asin = book.asin?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            if (asin != null) {
                val prev = byAsin.putIfAbsent(asin, idx)
                if (prev != null) union(prev, idx, DuplicateMatchReason.ASIN, "ASIN:$asin")
            }

            val titleKey = SagaNameNormalizer.normalizeKey(book.title)
            val authorKey = SagaNameNormalizer.normalizeKey(book.authors.firstOrNull().orEmpty())
            if (titleKey.isNotEmpty()) {
                val compositeKey = "$titleKey|$authorKey"
                val prev = byTitleAuthor.putIfAbsent(compositeKey, idx)
                if (prev != null) {
                    union(prev, idx, DuplicateMatchReason.TITLE_AUTHOR, "TA:$compositeKey")
                }
            }
        }

        val components = linkedMapOf<Int, MutableList<Int>>()
        for (i in 0 until n) {
            components.getOrPut(find(i)) { mutableListOf() }.add(i)
        }

        return components.entries
            .filter { it.value.size >= 2 }
            .map { (root, indices) ->
                val (reasonType, key) = edgeReason[root]
                    ?: (DuplicateMatchReason.TITLE_AUTHOR to "DUP:$root")
                val reasonLabel = when (reasonType) {
                    DuplicateMatchReason.ISBN -> "ISBN"
                    DuplicateMatchReason.ASIN -> "ASIN"
                    DuplicateMatchReason.TITLE_AUTHOR -> "Titre & Auteur"
                }
                DuplicateBookGroup(
                    matchKey = key,
                    reason = reasonLabel,
                    books = indices.map { books[it] }.sortedBy { it.dateAdded },
                    reasonType = reasonType
                )
            }
    }
}
