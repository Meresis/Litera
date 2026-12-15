package com.litera.app.domain.util

import com.litera.app.data.local.BookQueryBuilder
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookFilter
import com.litera.app.domain.model.BookSort
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.ReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaCategoryFilterAndStatsTest {

    @Test
    fun `BookQueryBuilder filters cleanly by BookCategory or returns all when null`() {
        val allQuery = BookQueryBuilder.build(BookFilter(bookCategory = null), BookSort.DATE_ADDED_DESC)
        assertFalse(allQuery.sql.contains("books.bookCategory = ?"))

        val comicQuery = BookQueryBuilder.build(
            BookFilter(bookCategory = BookCategory.COMIC, readingStatus = ReadingStatus.READ, query = "Blacksad"),
            BookSort.TITLE_ASC
        )
        assertTrue(comicQuery.sql.contains("books.bookCategory = ?"))
        assertTrue(comicQuery.sql.contains("books.readingStatus = ?"))
        assertTrue(comicQuery.sql.contains("books_fts MATCH ?"))

        val audioQuery = BookQueryBuilder.build(
            BookFilter(bookCategory = BookCategory.AUDIOBOOK),
            BookSort.DATE_ADDED_DESC
        )
        assertTrue(audioQuery.sql.contains("books.bookCategory = ?"))
    }

    @Test
    fun `LibraryAnalytics computes media category breakdown and total listening time`() {
        val books = listOf(
            Book(id = "1", title = "Roman A", category = BookCategory.BOOK, readingStatus = ReadingStatus.READ),
            Book(id = "2", title = "BD B", category = BookCategory.COMIC, readingStatus = ReadingStatus.TO_READ),
            Book(
                id = "3",
                title = "Audio C",
                category = BookCategory.AUDIOBOOK,
                mediaType = MediaType.DIGITAL,
                durationMinutes = 420,
                readingStatus = ReadingStatus.READING
            ),
            Book(
                id = "4",
                title = "Audio D",
                category = BookCategory.AUDIOBOOK,
                mediaType = MediaType.DIGITAL,
                durationMinutes = 185,
                readingStatus = ReadingStatus.READ
            ),
            Book(
                id = "5",
                title = "Wishlist Audio E",
                category = BookCategory.AUDIOBOOK,
                mediaType = MediaType.DIGITAL,
                durationMinutes = 300,
                readingStatus = ReadingStatus.WISHLIST
            )
        )

        val stats = LibraryAnalytics.computeStats(books)
        assertEquals(4, stats.totalBooks)
        assertEquals(1, stats.novelCount)
        assertEquals(1, stats.comicCount)
        assertEquals(2, stats.audiobookCount)
        assertEquals(605, stats.totalListeningMinutes)
        assertEquals("10h 05min", SagaNameNormalizer.formatDurationMinutes(stats.totalListeningMinutes))
        assertEquals(3, stats.mediaCategoryDistribution.size)
    }
}
