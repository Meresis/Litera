package com.litera.app.domain.util

import com.litera.app.data.remote.ComicHtmlParser
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.ui.components.buildAmazonStartUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AddMediaSearchAndRelevanceTest {

    @Test
    fun `rankByQueryRelevance puts exact and close title matches before partial unrelated hits`() {
        val unrelated = MetadataSearchCandidate(
            source = "Google Books",
            title = "Histoire de la Bretagne médiévale",
            authors = listOf("Auteur A"),
            bookCategory = BookCategory.BOOK
        )
        val prefixMatch = MetadataSearchCandidate(
            source = "Google Books",
            title = "Astérix chez les Bretons : Édition spéciale",
            authors = listOf("Goscinny"),
            bookCategory = BookCategory.COMIC,
            coverUrl = "https://example.com/cover1.jpg"
        )
        val exactMatch = MetadataSearchCandidate(
            source = "Bedetheque",
            title = "Astérix chez les Bretons",
            authors = listOf("René Goscinny", "Albert Uderzo"),
            bookCategory = BookCategory.COMIC,
            coverUrl = "https://example.com/cover2.jpg"
        )

        val ranked = TitleRelevanceScorer.rankByQueryRelevance(
            candidates = listOf(unrelated, prefixMatch, exactMatch),
            query = "asterix chez les bretons",
            preferredCategory = BookCategory.COMIC
        )

        assertEquals("Astérix chez les Bretons", ranked.first().title)
        assertEquals("Astérix chez les Bretons : Édition spéciale", ranked[1].title)
        assertEquals("Histoire de la Bretagne médiévale", ranked.last().title)
    }

    @Test
    fun `rankByQueryRelevance prioritizes preferredCategory on similar titles`() {
        val romanCandidate = MetadataSearchCandidate(
            source = "Google Books",
            title = "Dune",
            bookCategory = BookCategory.BOOK,
            coverUrl = "https://example.com/book.jpg"
        )
        val audioCandidate = MetadataSearchCandidate(
            source = "Audnexus / Audible",
            title = "Dune",
            bookCategory = BookCategory.AUDIOBOOK,
            narrator = "Scott Brick",
            durationMinutes = 1262,
            coverUrl = "https://example.com/audio.jpg"
        )

        val rankedForAudio = TitleRelevanceScorer.rankByQueryRelevance(
            candidates = listOf(romanCandidate, audioCandidate),
            query = "Dune",
            preferredCategory = BookCategory.AUDIOBOOK
        )

        assertEquals(BookCategory.AUDIOBOOK, rankedForAudio.first().bookCategory)
    }

    @Test
    fun `parseBedethequeSearchResultsHtml parses comic results and ignores empty pages`() {
        assertTrue(ComicHtmlParser.parseBedethequeSearchResultsHtml("").isEmpty())

        val html = """
            <ul class="nav-list">
              <li>
                <a href="https://www.bedetheque.com/BD-Asterix-Tome-8-Asterix-chez-les-Bretons-1234.html">
                  Astérix (Tome 8) Astérix chez les Bretons
                </a>
                <img src="https://www.bedetheque.com/media/Couvertures/Couv_1234.jpg" />
              </li>
              <li>
                <a href="https://www.bedetheque.com/BD-Blacksad-Tome-1-Quelque-part-entre-les-ombres-5678.html">
                  Blacksad (Tome 1)
                </a>
              </li>
              <li>
                <a href="https://www.bedetheque.com/BD-nav-999.html">Voir l'album</a>
              </li>
            </ul>
        """.trimIndent()

        val parsed = ComicHtmlParser.parseBedethequeSearchResultsHtml(html, limit = 6)
        assertEquals(2, parsed.size)
        assertEquals("Bedetheque", parsed[0].source)
        assertEquals(BookCategory.COMIC, parsed[0].bookCategory)
        assertEquals("https://www.bedetheque.com/media/Couvertures/Couv_1234.jpg", parsed[0].coverUrl)
        assertEquals(8.0, parsed[0].seriesVolume ?: 0.0, 0.01)
    }

    @Test
    fun `buildAmazonStartUrl targets specialized store by category or direct url`() {
        assertEquals(
            "https://www.amazon.fr/s?k=Dune&i=audible",
            buildAmazonStartUrl("Dune", BookCategory.AUDIOBOOK)
        )
        assertEquals(
            "https://www.amazon.fr/s?k=Blacksad+BD&i=stripbooks",
            buildAmazonStartUrl("Blacksad", BookCategory.COMIC)
        )
        assertEquals(
            "https://www.amazon.fr/s?k=Les+Furtifs&i=stripbooks",
            buildAmazonStartUrl("Les Furtifs", BookCategory.BOOK)
        )
        assertEquals(
            "https://www.amazon.fr/dp/B08XYZ1234",
            buildAmazonStartUrl("B08XYZ1234", BookCategory.AUDIOBOOK)
        )
        assertEquals(
            "https://www.amazon.fr/Mon-Livre/dp/B09ABC1234",
            buildAmazonStartUrl("https://www.amazon.fr/Mon-Livre/dp/B09ABC1234", BookCategory.BOOK)
        )
    }
}
