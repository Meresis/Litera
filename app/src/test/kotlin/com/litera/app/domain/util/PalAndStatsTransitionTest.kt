package com.litera.app.domain.util

import com.litera.app.domain.model.Book
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class PalAndStatsTransitionTest {

    @Test
    fun `wishlist books are excluded from owned counts and financial totals until purchased`() {
        val owned = Book(
            id = "owned-1",
            title = "Livre possédé",
            mediaType = MediaType.PHYSICAL,
            readingStatus = ReadingStatus.TO_READ,
            publisherPrice = 20.0,
            purchasePrice = 12.0,
            estimatedResalePrice = 9.0
        )
        val wishlist = Book(
            id = "wish-1",
            title = "Livre à acheter",
            mediaType = MediaType.PHYSICAL,
            readingStatus = ReadingStatus.WISHLIST,
            publisherPrice = 24.0,
            purchasePrice = null,
            estimatedResalePrice = 11.0
        )

        val beforeStats = LibraryAnalytics.computeStats(listOf(owned, wishlist))
        assertEquals(1, beforeStats.totalBooks)
        assertEquals(1, beforeStats.toReadCount)
        assertEquals(1, beforeStats.wishlistCount)
        assertEquals(20.0, beforeStats.totalPublisherValue, 0.01)
        assertEquals(12.0, beforeStats.totalPurchaseSpent, 0.01)
        assertEquals(9.0, beforeStats.totalEstimatedResale, 0.01)

        // Transition "Acheté ! Ajouter à ma bibliothèque" -> TO_READ avec prix d'occasion payé
        val purchased = wishlist.copy(
            readingStatus = ReadingStatus.TO_READ,
            physicalFormat = PhysicalFormat.POCHE,
            purchaseType = PurchaseType.USED,
            purchasePrice = 6.0
        )

        val afterStats = LibraryAnalytics.computeStats(listOf(owned, purchased))
        assertEquals(2, afterStats.totalBooks)
        assertEquals(2, afterStats.toReadCount)
        assertEquals(0, afterStats.wishlistCount)
        assertEquals(44.0, afterStats.totalPublisherValue, 0.01)
        assertEquals(18.0, afterStats.totalPurchaseSpent, 0.01)
        assertEquals(26.0, afterStats.totalSavings, 0.01)
        assertEquals(20.0, afterStats.totalEstimatedResale, 0.01)
    }
}
