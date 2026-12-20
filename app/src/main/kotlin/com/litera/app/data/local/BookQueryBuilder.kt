package com.litera.app.data.local

import com.litera.app.domain.util.SearchTextNormalizer
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort

object BookQueryBuilder {

    fun build(filter: BookFilter, sort: BookSort): SupportSQLiteQuery = query(filter, sort)

    fun buildCount(filter: BookFilter): SupportSQLiteQuery = query(filter, null)

    private fun query(filter: BookFilter, sort: BookSort?): SupportSQLiteQuery {
        val args = mutableListOf<Any>()
        val sb = StringBuilder(if (sort == null) "SELECT COUNT(*) FROM books " else "SELECT books.* FROM books ")

        val ftsMatch = buildFtsQuery(filter.query)
        if (ftsMatch != null) {
            sb.append(
                "JOIN books_fts ON books.rowid = books_fts.docid " +
                    "WHERE books_fts MATCH ? "
            )
            args.add(ftsMatch)
        } else {
            sb.append("WHERE 1=1 ")
        }

        filter.bookCategory?.let {
            sb.append("AND books.bookCategory = ? ")
            args.add(it.name)
        }
        filter.mediaType?.let {
            sb.append("AND books.mediaType = ? ")
            args.add(it.name)
        }
        filter.physicalFormat?.let {
            sb.append("AND books.mediaType = 'PHYSICAL' AND books.physicalFormat = ? ")
            args.add(it.name)
        }
        filter.digitalFormat?.let {
            sb.append("AND books.mediaType = 'DIGITAL' AND books.digitalFormat = ? ")
            args.add(it.name)
        }
        filter.genre?.takeIf { it.isNotBlank() }?.let { genre ->
            sb.append("AND books.genresJson LIKE ? ")
            args.add("%\"$genre\"%")
        }
        filter.publishedYear?.let { year ->
            sb.append("AND books.publishedYear = ? ")
            args.add(year)
        }
        filter.minRating?.let { minRating ->
            sb.append("AND books.rating >= ? ")
            args.add(minRating)
        }
        if (filter.excludeWishlistByDefault) {
            sb.append("AND books.readingStatus != 'WISHLIST' ")
        }
        filter.readingStatus?.let { status ->
            sb.append("AND books.readingStatus = ? ")
            args.add(status.name)
        }
        if (filter.isLentOnly) {
            sb.append("AND books.isLent = 1 ")
        }
        filter.seriesName?.takeIf { it.isNotBlank() }?.let { series ->
            sb.append("AND books.seriesName = ? ")
            args.add(series)
        }
        filter.location?.takeIf { it.isNotBlank() }?.let { loc ->
            sb.append("AND books.location = ? ")
            args.add(loc)
        }

        val orderClause = when (sort) {
            null -> ""
            BookSort.DATE_ADDED_DESC -> "ORDER BY books.dateAdded DESC, books.id ASC"
            BookSort.TITLE_ASC -> "ORDER BY books.title COLLATE NOCASE ASC, books.id ASC"
            BookSort.AUTHOR_ASC -> "ORDER BY books.authorsJson COLLATE NOCASE ASC, books.title COLLATE NOCASE ASC, books.id ASC"
            BookSort.YEAR_DESC -> "ORDER BY COALESCE(books.publishedYear, 0) DESC, books.title COLLATE NOCASE ASC, books.id ASC"
            BookSort.RATING_DESC -> "ORDER BY books.rating DESC, books.dateAdded DESC, books.id ASC"
            BookSort.PURCHASE_PRICE_DESC -> "ORDER BY COALESCE(books.purchasePrice, 0.0) DESC, books.id ASC"
            BookSort.RESALE_VALUE_DESC -> "ORDER BY COALESCE(books.estimatedResalePrice, 0.0) DESC, books.id ASC"
        }
        sb.append(orderClause)

        return SimpleSQLiteQuery(sb.toString(), args.toTypedArray())
    }

    internal fun buildFtsQuery(rawQuery: String): String? {
        val tokens = rawQuery.trim()
            .split(Regex("\\s+"))
            .flatMap { SearchTextNormalizer.normalizeToken(it).split(' ') }
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }
}
