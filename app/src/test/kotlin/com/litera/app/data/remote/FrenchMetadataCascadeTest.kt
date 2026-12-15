package com.litera.app.data.remote

import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.util.DescriptionSanitizer
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.converter.scalars.ScalarsConverterFactory
import java.util.concurrent.TimeUnit

class FrenchMetadataCascadeTest {

    @Test
    fun `DescriptionSanitizer decodes double encoded French HTML entities`() {
        val raw = "D&#039;une intensit&amp;eacute; br&amp;ucirc;lante avec des sc&amp;egrave;nes &amp;agrave; couper le souffle &amp;laquo;&nbsp;un frisson&nbsp;&amp;raquo;."
        val cleaned = DescriptionSanitizer.sanitizeOrNull(raw)
        assertNotNull(cleaned)
        assertTrue(cleaned!!.contains("D'une intensité brûlante"))
        assertTrue(cleaned.contains("scènes à couper le souffle"))
        assertTrue(cleaned.contains("« un frisson »"))
        assertFalse(cleaned.contains("&eacute;"))
        assertFalse(cleaned.contains("&#039;"))
    }

    @Test
    fun `BnfXmlParser parseUnimarc parses BnF unimarcxchange and Sudoc XML`() {
        val sampleUnimarc = """
            <?xml version="1.0" encoding="UTF-8"?>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:mxc="info:lc/xmlns/marcxchange-v2">
              <srw:records><srw:record>
                <srw:recordIdentifier>ark:/12148/cb45598089x</srw:recordIdentifier>
                <srw:recordData>
                  <mxc:record>
                    <mxc:datafield tag="010" ind1=" " ind2=" ">
                      <mxc:subfield code="a">978-2-38690-180-5</mxc:subfield>
                      <mxc:subfield code="b">Relié</mxc:subfield>
                      <mxc:subfield code="d">22,00 EUR</mxc:subfield>
                    </mxc:datafield>
                    <mxc:datafield tag="101" ind1="0" ind2=" ">
                      <mxc:subfield code="a">fre</mxc:subfield>
                    </mxc:datafield>
                    <mxc:datafield tag="200" ind1="1" ind2=" ">
                      <mxc:subfield code="a">Proie sous contrat</mxc:subfield>
                      <mxc:subfield code="e">Édition collector</mxc:subfield>
                    </mxc:datafield>
                    <mxc:datafield tag="214" ind1=" " ind2=" ">
                      <mxc:subfield code="c">Contre-Dires</mxc:subfield>
                      <mxc:subfield code="d">2026</mxc:subfield>
                    </mxc:datafield>
                    <mxc:datafield tag="215" ind1=" " ind2=" ">
                      <mxc:subfield code="a">370 p.</mxc:subfield>
                      <mxc:subfield code="d">22 cm</mxc:subfield>
                    </mxc:datafield>
                    <mxc:datafield tag="330" ind1=" " ind2=" ">
                      <mxc:subfield code="a">Accablée par le poids de ses prêts étudiants, Claire accepte une proposition aussi étrange qu'alléchante dans les bois.</mxc:subfield>
                    </mxc:datafield>
                    <mxc:datafield tag="700" ind1=" " ind2="1">
                      <mxc:subfield code="a">Oleander</mxc:subfield>
                      <mxc:subfield code="b">Allie</mxc:subfield>
                    </mxc:datafield>
                  </mxc:record>
                </srw:recordData>
              </srw:record></srw:records>
            </srw:searchRetrieveResponse>
        """.trimIndent()

        val parsed = BnfXmlParser.parseUnimarc(sampleUnimarc, "9782386901805", "BnF")
        assertNotNull(parsed)
        assertEquals("Proie sous contrat", parsed!!.title)
        assertEquals("Édition collector", parsed.subtitle)
        assertEquals(listOf("Allie Oleander"), parsed.authors)
        assertEquals("Contre-Dires", parsed.publisher)
        assertEquals(2026, parsed.publishedYear)
        assertEquals(370, parsed.pageCount)
        assertEquals(22.0, parsed.publisherPrice!!, 0.01)
        assertEquals(PhysicalFormat.RELIE, parsed.physicalFormat)
        assertEquals("ark:/12148/cb45598089x", parsed.bnfArk)
        assertTrue(parsed.description!!.contains("Claire accepte une proposition"))
    }

