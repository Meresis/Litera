package com.litera.app.data.remote

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverResolverTest {

    @Test
    fun `falls back automatically when earlier sources fail or return under 3KB`() = runBlocking {
        val tinyBytes = CoverValidatorTest.buildFakePngHeader(width = 300, height = 450, totalSize = 1800)
        val validBytes = CoverValidatorTest.buildFakePngHeader(width = 400, height = 600, totalSize = 6000)

        val visited = mutableListOf<String>()
        val engine = CoverCascadeEngine { url ->
            visited.add(url)
            when {
                url.contains("google") -> CoverHttpResponse(404, "text/html", ByteArray(0))
                url.contains("catalogue.bnf.fr/api/SRU") -> CoverHttpResponse(
                    200,
                    "application/xml",
                    """<srw:recordIdentifier>ark:/12148/cb45678901x</srw:recordIdentifier>""".toByteArray()
                )
                url.contains("catalogue.bnf.fr/couverture") ->
                    CoverHttpResponse(200, "image/jpeg", tinyBytes) // Rejeté (< 3 Ko)
                url.contains("itunes.apple.com") -> CoverHttpResponse(
                    200,
                    "application/json",
                    """{"results":[{"artworkUrl100":"https://is1.mzstatic.com/image/100x100bb.jpg"}]}""".toByteArray()
                )
                url.contains("600x600bb.jpg") ->
                    CoverHttpResponse(200, "image/jpeg", validBytes)
                else -> CoverHttpResponse(404, "text/plain", ByteArray(0))
            }
        }

        val resolved = engine.resolveFirstValid(
            isbn13 = "9782070584925",
            title = "La Passe-Miroir",
            author = "Christelle Dabos",
            saveBytes = { "/tmp/book.jpg" }
        )

        assertNotNull(resolved)
        assertEquals("Apple Books", resolved?.sourceName)
        assertTrue(resolved?.sourceUrl?.contains("600x600bb.jpg") == true)
        assertTrue(visited.any { it.contains("catalogue.bnf.fr/couverture?appName=NE&idArk=ark:/12148/cb45678901x") })
        assertTrue(visited.none { it.contains("covers.openlibrary.org") }) // S'est arrêté dès Apple Books valide
    }

    @Test
    fun `falls back to level 2 title and author when all level 1 isbn sources fail`() = runBlocking {
        val validBytes = CoverValidatorTest.buildFakePngHeader(width = 350, height = 520, totalSize = 7000)

        val engine = CoverCascadeEngine { url ->
            when {
                url.contains("bookcover.longitood.com/bookcover?book_title=") -> CoverHttpResponse(
                    200,
                    "application/json",
                    """{"url":"https://images.gr-assets.com/books/valid_cover.jpg"}""".toByteArray()
                )
                url == "https://images.gr-assets.com/books/valid_cover.jpg" ->
                    CoverHttpResponse(200, "image/jpeg", validBytes)
                else -> CoverHttpResponse(404, "text/html", ByteArray(0))
            }
        }

        val resolved = engine.resolveFirstValid(
            isbn13 = "9782253006329",
            title = "Germinal",
            author = "Émile Zola",
            saveBytes = { "/tmp/germinal.jpg" }
        )

        assertNotNull(resolved)
        assertEquals("Longitood (Titre/Auteur)", resolved?.sourceName)
        assertEquals("https://images.gr-assets.com/books/valid_cover.jpg", resolved?.sourceUrl)
    }

    @Test
    fun `bnf parser extracts ark identifier into bnfArk and coverUrl`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:dc="http://purl.org/dc/elements/1.1/">
              <srw:records>
                <srw:record>
                  <srw:recordIdentifier>ark:/12148/cb45123456z</srw:recordIdentifier>
                  <srw:recordData>
                    <oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/">
                      <dc:title>Le Comte de Monte-Cristo</dc:title>
                      <dc:creator>Dumas, Alexandre</dc:creator>
                    </oai_dc:dc>
                  </srw:recordData>
                </srw:record>
              </srw:records>
            </srw:searchRetrieveResponse>
        """.trimIndent()

        val candidate = BnfXmlParser.parseDublinCore(xml, "9782070405534")
        assertNotNull(candidate)
        assertEquals("ark:/12148/cb45123456z", candidate?.bnfArk)
        assertEquals(
            "https://catalogue.bnf.fr/couverture?appName=NE&idArk=ark:/12148/cb45123456z&couverture=1",
            candidate?.coverUrl
        )
    }

    @Test
    fun `level 2 title author lookup encodes space cleanly instead of percent2B and tries Google Books before Longitood`() = runBlocking {
        val validBytes = CoverValidatorTest.buildFakePngHeader(width = 360, height = 540, totalSize = 6500)
        val visited = mutableListOf<String>()

        val engine = CoverCascadeEngine { url ->
            visited.add(url)
            when {
                url.startsWith("https://www.googleapis.com/books/v1/volumes?q=") -> CoverHttpResponse(
                    200,
                    "application/json",
                    """{"items":[{"volumeInfo":{"imageLinks":{"thumbnail":"http://books.google.com/cover_test.jpg"}}}]}""".toByteArray()
                )
                url == "https://books.google.com/cover_test.jpg" -> CoverHttpResponse(200, "image/jpeg", validBytes)
                else -> CoverHttpResponse(404, "text/plain", ByteArray(0))
            }
        }

        val resolved = engine.resolveFirstValid(
            title = "Fourth Wing",
            author = "Rebecca Yarros",
            saveBytes = { "/tmp/fw.jpg" }
        )

        assertNotNull(resolved)
        assertEquals("Google Books (Titre/Auteur)", resolved?.sourceName)
        assertEquals("https://books.google.com/cover_test.jpg", resolved?.sourceUrl)
        val googleQueryUrl = visited.first { it.contains("googleapis.com/books/v1/volumes") }
        assertFalse(googleQueryUrl.contains("%2Binauthor"))
        assertTrue(googleQueryUrl.contains("inauthor"))
        assertTrue(visited.none { it.contains("longitood.com") })
    }

    @Test
    fun `CoverSearchQueryBuilder builds 3 progressive attempts stripping subtitles, author first name, and tome markers`() {
        val attempts = CoverSearchQueryBuilder.buildProgressiveAttempts(
            rawTitle = "La Passe-Miroir, Tome 1 : Les Fiancés de l'hiver (Édition collector)",
            rawAuthor = "Christelle Dabos"
        )
        assertEquals(3, attempts.size)
        assertEquals(
            CoverQueryAttempt("La Passe-Miroir, Tome 1 : Les Fiancés de l'hiver (Édition collector)", "Christelle Dabos"),
            attempts[0]
        )
        assertEquals(CoverQueryAttempt("La Passe-Miroir, Tome 1", "Dabos"), attempts[1])
        assertEquals(CoverQueryAttempt("La Passe-Miroir", null), attempts[2])

        val volAttempts = CoverSearchQueryBuilder.buildProgressiveAttempts(
            rawTitle = "Dune Vol. 2 - Le Messie de Dune",
            rawAuthor = "Frank Herbert"
        )
        assertEquals(3, volAttempts.size)
        assertEquals(CoverQueryAttempt("Dune Vol. 2", "Herbert"), volAttempts[1])
        assertEquals(CoverQueryAttempt("Dune", null), volAttempts[2])
    }

    @Test
    fun `shared searchBookCovers and findTopProposals prioritize Longitood Goodreads and stop after first matching attempt`() = runBlocking {
        val validBytes = CoverValidatorTest.buildFakePngHeader(width = 400, height = 600, totalSize = 7000)
        val visited = mutableListOf<String>()

        val engine = CoverCascadeEngine { url ->
            visited.add(url)
            when {
                url.contains("bookcover.longitood.com/bookcover?book_title=Fourth+Wing&author_name=Rebecca+Yarros") ->
                    CoverHttpResponse(200, "application/json", """{"url":"https://images.gr-assets.com/fw.jpg"}""".toByteArray())
                url == "https://images.gr-assets.com/fw.jpg" ->
                    CoverHttpResponse(200, "image/jpeg", validBytes)
                else -> CoverHttpResponse(404, "text/plain", ByteArray(0))
            }
        }

        val shared = engine.searchBookCovers(
            title = "Fourth Wing",
            author = "Rebecca Yarros",
            limit = 1
        )
        assertEquals(1, shared.size)
        assertEquals("Longitood", shared.first().sourceName)
        assertEquals("https://images.gr-assets.com/fw.jpg", shared.first().url)
        // S'est arrêté dès la tentative 1 sans lancer de fallback
        assertTrue(visited.none { it.contains("itunes.apple.com") })

        val manual = engine.findTopProposals(
            title = "Fourth Wing",
            author = "Rebecca Yarros",
            limit = 1
        )
        assertEquals(1, manual.size)
        assertEquals(shared.first().url, manual.first().url)
        assertEquals(shared.first().sourceName, manual.first().sourceName)
    }

    @Test
    fun `shared searchBookCovers falls back to attempt 2 without subtitle and attempt 3 without tome or author`() = runBlocking {
        val validBytes = CoverValidatorTest.buildFakePngHeader(width = 400, height = 600, totalSize = 7000)

        // Cas 1 : échec tentative 1 (avec sous-titre), succès tentative 2 (titre court + nom de famille)
        val engineAttempt2 = CoverCascadeEngine { url ->
            when {
                url.contains("bookcover.longitood.com/bookcover?book_title=Quicksilver&author_name=Hart") ->
                    CoverHttpResponse(200, "application/json", """{"url":"https://images.gr-assets.com/quicksilver.jpg"}""".toByteArray())
                url == "https://images.gr-assets.com/quicksilver.jpg" ->
                    CoverHttpResponse(200, "image/jpeg", validBytes)
                else -> CoverHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        val res2 = engineAttempt2.searchBookCovers(
            title = "Quicksilver : Fae & Alchemy",
            author = "Callie Hart",
            limit = 1
        )
        assertEquals(1, res2.size)
        assertEquals("https://images.gr-assets.com/quicksilver.jpg", res2.first().url)

        // Cas 2 : échec tentatives 1 & 2, succès tentative 3 (sans "Tome 1" et sans auteur mal orthographié)
        val engineAttempt3 = CoverCascadeEngine { url ->
            when {
                url.contains("itunes.apple.com/search?term=La+Passe-Miroir&") ->
                    CoverHttpResponse(
                        200,
                        "application/json",
                        """{"results":[{"artworkUrl100":"https://is1.mzstatic.com/image/pm_100x100bb.jpg"}]}""".toByteArray()
                    )
                url == "https://is1.mzstatic.com/image/pm_600x600bb.jpg" ->
                    CoverHttpResponse(200, "image/jpeg", validBytes)
                else -> CoverHttpResponse(404, "text/plain", ByteArray(0))
            }
        }
        val res3 = engineAttempt3.searchBookCovers(
            title = "La Passe-Miroir Tome 1 : Les Fiancés de l'hiver",
            author = "Auteur Mal Orthographié",
            limit = 1
        )
        assertEquals(1, res3.size)
        assertEquals("Apple Books", res3.first().sourceName)
        assertEquals("https://is1.mzstatic.com/image/pm_600x600bb.jpg", res3.first().url)
    }
}
