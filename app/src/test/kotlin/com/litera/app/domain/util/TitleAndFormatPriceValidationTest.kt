package com.litera.app.domain.util

import com.litera.app.data.remote.BnfXmlParser
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleAndFormatPriceValidationTest {

    @Test
    fun `TitleSubtitleNormalizer separates colon subtitle and swaps generic title descriptors`() {
        val split = TitleSubtitleNormalizer.normalize("La Femme de ménage : Le Secret")
        assertEquals("La Femme de ménage", split.title)
        assertEquals("Le Secret", split.subtitle)

        val genericPrimary = TitleSubtitleNormalizer.normalize(rawTitle = "Roman", rawSubtitle = "Les Furtifs")
        assertEquals("Les Furtifs", genericPrimary.title)
        assertNull(genericPrimary.subtitle)

        val duplicateSub = TitleSubtitleNormalizer.normalize(rawTitle = "Dune", rawSubtitle = "dune")
        assertEquals("Dune", duplicateSub.title)
        assertNull(duplicateSub.subtitle)
    }

    @Test
    fun `resolveMergedTitle fixes sources where subtitle took the title slot`() {
        val wrongSource = MetadataSearchCandidate(
            source = "Google Books",
            title = "Le Secret de la femme de ménage",
            subtitle = null
        )
        val completeSource = MetadataSearchCandidate(
            source = "BnF",
            title = "La Femme de ménage",
            subtitle = "Le Secret de la femme de ménage"
        )

        val resolved = TitleSubtitleNormalizer.resolveMergedTitle(listOf(wrongSource, completeSource))
        assertEquals("La Femme de ménage", resolved.title)
        assertEquals("Le Secret de la femme de ménage", resolved.subtitle)
    }

    @Test
    fun `BnfXmlParser preserves 200a as title and 200i as subtitle without replacing main title`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <srw:searchRetrieveResponse xmlns:srw="http://www.loc.gov/zing/srw/" xmlns:mxc="info:lc/xmlns/marcxchange-v2">
              <srw:records><srw:record><srw:recordData>
                <mxc:record>
                  <mxc:datafield tag="200">
                    <mxc:subfield code="a">La Passe-Miroir</mxc:subfield>
                    <mxc:subfield code="h">Livre 1</mxc:subfield>
                    <mxc:subfield code="i">Les Fiancés de l'hiver</mxc:subfield>
                  </mxc:datafield>
                </mxc:record>
              </srw:recordData></srw:record></srw:records>
            </srw:searchRetrieveResponse>
        """.trimIndent()

        val candidate = BnfXmlParser.parseUnimarc(xml, "9782070584925")
        assertNotNull(candidate)
        assertEquals("La Passe-Miroir", candidate!!.title)
        assertEquals("Livre 1 - Les Fiancés de l'hiver", candidate.subtitle)
    }

    @Test
    fun `RetailPriceDefaults validates retail price against book format and warns on mismatch`() {
        assertFalse(RetailPriceDefaults.isCoherentRetailPrice(22.90, MediaType.PHYSICAL, PhysicalFormat.POCHE))
        assertTrue(RetailPriceDefaults.isCoherentRetailPrice(8.90, MediaType.PHYSICAL, PhysicalFormat.POCHE))

        val (pocheCorrected, pocheEstimated) = RetailPriceDefaults.validateOrDefaultRetailPrice(
            apiPrice = 22.90,
            mediaType = MediaType.PHYSICAL,
            physicalFormat = PhysicalFormat.POCHE
        )
        assertEquals(8.50, pocheCorrected, 0.01)
        assertTrue(pocheEstimated)

        val (pocheExact, pocheExactEstimated) = RetailPriceDefaults.validateOrDefaultRetailPrice(
            apiPrice = 8.90,
            mediaType = MediaType.PHYSICAL,
            physicalFormat = PhysicalFormat.POCHE
        )
        assertEquals(8.90, pocheExact, 0.01)
        assertFalse(pocheExactEstimated)

        val (kindleCorrected, kindleEstimated) = RetailPriceDefaults.validateOrDefaultRetailPrice(
            apiPrice = 29.90,
            mediaType = MediaType.DIGITAL,
            physicalFormat = null,
            category = BookCategory.BOOK
        )
        assertEquals(9.99, kindleCorrected, 0.01)
        assertTrue(kindleEstimated)

        val warning = RetailPriceDefaults.retailPriceWarning(24.90, MediaType.PHYSICAL, PhysicalFormat.POCHE)
        assertNotNull(warning)
        assertTrue(warning!!.contains("Poche"))
        assertNull(RetailPriceDefaults.retailPriceWarning(19.90, MediaType.PHYSICAL, PhysicalFormat.BROCHE))
    }
}
