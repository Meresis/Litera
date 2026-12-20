package com.litera.app

import com.litera.app.data.backup.BackupSerializer
import com.litera.app.data.local.BookMappers.toEntity
import com.litera.app.data.local.BookQueryBuilder
import com.litera.app.data.remote.audiobookshelf.AbsLibraryItem
import com.litera.app.data.remote.audiobookshelf.AudiobookshelfSyncMapper
import com.litera.app.domain.model.*
import com.litera.app.domain.util.AudiobookCategoryNormalizer
import com.litera.app.domain.util.LibraryAnalytics
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files

class Lot2DataAndFinanceIntegrityTest {
    @Test fun csvJsonAndZipPreserveUnknownFields() {
        val books = BackupSerializer.fromCsv("""
            title;mediaType;physicalFormat;condition;bookCategory;digitalFormat;purchasePrice
            Inconnu;PHYSICAL;;;BOOK;;
            Cycle 001 QA — Tome 11;PHYSICAL;BROCHE;VERY_GOOD;BOOK;;10
            BD;PHYSICAL;BD_MANGA;;COMIC;;
            Orbite 1200;DIGITAL;BROCHE;VERY_GOOD;AUDIOBOOK;AUDIOBOOK;
        """.trimIndent())
        assertEquals(4, books.size)
        assertNull(books.first().physicalFormat)
        assertNull(books.last().condition)
        assertNull(books.last().physicalFormat)
        assertEquals(PhysicalFormat.BROCHE, books[1].physicalFormat)
        assertEquals(BookCondition.VERY_GOOD, books[1].condition)
        val json = BackupSerializer.toJson(books, pretty = false)
        assertTrue(json.contains("\"physicalFormat\":null"))
        assertTrue(json.contains("\"condition\":null"))
        val roundTrip = BackupSerializer.fromJson(json)
        assertEquals(books, roundTrip)
        val bytes = ByteArrayOutputStream()
        BackupSerializer.writeZipArchive(roundTrip, bytes)
        val dir = Files.createTempDirectory("litera-zip").toFile()
        try {
            assertEquals(books, BackupSerializer.readZipBundle(bytes.toByteArray().inputStream(), dir).books)
        } finally { dir.deleteRecursively() }
    }

    @Test fun legacyAbsentFieldsStayNull() {
        val book = BackupSerializer.fromJson("""{"schemaVersion":2,"books":[{"title":"Test"}]}""").single()
        assertNull(book.physicalFormat)
        assertNull(book.condition)
    }

    @Test fun filtersRequireMatchingMedia() {
        val sql = BookQueryBuilder.build(BookFilter(physicalFormat = PhysicalFormat.BROCHE), BookSort.entries.first()).sql
        assertTrue(sql.contains("books.mediaType = 'PHYSICAL' AND books.physicalFormat = ?"))
    }

    @Test fun digitalBooksCannotKeepPhysicalAttributes() {
        val book = Book(category = BookCategory.AUDIOBOOK, mediaType = MediaType.DIGITAL, digitalFormat = DigitalFormat.AUDIOBOOK)
        val normalized = AudiobookCategoryNormalizer.normalize(book)
        assertNull(normalized.condition)
        assertNull(normalized.physicalFormat)
        assertNull(book.toEntity().condition)
        assertNull(book.toEntity().physicalFormat)
    }

    @Test fun onlyConfirmedPurchasesAffectTotal() {
        val csv = "title;purchasePrice\n" + (1..900).joinToString("\n") { "Livre $it;10" }
        val purchases = BackupSerializer.fromCsv(csv)
        assertTrue(purchases.all { it.purchasePriceSource == PurchasePriceSource.CONFIRMED })
        val audio = List(100) {
            AudiobookshelfSyncMapper.mergeAbsItem(
                AbsLibraryItem(id = "abs-$it", title = "Audio $it"), null, null, null, null, null, null, null
            )
        }
        assertTrue(audio.all { it.purchasePrice == null && it.purchasePriceSource == PurchasePriceSource.UNKNOWN })
        val quick = Book(title = "Camus", publisherPrice = 7.60, purchasePriceSource = PurchasePriceSource.UNKNOWN)
        val stats = LibraryAnalytics.computeStats(purchases + audio + quick)
        assertEquals(9000.0, stats.totalPurchaseSpent, 0.001)
        assertEquals(900, stats.confirmedPurchaseCount)
        assertEquals(101, stats.unknownPurchasePriceCount + stats.estimatedPurchasePriceCount)
        assertEquals(1502.60, stats.estimatedAdditionalSpend, 0.01)
    }

    @Test fun estimatesDoNotGenerateSavings() {
        val estimate = Book(title = "A", publisherPrice = 30.0, purchasePrice = 12.0, purchasePriceSource = PurchasePriceSource.ESTIMATED)
        val restored = BackupSerializer.fromCsv(BackupSerializer.toCsv(listOf(estimate))).single()
        val stats = LibraryAnalytics.computeStats(listOf(restored))
        assertEquals(0.0, stats.totalSavings, 0.0)
        assertEquals(12.0, stats.estimatedAdditionalSpend, 0.0)
        assertEquals(1, stats.estimatedPurchasePriceCount)
    }
}
