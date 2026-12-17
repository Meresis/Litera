package com.litera.app.domain.util

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.SavedLibraryFilter
import com.litera.app.domain.model.hasActiveCriteria
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Passe3FeaturesTest {

    private fun book(
        id: String,
        title: String = "Titre $id",
        authors: List<String> = listOf("Auteur Test"),
        isbn13: String? = null,
        asin: String? = null,
        coverUrl: String? = "https://covers.example.com/$id.jpg",
        description: String? = "Synopsis complet",
        genres: List<String> = listOf("Fantastique"),
        publisherPrice: Double? = 18.0,
        status: ReadingStatus = ReadingStatus.TO_READ
    ): Book = Book(
        id = id,
        title = title,
        authors = authors,
        isbn13 = isbn13,
        asin = asin,
        coverUrl = coverUrl,
        description = description,
        genres = genres,
        publisherPrice = publisherPrice,
        mediaType = MediaType.PHYSICAL,
        category = BookCategory.BOOK,
        readingStatus = status,
        purchaseType = PurchaseType.NEW
    )

    @Test
    fun `health analyzer returns 100 on empty library and ignores wishlist`() {
        val emptyReport = LibraryHealthAnalyzer.analyze(emptyList())
        assertEquals(0, emptyReport.totalOwnedBooks)
        assertEquals(100, emptyReport.healthScorePercent)

        val wishlistIncomplete = book(
            id = "wish-1",
            isbn13 = null,
            coverUrl = null,
            description = null,
            genres = emptyList(),
            publisherPrice = null,
            status = ReadingStatus.WISHLIST
        )
        val wishlistOnly = LibraryHealthAnalyzer.analyze(listOf(wishlistIncomplete))
        assertEquals(0, wishlistOnly.totalOwnedBooks)
        assertEquals(100, wishlistOnly.healthScorePercent)
        assertTrue(wishlistOnly.missingCovers.isEmpty())
    }

    @Test
    fun `health analyzer detects isbn asin title-author duplicates and incomplete metadata`() {
        val books = listOf(
            book("1", title = "Dune", authors = listOf("Frank Herbert"), isbn13 = "9782266320481"),
            book("2", title = "Dune Collector", authors = listOf("Frank Herbert"), isbn13 = "9782266320481"),
            book("3", title = "Fondation", authors = listOf("Isaac Asimov"), asin = "B001FONDATION"),
            book("4", title = "Fondation Edition Audio", authors = listOf("Isaac Asimov"), asin = "b001fondation"),
            book("5", title = "L'Été Meurtrier", authors = listOf("Sébastien Japrisot"), isbn13 = null),
            book(
                id = "6",
                title = "L'ete Meurtrier",
                authors = listOf("Sebastien Japrisot"),
                isbn13 = null,
                coverUrl = null,
                description = null,
                genres = emptyList(),
                publisherPrice = null
            )
        )

        val report = LibraryHealthAnalyzer.analyze(books)
        assertEquals(6, report.totalOwnedBooks)
        assertEquals(3, report.duplicateGroups.size)
        val reasons = report.duplicateGroups.map { it.reasonType }.toSet()
        assertTrue(reasons.contains(DuplicateMatchReason.ISBN))
        assertTrue(reasons.contains(DuplicateMatchReason.ASIN))
        assertTrue(reasons.contains(DuplicateMatchReason.TITLE_AUTHOR))

        assertEquals(listOf("6"), report.missingCovers.map { it.id })
        assertEquals(listOf("6"), report.missingSynopsis.map { it.id })
        assertEquals(listOf("6"), report.missingGenres.map { it.id })
        assertEquals(listOf("5", "6"), report.missingIdentifiers.map { it.id })
        assertEquals(listOf("6"), report.missingPrices.map { it.id })
        assertTrue(report.healthScorePercent in 1..99)
    }

    @Test
    fun `backup diff analyzer computes accurate counts for replace and merge modes`() {
        val current = listOf(
            book("1", title = "Dune", status = ReadingStatus.READING),
            book("2", title = "Solaris", status = ReadingStatus.READ),
            book("3", title = "Obsolète Local", status = ReadingStatus.TO_READ)
        )
        val incoming = listOf(
            book("1", title = "Dune", status = ReadingStatus.READ), // modified status
            book("2", title = "Solaris", status = ReadingStatus.READ), // unchanged
            book("4", title = "Hypérion", status = ReadingStatus.TO_READ), // added
            book("5", title = "Endymion", status = ReadingStatus.TO_READ)  // added
        )

        val replacePreview = BackupDiffAnalyzer.computePreview(
            currentBooks = current,
            incomingBooks = incoming,
            incomingSagaCount = 2,
            sourceLabel = "litera_library.json",
            replaceExisting = true
        )
        assertEquals(3, replacePreview.currentBookCount)
        assertEquals(4, replacePreview.incomingBookCount)
        assertEquals(2, replacePreview.addedCount)
        assertEquals(1, replacePreview.updatedCount)
        assertEquals(1, replacePreview.unchangedCount)
        assertEquals(1, replacePreview.removedCount)
        assertEquals(2, replacePreview.incomingSagaCount)
        assertEquals(listOf("Hypérion", "Endymion"), replacePreview.sampleAddedTitles)
        assertEquals(listOf("Obsolète Local"), replacePreview.sampleRemovedTitles)

        val mergePreview = BackupDiffAnalyzer.computePreview(
            currentBooks = current,
            incomingBooks = incoming,
            incomingSagaCount = 1,
            sourceLabel = "archive.zip",
            replaceExisting = false
        )
        assertEquals(2, mergePreview.addedCount)
        assertEquals(1, mergePreview.updatedCount)
        assertEquals(1, mergePreview.unchangedCount)
        assertEquals(0, mergePreview.removedCount)
        assertTrue(mergePreview.sampleRemovedTitles.isEmpty())
    }

    @Test
    fun `saved library filter roundtrips through gson cleanly`() {
        assertFalse(BookFilter().hasActiveCriteria())
        assertTrue(BookFilter(query = "Asimov").hasActiveCriteria())
        assertTrue(BookFilter(genre = "Science-Fiction").hasActiveCriteria())

        val items = listOf(
            SavedLibraryFilter(
                id = "v1",
                name = "SF Non lus",
                filter = BookFilter(
                    bookCategory = BookCategory.BOOK,
                    genre = "Science-Fiction",
                    readingStatus = ReadingStatus.TO_READ
                ),
                sort = BookSort.RATING_DESC
            )
        )
        val gson = Gson()
        val type = object : TypeToken<List<SavedLibraryFilter>>() {}.type
        val json = gson.toJson(items)
        val decoded: List<SavedLibraryFilter> = gson.fromJson(json, type)
        assertEquals(items, decoded)
    }
}
