package com.litera.app.domain.util

import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudiobookCategoryAndShelfTabTest {

    @Test
    fun `digital book with audiobook format is classified in Audio category`() {
        val book = Book(
            id = "a1",
            title = "Livre audio",
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.AUDIOBOOK,
            category = BookCategory.BOOK
        )
        assertEquals(BookCategory.AUDIOBOOK, AudiobookCategoryNormalizer.normalize(book).category)
    }

    @Test
    fun `audiobook category forces digital audiobook format`() {
        val book = Book(
            id = "a2",
            title = "Audio mal format\u00e9",
            mediaType = MediaType.PHYSICAL,
            physicalFormat = PhysicalFormat.BROCHE,
            category = BookCategory.AUDIOBOOK
        )
        val normalized = AudiobookCategoryNormalizer.normalize(book)
        assertEquals(MediaType.DIGITAL, normalized.mediaType)
        assertEquals(DigitalFormat.AUDIOBOOK, normalized.digitalFormat)
        assertNull(normalized.physicalFormat)
    }

    @Test
    fun `kindle novel stays in novels category`() {
        val book = Book(
            id = "k1",
            title = "Roman Kindle",
            mediaType = MediaType.DIGITAL,
            digitalFormat = DigitalFormat.KINDLE_AZW,
            category = BookCategory.BOOK
        )
        assertEquals(BookCategory.BOOK, AudiobookCategoryNormalizer.normalize(book).category)
    }

    @Test
    fun `groupByShelf lists configured shelves with physical and digital books, filled first`() {
        val books = listOf(
            Book(id = "p1", title = "Papier", mediaType = MediaType.PHYSICAL, location = "Romance"),
            Book(id = "d1", title = "Kindle", mediaType = MediaType.DIGITAL, location = "romance"),
            Book(id = "n1", title = "Sans place", mediaType = MediaType.PHYSICAL, location = null)
        )
        val groups = LibraryAnalytics.groupByShelf(books)
        assertEquals("Romance", groups.first().first)
        assertEquals(setOf("p1", "d1"), groups.first().second.map { it.id }.toSet())
        assertTrue(groups.any { it.first == GenreShelfCatalog.SHELF_DIVERS && it.second.isEmpty() })
        assertEquals(LibraryAnalytics.UNASSIGNED_SHELF_LABEL, groups.last().first)
        assertEquals(listOf("n1"), groups.last().second.map { it.id })
    }
}
