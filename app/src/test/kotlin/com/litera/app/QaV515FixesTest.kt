package com.litera.app

import com.litera.app.domain.model.Book
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.util.GenreShelfCatalog
import com.litera.app.domain.util.LibraryHealthAnalyzer
import com.litera.app.domain.util.TitleSubtitleNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QaV515FixesTest {

    @Test
    fun genreCatalog_excludesGenericBookAndNovelTokens() {
        assertNull(GenreShelfCatalog.sanitizeGenre("Livres"))
        assertNull(GenreShelfCatalog.sanitizeGenre("livre"))
        assertNull(GenreShelfCatalog.sanitizeGenre("Books"))
        assertNull(GenreShelfCatalog.sanitizeGenre("book"))
        assertNull(GenreShelfCatalog.sanitizeGenre("Roman"))
        assertNull(GenreShelfCatalog.sanitizeGenre("Romans"))
        assertEquals(
            listOf("Thriller / Policier"),
            GenreShelfCatalog.normalizeGenreList(listOf("Livres", "Roman", "Thriller"))
        )
    }

    @Test
    fun genreCatalog_keepsFrenchConnectorsLowercaseInCustomGenre() {
        assertEquals(
            "Recueil de Nouvelles pour Adultes",
            GenreShelfCatalog.sanitizeGenre("RECUEIL DE NOUVELLES POUR ADULTES")
        )
    }

    @Test
    fun titleNormalizer_cleansUnderscoresAndDoubleDashes() {
        assertEquals(
            "1984 Une fiction sonore",
            TitleSubtitleNormalizer.cleanImportedSeparators("1984_ Une fiction sonore")
        )
        assertEquals(
            "Gemini AI - Le Guide Ultime",
            TitleSubtitleNormalizer.cleanImportedSeparators("Gemini AI -- Le Guide Ultime")
        )
        assertEquals(
            "Saint-Exupéry",
            TitleSubtitleNormalizer.cleanImportedSeparators("Saint-Exupéry")
        )
    }

    @Test
    fun healthAnalyzer_filtersIgnoredDuplicateGroupsAndUpdatesScore() {
        val bookA = Book(
            id = "a",
            title = "Silo",
            authors = listOf("Hugh Howey"),
            readingStatus = ReadingStatus.READ,
            description = "Desc",
            genres = listOf("Science-Fiction"),
            isbn13 = "9782330039991",
            coverUrl = "https://example.com/a.jpg"
        )
        val bookB = Book(
            id = "b",
            title = "Silo",
            authors = listOf("Hugh Howey"),
            readingStatus = ReadingStatus.READ,
            description = "Desc",
            genres = listOf("Science-Fiction"),
            isbn13 = "9782253184560",
            coverUrl = "https://example.com/b.jpg"
        )

        val initial = LibraryHealthAnalyzer.analyze(listOf(bookA, bookB))
        assertEquals(1, initial.duplicateGroups.size)
        assertTrue(initial.healthScorePercent < 100)

        val ignoredKey = initial.duplicateGroups.first().matchKey
        val filtered = LibraryHealthAnalyzer.analyze(listOf(bookA, bookB), setOf(ignoredKey))
        assertEquals(0, filtered.duplicateGroups.size)
        assertEquals(100, filtered.healthScorePercent)
    }
}