    @Test
    fun `MetadataCascadeRepositoryImpl parses Sudoc PPN and Apple Books JSON`() {
        val sudocObjJson = """{"sudoc":{"query":{"isbn":"9782070584925","result":{"ppn":"122546210"}}}}"""
        val sudocArrJson = """{"sudoc":{"query":{"isbn":"9782070584925","result":[{"ppn":"122546210"}]}}}"""
        val sudocErrJson = """{"sudoc":{"error":"Aucune notice n'est associée"}}"""

        assertEquals("122546210", MetadataCascadeRepositoryImpl.parseSudocPpn(sudocObjJson))
        assertEquals("122546210", MetadataCascadeRepositoryImpl.parseSudocPpn(sudocArrJson))
        assertNull(MetadataCascadeRepositoryImpl.parseSudocPpn(sudocErrJson))

        val itunesJson = """
            {
              "resultCount": 1,
              "results": [{
                "trackName": "Proie sous contrat",
                "artistName": "Allie Oleander",
                "description": "Claire accepte un contrat de trente jours avec Shane Underwood, brillant avocat, dans un chalet isolé.",
                "artworkUrl100": "http://is1-ssl.mzstatic.com/image/thumb/cover/100x100bb.jpg",
                "price": 14.99,
                "currency": "EUR",
                "releaseDate": "2026-10-15T07:00:00Z",
                "genres": ["Romance", "Livres"]
              }]
            }
        """.trimIndent()
        val itunesCandidate = MetadataCascadeRepositoryImpl.parseItunesCandidate(itunesJson, "9782386901805")
        assertNotNull(itunesCandidate)
        assertEquals("Proie sous contrat", itunesCandidate!!.title)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/cover/600x600bb.jpg", itunesCandidate.coverUrl)
        assertEquals(2026, itunesCandidate.publishedYear)
        assertEquals(14.99, itunesCandidate.publisherPrice!!, 0.01)
    }

