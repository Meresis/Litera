package com.litera.app.data.remote

import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.util.DescriptionSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DescriptionSanitizerAndBnfTest {

    @Test
    fun `rejects bnf technical barcode and legal deposit strings`() {
        assertNull(DescriptionSanitizer.sanitizeOrNull("Code à barre commercial"))
        assertNull(DescriptionSanitizer.sanitizeOrNull("Code à barres commercial : 9782070584925"))
        assertNull(DescriptionSanitizer.sanitizeOrNull("Dépôt légal : DL 2024 - Notice rédigée d'après l'ouvrage."))
        assertNull(DescriptionSanitizer.sanitizeOrNull("Couv. ill. en coul., bibliogr. p. 240-250."))
        assertNull(DescriptionSanitizer.sanitizeOrNull("Texte trop court."))
    }

    @Test
    fun `cleans html tags and keeps valid french synopsis`() {
        val raw = "<p>Sous son écharpe élimée et ses lunettes de myope, <b>Ophélie</b> cache des dons singuliers&nbsp;: elle peut lire le passé des objets.</p>"
        val cleaned = DescriptionSanitizer.sanitizeOrNull(raw)
        assertNotNull(cleaned)
        assertTrue(cleaned!!.contains("Ophélie cache des dons singuliers"))
        assertTrue(!cleaned.contains("<p>") && !cleaned.contains("&nbsp;"))
    }

    @Test
    fun `bnf parser filters barcode note and preserves unimarc 330a`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:dc="http://purl.org/dc/elements/1.1/">
              <srw:records>
                <srw:record>
                  <srw:recordData>
                    <oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/">
                      <dc:title>La Passe-Miroir</dc:title>
                      <dc:creator>Dabos, Christelle (1980-....)</dc:creator>
                      <dc:description>Code à barre commercial</dc:description>
                      <dc:format>570 p. ; 18 cm (Folio poche)</dc:format>
                    </oai_dc:dc>
                  </srw:recordData>
                </srw:record>
              </srw:records>
            </srw:searchRetrieveResponse>
        """.trimIndent()

        val candidate = BnfXmlParser.parseDublinCore(xml, "9782070584925")
        assertNotNull(candidate)
        assertNull(candidate?.description)
        assertEquals(PhysicalFormat.POCHE, candidate?.physicalFormat)
    }

    @Test
    fun `merges description and covers across multiple metadata sources`() {
        val bnfOnly = MetadataSearchCandidate(
            source = "BnF",
            title = "La Passe-Miroir",
            authors = listOf("Christelle Dabos"),
            description = "Code à barre commercial",
            physicalFormat = PhysicalFormat.POCHE
        )
        val googleFallback = MetadataSearchCandidate(
            source = "Google Books",
            title = "La Passe-Miroir",
            description = "<p>Ophélie vit sur l'arche d'Anima et possède le don exceptionnel de traverser les miroirs.</p>",
            coverUrl = "http://books.google.com/books/content?id=123&printsec=frontcover&img=1&zoom=1&edge=curl"
        )

        val merged = MetadataCascadeRepositoryImpl.mergeCandidates(listOf(bnfOnly, googleFallback))
        assertNotNull(merged)
        assertEquals(PhysicalFormat.POCHE, merged?.physicalFormat)
        assertTrue(merged?.description?.contains("traverser les miroirs") == true)
        assertTrue(merged?.coverUrl?.startsWith("https://") == true)
        assertTrue(merged?.coverUrl?.contains("edge=curl") == false)
    }
}
