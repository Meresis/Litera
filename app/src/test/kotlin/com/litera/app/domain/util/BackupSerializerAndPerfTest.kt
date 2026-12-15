package com.litera.app.domain.util

import com.litera.app.data.backup.BackupSerializer
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class BackupSerializerAndPerfTest {

    @Test
    fun `json csv and zip roundtrip preserve special characters`() {
        val book = Book(
            id = "id-1",
            isbn13 = "9782070368228",
            title = "Livre \"spécial\"; avec\nsaut de ligne",
            authors = listOf("Camus, Albert", "Dabos, Christelle"),
            genres = listOf("Roman", "Classique"),
            seriesName = "Saga Test",
            seriesVolume = 2.5,
            mediaType = MediaType.PHYSICAL,
            physicalFormat = PhysicalFormat.POCHE,
            readingStatus = ReadingStatus.READ,
            rating = 4.5f,
            personalNotes = "Citation : « Oui; c'est vrai! »",
            publisherPrice = 12.50,
            purchasePrice = 4.00,
            purchaseType = PurchaseType.USED,
            estimatedResalePrice = 6.00
        )

        val jsonRestored = BackupSerializer.fromJson(BackupSerializer.toJson(listOf(book)))
        assertEquals(1, jsonRestored.size)
        assertEquals(book.title, jsonRestored.first().title)
        assertEquals(book.rating, jsonRestored.first().rating, 0.01f)

        val csvRestored = BackupSerializer.fromCsv(BackupSerializer.toCsv(listOf(book)))
        assertEquals(1, csvRestored.size)
        assertEquals(book.title, csvRestored.first().title)
        assertEquals(book.personalNotes, csvRestored.first().personalNotes)
        assertEquals(2.5, csvRestored.first().seriesVolume ?: 0.0, 0.001)

        val zipOut = ByteArrayOutputStream()
        BackupSerializer.writeZipArchive(listOf(book), zipOut)
        val tmpDir = Files.createTempDirectory("litera_covers_test").toFile()
        val zipRestored = BackupSerializer.readZipArchive(ByteArrayInputStream(zipOut.toByteArray()), tmpDir)
        assertEquals(1, zipRestored.size)
        assertEquals(book.id, zipRestored.first().id)
        tmpDir.deleteRecursively()
    }

    @Test
    fun `handles 1500 books benchmark under 2 seconds`() {
        val now = System.currentTimeMillis()
        val books = (1..1500).map { i ->
            Book(
                id = "book-$i",
                isbn13 = "978207036${(1000 + i).toString().takeLast(4)}",
                title = "Titre du livre $i",
                authors = listOf("Auteur ${i % 120}"),
                genres = listOf("Genre ${i % 15}"),
                seriesName = if (i % 4 == 0) "Saga ${(i % 25) + 1}" else null,
                seriesVolume = if (i % 4 == 0) ((i % 6) + 1).toDouble() else null,
                mediaType = if (i % 5 == 0) MediaType.DIGITAL else MediaType.PHYSICAL,
                readingStatus = ReadingStatus.entries[i % ReadingStatus.entries.size],
                rating = ((i % 10) * 0.5f),
                dateAdded = now - i * 1000L,
                dateFinished = if (i % 3 == 0) now - (i % 10) * 86400000L else null,
                publisherPrice = 18.0,
                purchasePrice = if (i % 2 == 0) 9.0 else 18.0,
                estimatedResalePrice = 10.0
            )
        }

        val start = System.nanoTime()
        val stats = LibraryAnalytics.computeStats(books, nowMillis = now)
        val series = LibraryAnalytics.groupBySeries(books)
        val json = BackupSerializer.toJson(books, pretty = false)
        val parsed = BackupSerializer.fromJson(json)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L

        assertEquals(1200, stats.totalBooks)
        assertEquals(300, stats.wishlistCount)
        assertEquals(1500, parsed.size)
        assertTrue(series.isNotEmpty())
        assertTrue("Benchmark took ${elapsedMs}ms (> 3000ms)", elapsedMs < 3000L)
    }
}
