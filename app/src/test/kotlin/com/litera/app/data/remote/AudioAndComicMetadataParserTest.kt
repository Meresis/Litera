package com.litera.app.data.remote

import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.util.MediaCategoryClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AudioAndComicMetadataParserTest {

    @Test
    fun `parses Audnexus audiobook payload with narrator, runtime and seriesPrimary`() {
        val json = """
            {
              "asin": "B08N5WRWNW",
              "title": "Dune",
              "subtitle": "Le Cycle de Dune, Livre 1",
              "authors": [{"name": "Frank Herbert"}],
              "narrators": [{"name": "Bernard Gabay"}],
              "publisherName": "Audible Studios",
              "releaseDate": "2021-09-15T00:00:00.000Z",
              "runtimeLengthMin": 1245,
              "summary": "<p>Arrakis, la planète des sables.</p>",
              "image": "http://m.media-amazon.com/images/I/dune.jpg",
              "language": "french",
              "genres": [{"name": "Science-Fiction"}],
              "seriesPrimary": {"name": "Cycle de Dune", "position": "1"}
            }
        """.trimIndent()

        val parsed = AudnexusMetadataSource.parseAudnexusJson(json, "B08N5WRWNW")
        assertNotNull(parsed)
        assertEquals(BookCategory.AUDIOBOOK, parsed!!.bookCategory)
        assertEquals(MediaType.DIGITAL, parsed.mediaType)
        assertEquals(DigitalFormat.AUDIOBOOK, parsed.digitalFormat)
        assertEquals("Bernard Gabay", parsed.narrator)
        assertEquals(1245, parsed.durationMinutes)
        assertEquals("Audible", parsed.audioSource)
        assertEquals("Cycle de Dune", parsed.seriesName)
        assertEquals(1.0, parsed.seriesVolume ?: 0.0, 0.001)
        assertEquals("https://m.media-amazon.com/images/I/dune.jpg", parsed.coverUrl)
    }

    @Test
    fun `parses iTunes FR audiobook results`() {
        val json = """
            {
              "resultCount": 1,
              "results": [
                {
                  "collectionName": "La Passe-Miroir, Livre 1 : Les Fiancés de l'hiver (Version intégrale)",
                  "artistName": "Christelle Dabos",
                  "collectionPrice": 19.95,
                  "currency": "EUR",
                  "artworkUrl100": "https://is1-ssl.mzstatic.com/image/thumb/cover/100x100bb.jpg",
                  "primaryGenreName": "Romans et littérature",
                  "releaseDate": "2020-05-12T07:00:00Z",
                  "description": "Sous son écharpe élimée, Ophélie cache des dons singuliers."
                }
              ]
            }
        """.trimIndent()

        val list = AudnexusMetadataSource.parseItunesAudiobookList(json)
        assertEquals(1, list.size)
        val item = list.first()
        assertEquals(BookCategory.AUDIOBOOK, item.bookCategory)
        assertEquals(DigitalFormat.AUDIOBOOK, item.digitalFormat)
        assertEquals("Apple Books", item.audioSource)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/cover/600x600bb.jpg", item.coverUrl)
    }

    @Test
    fun `parses Bedetheque comic HTML with scenario, dessin, couleurs and series`() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Blacksad - Tome 1 - Quelque part entre les ombres" />
                <meta property="og:image" content="https://www.bedetheque.com/media/Couvertures/Blacksad01.jpg" />
              </head>
              <body>
                <ul class="infos">
                  <li><label>Série :</label><span>Blacksad</span></li>
                  <li><label>Tome :</label><span>1</span></li>
                  <li><label>Scénario :</label><span>Juan Diaz Canales</span></li>
                  <li><label>Dessin :</label><span>Juanjo Guarnido</span></li>
                  <li><label>Couleurs :</label><span>Juanjo Guarnido</span></li>
                  <li><label>Editeur :</label><span>Dargaud</span></li>
                  <li><label>Dépot légal :</label><span>11/2000</span></li>
                  <li><label>Planches :</label><span>48</span></li>
                </ul>
              </body>
            </html>
        """.trimIndent()

        val parsed = ComicHtmlParser.parseBedethequeAlbumHtml(html, "9782205049657")
        assertNotNull(parsed)
        assertEquals(BookCategory.COMIC, parsed!!.bookCategory)
        assertEquals(PhysicalFormat.BD_MANGA, parsed.physicalFormat)
        assertEquals("Blacksad", parsed.seriesName)
        assertEquals(1.0, parsed.seriesVolume ?: 0.0, 0.001)
        assertEquals(listOf("Juan Diaz Canales"), parsed.authors)
        assertEquals("Juanjo Guarnido", parsed.illustrator)
        assertEquals("Dargaud", parsed.publisher)
        assertEquals(48, parsed.pageCount)
    }

    @Test
    fun `parses BnF UNIMARC 461 series and role codes plus Wikidata series fallback`() {
        val bnfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:mxc="info:lc/xmlns/marcxchange-v2">
              <srw:records><srw:record><srw:recordData>
                <mxc:record>
                  <mxc:datafield tag="200"><mxc:subfield code="a">La Marque jaune</mxc:subfield></mxc:datafield>
                  <mxc:datafield tag="214"><mxc:subfield code="c">Dargaud</mxc:subfield><mxc:subfield code="d">1987</mxc:subfield></mxc:datafield>
                  <mxc:datafield tag="461"><mxc:subfield code="t">Blake et Mortimer</mxc:subfield><mxc:subfield code="v">6</mxc:subfield></mxc:datafield>
                  <mxc:datafield tag="700"><mxc:subfield code="a">Jacobs</mxc:subfield><mxc:subfield code="b">Edgar P.</mxc:subfield><mxc:subfield code="4">070</mxc:subfield></mxc:datafield>
                  <mxc:datafield tag="701"><mxc:subfield code="a">Jacobs</mxc:subfield><mxc:subfield code="b">Edgar P.</mxc:subfield><mxc:subfield code="4">440</mxc:subfield></mxc:datafield>
                </mxc:record>
              </srw:recordData></srw:record></srw:records>
            </srw:searchRetrieveResponse>
        """.trimIndent()

        val bnf = BnfXmlParser.parseUnimarc(bnfXml, "9782870970096")
        assertNotNull(bnf)
        assertEquals("Blake et Mortimer", bnf!!.seriesName)
        assertEquals(6.0, bnf.seriesVolume ?: 0.0, 0.001)
        assertEquals(BookCategory.COMIC, bnf.bookCategory)
        assertEquals("Edgar P. Jacobs", bnf.illustrator)

        val entityJson = """
            {
              "entities": {
                "Q1": {
                  "claims": {
                    "P179": [{
                      "mainsnak": { "datavalue": { "value": { "id": "Q99" } } },
                      "qualifiers": { "P1545": [{ "datavalue": { "value": "3" } }] }
                    }]
                  }
                }
              }
            }
        """.trimIndent()
        val seriesJson = """
            {
              "entities": {
                "Q99": {
                  "labels": { "fr": { "value": "Fondation" } },
                  "claims": { "P1114": [{ "mainsnak": { "datavalue": { "value": { "amount": "+7" } } } }] }
                }
              }
            }
        """.trimIndent()
        val claim = WikidataSeriesParser.parseSeriesClaimRef(entityJson, "Q1")
        assertEquals("Q99" to 3.0, claim)
        val labelAndCount = WikidataSeriesParser.parseSeriesLabelAndCount(seriesJson, "Q99")
        assertEquals("Fondation" to 7, labelAndCount)

        assertEquals(BookCategory.COMIC, MediaCategoryClassifier.classify(publisher = "Glénat"))
        assertEquals(BookCategory.BOOK, MediaCategoryClassifier.classify(title = "L'Étranger", publisher = "Gallimard"))
    }
}
