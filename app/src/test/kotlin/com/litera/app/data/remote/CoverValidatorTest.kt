package com.litera.app.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer

class CoverValidatorTest {

    @Test
    fun `prioritizes extraLarge over large medium thumbnail and enforces https`() {
        val links = GoogleImageLinks(
            smallThumbnail = "http://books.google.com/small.jpg&edge=curl",
            thumbnail = "http://books.google.com/thumb.jpg&edge=curl",
            medium = "http://books.google.com/medium.jpg",
            large = "http://books.google.com/large.jpg",
            extraLarge = "http://books.google.com/xl.jpg"
        )
        val urls = MetadataCascadeRepositoryImpl.selectBestCoverUrls(links)
        assertEquals("https://books.google.com/xl.jpg", urls.first())
        assertTrue(urls.all { it.startsWith("https://") && !it.contains("edge=curl") })
    }

    @Test
    fun `appends default false on openlibrary cover urls`() {
        val normalized = CoverDownloadManager.normalizeHttpsUrl("http://covers.openlibrary.org/b/isbn/9782070368228-L.jpg")
        assertEquals("https://covers.openlibrary.org/b/isbn/9782070368228-L.jpg?default=false", normalized)
    }

    @Test
    fun `rejects tiny 1x1 pixel small file or landscape banner and accepts portrait cover over 3KB`() {
        val tinyPng = buildFakePngHeader(width = 1, height = 1, totalSize = 128)
        assertFalse(CoverImageValidator.isValidImage(tinyPng))

        // Sous le seuil strict de 3 Ko (3072 octets)
        val under3Kb = buildFakePngHeader(width = 300, height = 450, totalSize = 2500)
        assertFalse(CoverImageValidator.isValidImage(under3Kb))

        // Trop petit en pixels (< 100x140)
        val tooSmallDims = buildFakePngHeader(width = 80, height = 110, totalSize = 5000)
        assertFalse(CoverImageValidator.isValidImage(tooSmallDims))

        // Ratio paysage non cohérent pour une couverture de livre
        val landscapeBanner = buildFakePngHeader(width = 600, height = 200, totalSize = 8192)
        assertFalse(CoverImageValidator.isValidImage(landscapeBanner))

        val validPng = buildFakePngHeader(width = 400, height = 600, totalSize = 8192)
        assertTrue(CoverImageValidator.isValidHttpImage(200, "image/png", validPng))
        assertFalse(CoverImageValidator.isValidHttpImage(200, "text/html", validPng))
        assertFalse(CoverImageValidator.isValidHttpImage(404, "image/png", validPng))
    }

    companion object {
        fun buildFakePngHeader(width: Int, height: Int, totalSize: Int): ByteArray {
            val bytes = ByteArray(totalSize)
            val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            System.arraycopy(sig, 0, bytes, 0, sig.size)
            val buf = ByteBuffer.allocate(8).putInt(width).putInt(height).array()
            System.arraycopy(buf, 0, bytes, 16, 8)
            return bytes
        }
    }
}
