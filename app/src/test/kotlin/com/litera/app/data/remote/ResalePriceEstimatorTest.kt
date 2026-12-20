package com.litera.app.data.remote

import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookCondition
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.util.LibraryAnalytics
import com.litera.app.domain.util.ResaleMarketplace
import com.litera.app.domain.util.ResaleUrlBuilder
import com.litera.app.domain.util.RetailPriceDefaults
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class ResalePriceEstimatorTest {

    @Test
    fun `filters extreme 0_01 and collector outliers`() {
        val raw = listOf(0.01, 0.99, 6.50, 7.00, 7.50, 8.00, 290.0)
        val filtered = UsedBookPriceExtractor.filterListingOutliers(
            rawPrices = raw,
            publisherPrice = 20.0,
            physicalFormat = PhysicalFormat.BROCHE
        )
        assertFalse(filtered.any { it <= 0.50 })
        assertFalse(filtered.any { it > 50.0 })
        assertEquals(listOf(6.50, 7.00, 7.50, 8.00), filtered)
    }

    @Test
    fun `extracts euro prices from html and computes real listing average`() {
        val html = """
            <div class="offer"><span itemprop="price" content="6.50">6,50 €</span></div>
            <div class="offer"><span>Occasion : 8,00 €</span></div>
            <script type="application/ld+json">{"price":"7.50"}</script>
            <div class="junk">0,01 €</div>
        """.trimIndent()

        val extracted = UsedBookPriceExtractor.extractEuroPrices(html)
        val filtered = UsedBookPriceExtractor.filterListingOutliers(extracted, publisherPrice = 18.0)
        val estimate = ResalePriceEstimatorImpl.computeFromListings(filtered)

        assertEquals(3, estimate.sampleCount)
        assertEquals(6.5, estimate.minPrice, 0.01)
        assertEquals(7.5, estimate.averagePrice, 0.01)
        assertEquals(8.0, estimate.maxPrice, 0.01)
        assertTrue(estimate.sourceDescription.contains("3 annonces"))
    }

    @Test
    fun `computes algorithmic fallback range when no listings exist`() {
        val estimate = ResalePriceEstimatorImpl.computeAlgorithmicEstimate(
            baseRetailPrice = 22.0,
            format = PhysicalFormat.RELIE,
            condition = BookCondition.VERY_GOOD
        )
        assertEquals(0, estimate.sampleCount)
        assertTrue(estimate.minPrice <= estimate.averagePrice)
        assertTrue(estimate.averagePrice <= estimate.maxPrice)
    }

    @Test
    fun `builds urls for the 5 marketplaces without rakuten`() {
        val names = ResaleMarketplace.entries.map { it.name.lowercase() }
        assertFalse(names.any { it.contains("rakuten") })
        assertEquals(5, ResaleMarketplace.entries.size)

        val book = Book(
            isbn13 = "9782070368228",
            title = "L'Étranger",
            authors = listOf("Albert Camus"),
            mediaType = MediaType.PHYSICAL
        )
        assertTrue(ResaleUrlBuilder.buildUrl(ResaleMarketplace.VINTED, book).contains("9782070368228"))
        assertTrue(ResaleUrlBuilder.buildUrl(ResaleMarketplace.LEBONCOIN, book).contains("leboncoin.fr"))
        assertEquals("https://www.momox.fr/offer/9782070368228", ResaleUrlBuilder.buildUrl(ResaleMarketplace.MOMOX, book))
        assertTrue(ResaleUrlBuilder.buildUrl(ResaleMarketplace.RECYCLIVRE, book).contains("recyclivre.com"))
        assertTrue(ResaleUrlBuilder.buildUrl(ResaleMarketplace.CHASSE_AUX_LIVRES, book).contains("chasse-aux-livres.fr"))
    }

    @Test
    fun `speculative listings are rejected and median is capped below 75 percent of retail price`() {
        val retail = 19.90
        val speculativeListings = listOf(4.5, 5.0, 6.0, 85.0, 120.0)
        val filtered = UsedBookPriceExtractor.filterListingOutliers(
            rawPrices = speculativeListings,
            publisherPrice = retail,
            physicalFormat = PhysicalFormat.BROCHE
        )

        // 85.0 et 120.0 dépassent 110 % de 19,90 € et doivent être exclues
        assertEquals(listOf(4.5, 5.0, 6.0), filtered)

        val estimate = ResalePriceEstimatorImpl.computeFromListings(
            filteredPrices = filtered,
            retailPrice = retail,
            physicalFormat = PhysicalFormat.BROCHE
        )
        assertEquals(5.0, estimate.averagePrice, 0.01)
        assertTrue(estimate.averagePrice <= retail * 0.75)

        // Même si des annonces légitimes frôlent 100 % du prix neuf, cap absolu <= 75 %
        val nearRetail = UsedBookPriceExtractor.filterListingOutliers(
            rawPrices = listOf(18.0, 19.0, 20.0),
            publisherPrice = retail,
            physicalFormat = PhysicalFormat.BROCHE
        )
        val cappedEstimate = ResalePriceEstimatorImpl.computeFromListings(
            filteredPrices = nearRetail,
            retailPrice = retail,
            physicalFormat = PhysicalFormat.BROCHE
        )
        assertTrue(cappedEstimate.averagePrice <= retail * 0.75)
        assertTrue(cappedEstimate.maxPrice <= retail * 0.75)
    }

    @Test
    fun `digital books always return zero resale price and algorithmic discount matches condition table`() = runBlocking {
        val dummyGoogleApi = Retrofit.Builder()
            .baseUrl("https://www.googleapis.com/books/v1/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GoogleBooksApi::class.java)
        val estimator = ResalePriceEstimatorImpl(dummyGoogleApi, OkHttpClient())

        val kindleBook = Book(
            title = "Ebook Kindle",
            mediaType = MediaType.DIGITAL,
            publisherPrice = 9.99,
            asin = "B08XYZ1234"
        )
        val digitalEstimate = estimator.estimateResalePrice(kindleBook)
        assertEquals(0.0, digitalEstimate.averagePrice, 0.001)
        assertFalse(digitalEstimate.isResalable)

        val newEst = ResalePriceEstimatorImpl.computeAlgorithmicEstimate(20.0, PhysicalFormat.BROCHE, BookCondition.NEW)
        val veryGoodEst = ResalePriceEstimatorImpl.computeAlgorithmicEstimate(20.0, PhysicalFormat.BROCHE, BookCondition.VERY_GOOD)
        val goodEst = ResalePriceEstimatorImpl.computeAlgorithmicEstimate(20.0, PhysicalFormat.BROCHE, BookCondition.GOOD)
        val fairEst = ResalePriceEstimatorImpl.computeAlgorithmicEstimate(20.0, PhysicalFormat.BROCHE, BookCondition.FAIR)

        assertEquals(11.0, newEst.averagePrice, 0.01)
        assertEquals(9.0, veryGoodEst.averagePrice, 0.01)
        assertEquals(7.0, goodEst.averagePrice, 0.01)
        assertEquals(4.0, fairEst.averagePrice, 0.01)
    }

    @Test
    fun `retail price defaults and stats savings computation work properly`() {
        assertEquals(8.50, RetailPriceDefaults.defaultRetailPrice(MediaType.PHYSICAL, PhysicalFormat.POCHE), 0.01)
        assertEquals(19.90, RetailPriceDefaults.defaultRetailPrice(MediaType.PHYSICAL, PhysicalFormat.BROCHE), 0.01)
        assertEquals(24.90, RetailPriceDefaults.defaultRetailPrice(MediaType.PHYSICAL, PhysicalFormat.RELIE), 0.01)
        assertEquals(14.50, RetailPriceDefaults.defaultRetailPrice(MediaType.PHYSICAL, PhysicalFormat.BD_MANGA, BookCategory.COMIC, listOf("BD")), 0.01)
        assertEquals(7.20, RetailPriceDefaults.defaultRetailPrice(MediaType.PHYSICAL, PhysicalFormat.BD_MANGA, BookCategory.COMIC, listOf("Manga"), "Naruto", "Kana"), 0.01)
        assertEquals(9.99, RetailPriceDefaults.defaultRetailPrice(MediaType.DIGITAL, null, BookCategory.BOOK), 0.01)

        val books = listOf(
            Book(title = "Poche neuf sans prix API", physicalFormat = PhysicalFormat.POCHE, readingStatus = ReadingStatus.READ, purchaseType = PurchaseType.NEW),
            Book(title = "Broché occasion", physicalFormat = PhysicalFormat.BROCHE, publisherPrice = 20.0, purchasePrice = 6.0, readingStatus = ReadingStatus.TO_READ, purchaseType = PurchaseType.USED),
            Book(title = "Livre offert", physicalFormat = PhysicalFormat.RELIE, publisherPrice = 25.0, purchasePrice = 0.0, readingStatus = ReadingStatus.TO_READ, purchaseType = PurchaseType.GIFT)
        )
        val stats = LibraryAnalytics.computeStats(books)
        assertEquals(8.50 + 20.0 + 25.0, stats.totalPublisherValue, 0.01)
        assertEquals(8.50 + 6.0 + 0.0, stats.totalPurchaseSpent + stats.estimatedAdditionalSpend, 0.01)
        assertEquals(6.0, stats.totalPurchaseSpent, 0.01)
        assertEquals(8.50, stats.estimatedAdditionalSpend, 0.01)
        assertEquals(2, stats.confirmedPurchaseCount)
        assertEquals(1, stats.unknownPurchasePriceCount)
        assertEquals((8.50 + 20.0 + 25.0) - (8.50 + 6.0), stats.totalSavings, 0.01)
    }

    @Test
    fun `amazon webview detection supports mobile product urls and dom title fallback`() {
        assertTrue(AmazonHtmlParser.isAmazonProductUrl("https://www.amazon.fr/gp/aw/d/207036822X?ref=sr_1_1"))
        assertTrue(AmazonHtmlParser.isAmazonProductUrl("https://www.amazon.fr/gp/product/B09XYZ1234/ref=ox_sc"))
        assertTrue(AmazonHtmlParser.isAmazonProductUrl("https://amzn.eu/d/abc1234"))

        val mobileJson = """
            {
              "url": "https://www.amazon.fr/gp/aw/d/207036822X?psc=1",
              "asin": "207036822X",
              "isProductPage": true,
              "title": "L'Étranger : Amazon.fr: Livres",
              "authors": ["Albert Camus"],
              "description": "Un roman culte.",
              "coverUrl": "https://images-eu.ssl-images-amazon.com/images/I/example.jpg",
              "bullets": "Éditeur : Gallimard • Broché : 192 pages",
              "priceText": "7,90 €",
              "formatText": "Poche"
            }
        """.trimIndent()

        val parsed = AmazonHtmlParser.parseWebViewJson(mobileJson)
        assertNotNull(parsed)
        assertEquals("L'Étranger", parsed!!.title)
        assertEquals("207036822X", parsed.asin)
        assertEquals(7.90, parsed.publisherPrice ?: 0.0, 0.01)
    }
}
