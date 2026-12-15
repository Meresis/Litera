package com.litera.app.data.remote

import com.litera.app.domain.model.PhysicalFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class BnfXmlParserTest {

    @Test
    fun `parses french dublin core sru record from bnf`() {
        val sampleXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:dc="http://purl.org/dc/elements/1.1/">
              <srw:numberOfRecords>1</srw:numberOfRecords>
              <srw:records>
                <srw:record>
                  <srw:recordData>
                    <oai_dc:dc xmlns:oai_dc="http://www.openarchives.org/OAI/2.0/oai_dc/">
                      <dc:title>La Passe-Miroir : Les fiancés de l'hiver</dc:title>
                      <dc:creator>Dabos, Christelle (1980-....). Auteur du texte</dc:creator>
                      <dc:publisher>Paris : Gallimard jeunesse</dc:publisher>
                      <dc:date>2016</dc:date>
                      <dc:format>570 p. ; 18 cm (Folio poche)</dc:format>
                      <dc:language>fre</dc:language>
                      <dc:subject>Littérature fantastique</dc:subject>
                      <dc:description>Sous son écharpe élimée et ses lunettes de myope, Ophélie cache des dons singuliers.</dc:description>
                    </oai_dc:dc>
                  </srw:recordData>
                </srw:record>
              </srw:records>
            </srw:searchRetrieveResponse>
        """.trimIndent()

        val candidate = BnfXmlParser.parseDublinCore(sampleXml, "9782070584925")
        assertNotNull(candidate)
        assertEquals("La Passe-Miroir", candidate?.title)
        assertEquals("Les fiancés de l'hiver", candidate?.subtitle)
        assertEquals(listOf("Christelle Dabos"), candidate?.authors)
        assertEquals("Gallimard jeunesse", candidate?.publisher)
        assertEquals(2016, candidate?.publishedYear)
        assertEquals(570, candidate?.pageCount)
        assertEquals(PhysicalFormat.POCHE, candidate?.physicalFormat)
        assertEquals("fre", candidate?.language)
    }
}
