package com.litera.app.ui.screens.bookdetail

import androidx.sqlite.db.SupportSQLiteDatabase
import com.litera.app.di.DatabaseModule
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.ResaleEstimate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class ManualAmazonPriceOnlyRefreshTest {

    @Test
    fun `isMetadataProtected is true for manual, Amazon and ISBN-less books and false for scanned ISBN books`() {
        val manualOrAmazonWithIsbn = Book(
            title = "Titre personnalisé",
            isbn13 = "9782290391174",
            metadataLocked = true
        )
        assertTrue(manualOrAmazonWithIsbn.isMetadataProtected)

        val noIsbnBook = Book(
            title = "Ebook Kindle sans ISBN",
            asin = "B08XYZ1234",
            metadataLocked = false
        )
        assertTrue(noIsbnBook.isMetadataProtected)

        val scannedBook = Book(
            title = "Livre scanné",
            isbn13 = "9782290391174",
            metadataLocked = false
        )
        assertFalse(scannedBook.isMetadataProtected)
    }

    @Test
    fun `applyPriceOnlyRefresh updates prices without altering any manual or Amazon metadata`() {
        val original = Book(
            id = "book-amazon-1",
            isbn13 = "9782070368228",
            asin = "207036822X",
            title = "Mon titre vérifié Amazon",
            subtitle = "Sous-titre exact",
            authors = listOf("Albert Camus"),
            publisher = "Folio",
            publishedYear = 2020,
            pageCount = 192,
            description = "Résumé saisi manuellement.",
            coverUrl = "https://amazon.example/cover.jpg",
            localCoverPath = "/storage/covers/custom.jpg",
            genres = listOf("Classique"),
            seriesName = "Ma Saga Perso",
            seriesVolume = 1.0,
            mediaType = MediaType.PHYSICAL,
            physicalFormat = PhysicalFormat.POCHE,
            location = "Classiques",
            category = BookCategory.BOOK,
            publisherPrice = 8.50,
            estimatedResalePrice = 4.00,
            metadataLocked = true
        )

        val estimate = ResaleEstimate(
            minPrice = 3.0,
            averagePrice = 4.5,
            maxPrice = 5.5,
            sourceDescription = "Médiane sur 3 annonces",
            sampleCount = 3,
            isResalable = true,
            updatedAt = 123456789L
        )

        // Prix candidat cohérent pour Poche (8.90 €)
        val refreshedCoherent = BookDetailViewModel.applyPriceOnlyRefresh(
            current = original,
            candidateRetailPrice = 8.90,
            resaleEstimate = estimate
        )
        assertEquals(original.title, refreshedCoherent.title)
        assertEquals(original.subtitle, refreshedCoherent.subtitle)
        assertEquals(original.authors, refreshedCoherent.authors)
        assertEquals(original.publisher, refreshedCoherent.publisher)
        assertEquals(original.description, refreshedCoherent.description)
        assertEquals(original.coverUrl, refreshedCoherent.coverUrl)
        assertEquals(original.localCoverPath, refreshedCoherent.localCoverPath)
        assertEquals(original.genres, refreshedCoherent.genres)
        assertEquals(original.seriesName, refreshedCoherent.seriesName)
        assertEquals(original.location, refreshedCoherent.location)
        assertEquals(8.90, refreshedCoherent.publisherPrice ?: 0.0, 0.01)
        assertEquals(4.50, refreshedCoherent.estimatedResalePrice ?: 0.0, 0.01)

        // Prix candidat incohérent pour Poche (24.90 €) : conserve l'ancien prix cohérent (8.50 €)
        val refreshedIncoherent = BookDetailViewModel.applyPriceOnlyRefresh(
            current = original,
            candidateRetailPrice = 24.90,
            resaleEstimate = estimate
        )
        assertEquals(8.50, refreshedIncoherent.publisherPrice ?: 0.0, 0.01)

        // En numérique, le prix de revente est forcé à 0.0 tout en préservant les métadonnées
        val digitalManual = original.copy(
            mediaType = MediaType.DIGITAL,
            physicalFormat = null,
            publisherPrice = 9.99,
            estimatedResalePrice = 5.0
        )
        val refreshedDigital = BookDetailViewModel.applyPriceOnlyRefresh(
            current = digitalManual,
            candidateRetailPrice = null,
            resaleEstimate = null
        )
        assertEquals(9.99, refreshedDigital.publisherPrice ?: 0.0, 0.01)
        assertEquals(0.0, refreshedDigital.estimatedResalePrice ?: -1.0, 0.001)
        assertEquals(digitalManual.title, refreshedDigital.title)
    }

    @Test
    fun `MIGRATION_4_5 adds metadataLocked column cleanly`() {
        val executed = mutableListOf<String>()
        val db = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java)
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executed.add(args[0].toString())
            }
            when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                java.lang.Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                else -> null
            }
        } as SupportSQLiteDatabase

        DatabaseModule.MIGRATION_4_5.migrate(db)
        assertTrue(executed.any { it.contains("ADD COLUMN `metadataLocked` INTEGER NOT NULL DEFAULT 0") })
    }
}
