package com.litera.app.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IsbnUtilsTest {

    @Test
    fun `validates isbn13 and isbn10 checksums accurately`() {
        assertTrue(IsbnUtils.isValidIsbn13("978-2-07-036822-8"))
        assertTrue(IsbnUtils.isValidIsbn13("9782253006329"))
        assertFalse(IsbnUtils.isValidIsbn13("9782253006320"))
        assertFalse(IsbnUtils.isValidIsbn13("1234567890123"))

        assertTrue(IsbnUtils.isValidIsbn10("2-07-036822-X"))
        assertTrue(IsbnUtils.isValidIsbn10("207036822X"))
        assertFalse(IsbnUtils.isValidIsbn10("2070368221"))
    }

    @Test
    fun `converts between isbn10 and isbn13`() {
        val isbn13 = IsbnUtils.isbn10ToIsbn13("2-07-036822-X")
        assertEquals("9782070368228", isbn13)
        assertEquals("207036822X", IsbnUtils.isbn13ToIsbn10("9782070368228"))
        assertNull(IsbnUtils.isbn13ToIsbn10("9791032305690"))
    }

    @Test
    fun `extracts valid isbns from noisy ocr text`() {
        val ocrDump = """
            © Éditions Gallimard, 2024
            Dépôt légal : mars 2024
            Prix : 21,50 € TTC
            ISBN 978-2-07-036822-8
            Numéro faux 978-2-07-036822-1
            Tel : 01 45 23 89 10
        """.trimIndent()

        val extracted = IsbnUtils.extractValidIsbnsFromText(ocrDump)
        assertEquals(listOf("9782070368228"), extracted)
    }

    @Test
    fun `handles ocr O and I confusions on isbn line`() {
        val ocrDump = "ISBN-13 : 978-2-O7-O36822-8"
        val extracted = IsbnUtils.extractValidIsbnsFromText(ocrDump)
        assertEquals(listOf("9782070368228"), extracted)
    }
}