    @Test
    fun `FrenchBookstoreMetadataExtractor parses DataFeed JSON-LD and full itemprop description`() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Proie sous contrat - Allie Oleander - Librairie Eyrolles" />
                <meta property="og:image" content="https://servimg.eyrolles.com/static/media/1805/9782386901805_internet_h1400.jpg" />
                <script type="application/ld+json">
                {
                  "@context": "https://schema.org",
                  "@type": "DataFeed",
                  "dataFeedElement": [{
                    "@type": "Book",
                    "name": "Proie sous contrat",
                    "author": [{"@type": "Person", "name": "Allie Oleander"}],
                    "description": "Court extrait tronqu&eacute;...",
                    "publisher": [{"@type": "Organization", "name": "Contre-Dires"}],
                    "workExample": [{
                      "@type": "Book",
                      "isbn": "9782386901805",
                      "bookFormat": "https://schema.org/Hardcover",
                      "datePublished": "2026-10-08",
                      "numberOfPages": "370",
                      "potentialAction": {
                        "@type": "ReadAction",
                        "expectsAcceptanceOf": { "price": "22.00", "priceCurrency": "EUR" }
                      }
                    }]
                  }]
                }
                </script>
              </head>
              <body>
                <div class="reset-content" itemprop="description">
                  D&#039;une intensit&amp;eacute; br&amp;ucirc;lante, ce r&amp;eacute;cit complet suit Claire face &amp;agrave; Shane Underwood pendant trente jours dans la for&amp;ecirc;t.
                </div>
              </body>
            </html>
        """.trimIndent()

        val candidate = FrenchBookstoreMetadataExtractor.parseBookstoreHtml(html, "9782386901805", "Librairie FR")
        assertNotNull(candidate)
        assertEquals("Proie sous contrat", candidate!!.title)
        assertEquals(listOf("Allie Oleander"), candidate.authors)
        assertEquals("Contre-Dires", candidate.publisher)
        assertEquals(2026, candidate.publishedYear)
        assertEquals(370, candidate.pageCount)
        assertEquals(22.0, candidate.publisherPrice!!, 0.01)
        assertEquals(PhysicalFormat.RELIE, candidate.physicalFormat)
        assertTrue(candidate.description!!.contains("D'une intensité brûlante"))
        assertEquals(
            "https://servimg.eyrolles.com/static/media/1805/9782386901805_internet_h1400.jpg",
            candidate.coverUrl
        )
    }

    @Test
    fun `mergeCandidates combines description and cover across partial sources`() {
        val partialMeta = MetadataSearchCandidate(
            source = "BnF",
            isbn13 = "9782386901805",
            title = "Proie sous contrat",
            authors = listOf("Allie Oleander"),
            publisher = "Contre-Dires",
            description = null,
            coverUrl = null
        )
        val synopsisSource = MetadataSearchCandidate(
            source = "Librairie FR",
            isbn13 = "9782386901805",
            title = "Proie sous contrat",
            description = "Un synopsis français suffisamment long et complet pour être conservé comme description finale.",
            coverUrl = "https://example.org/cover.jpg",
            publisherPrice = 22.0
        )

        val merged = MetadataCascadeRepositoryImpl.mergeCandidates(listOf(partialMeta, synopsisSource))
        assertNotNull(merged)
        assertEquals("BnF + Librairie FR", merged!!.source)
        assertEquals("Contre-Dires", merged.publisher)
        assertEquals(22.0, merged.publisherPrice!!, 0.01)
        assertTrue(merged.description!!.contains("synopsis français suffisamment long"))
        assertEquals("https://example.org/cover.jpg", merged.coverUrl)
    }

    @Test
    fun `liveResolutionForRecentFrenchIsbns_9782386901805_and_9782386901782`() = runBlocking {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        val googleApi = Retrofit.Builder()
            .baseUrl("https://www.googleapis.com/books/v1/")
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GoogleBooksApi::class.java)

        val openLibApi = Retrofit.Builder()
            .baseUrl("https://openlibrary.org/")
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OpenLibraryApi::class.java)

        val bnfApi = Retrofit.Builder()
            .baseUrl("https://catalogue.bnf.fr/api/")
            .client(okHttp)
            .addConverterFactory(ScalarsConverterFactory.create())
            .build()
            .create(BnfSruApi::class.java)

        val repo = MetadataCascadeRepositoryImpl(
            googleBooksApi = googleApi,
            openLibraryApi = openLibApi,
            bnfSruApi = bnfApi,
            okHttpClient = okHttp,
            frenchBookstoreClient = FrenchBookstoreClient(okHttp),
            amazonMetadataSource = AmazonMetadataSource(okHttp),
            audnexusMetadataSource = AudnexusMetadataSource(okHttp),
            comicMetadataSource = ComicMetadataSource(okHttp),
            sagaEnrichmentSource = SagaEnrichmentSource(okHttp)
        )

        val book1 = repo.fetchByIsbn("9782386901805")
        assertNotNull("9782386901805 doit retourner une fiche complète", book1)
        assertTrue(book1!!.title.contains("Proie", ignoreCase = true))
        assertTrue(book1.authors.isNotEmpty())
        assertNotNull(book1.coverUrl)
        assertNotNull(book1.description)
        assertTrue(book1.description!!.length >= 100)

        val book2 = repo.fetchByIsbn("9782386901782")
        assertNotNull("9782386901782 doit retourner une fiche complète", book2)
        assertTrue(book2!!.title.contains("Carnage", ignoreCase = true))
        assertTrue(book2.authors.isNotEmpty())
        assertNotNull(book2.coverUrl)
        assertNotNull(book2.description)
        assertTrue(book2.description!!.length >= 100)
    }
}
