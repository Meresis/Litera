package com.litera.app.data.remote

import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCondition
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.ResaleEstimate
import com.litera.app.domain.model.ResaleEstimateSourceKind
import com.litera.app.domain.repository.ResalePriceEstimator
import com.litera.app.domain.util.RetailPriceDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.floor
import kotlin.math.roundToInt

@Singleton
class ResalePriceEstimatorImpl @Inject constructor(
    private val googleBooksApi: GoogleBooksApi,
    private val okHttpClient: OkHttpClient
) : ResalePriceEstimator {

    private val shortTimeoutClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun estimateResalePrice(book: Book): ResaleEstimate {
        if (book.mediaType == MediaType.DIGITAL) {
            return ResaleEstimate(
                minPrice = 0.0,
                averagePrice = 0.0,
                maxPrice = 0.0,
                sourceDescription = "Livre numérique non revendable",
                sampleCount = 0,
                isResalable = false,
                sourceKind = ResaleEstimateSourceKind.DIGITAL_NOT_RESALABLE
            )
        }

        val baseNewPrice = book.publisherPrice?.takeIf { it > 0.0 }
            ?: collectCatalogNewPrices(book).takeIf { it.isNotEmpty() }?.let { computeMedian(it) }
            ?: RetailPriceDefaults.defaultRetailPrice(book)

        val listingPrices = collectUsedListingPrices(book)
        val filteredListings = UsedBookPriceExtractor.filterListingOutliers(
            rawPrices = listingPrices,
            publisherPrice = baseNewPrice,
            physicalFormat = book.physicalFormat
        )

        if (filteredListings.isNotEmpty()) {
            return computeFromListings(
                filteredPrices = filteredListings,
                retailPrice = baseNewPrice,
                physicalFormat = book.physicalFormat
            )
        }

        return computeAlgorithmicEstimate(
            baseRetailPrice = baseNewPrice,
            format = book.physicalFormat,
            condition = book.condition
        )
    }

    private suspend fun collectUsedListingPrices(book: Book): List<Double> = coroutineScope {
        val isbn = book.primaryIsbn
        if (isbn.isNullOrBlank()) return@coroutineScope emptyList()

        val urls = listOf(
            "https://www.chasse-aux-livres.fr/prix/$isbn",
            "https://www.abebooks.fr/servlet/SearchResults?isbn=$isbn",
            "https://www.recyclivre.com/recherche?q=$isbn",
            "https://www.momox-shop.fr/produits-C0/?fcIsSearch=1&searchparam=${URLEncoder.encode(isbn, StandardCharsets.UTF_8.toString())}"
        )

        urls.map { url ->
            async(Dispatchers.IO) {
                fetchAndExtractPrices(url)
            }
        }.flatMap { it.await() }
    }

    private fun fetchAndExtractPrices(url: String): List<Double> {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", "fr-FR,fr;q=0.9")
                .build()
            shortTimeoutClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val html = response.body?.string().orEmpty().take(250_000)
                UsedBookPriceExtractor.extractEuroPrices(html).take(12)
            }
        }.getOrDefault(emptyList())
    }

    private suspend fun collectCatalogNewPrices(book: Book): List<Double> = withContext(Dispatchers.IO) {
        val isbn = book.primaryIsbn
        val query = if (!isbn.isNullOrBlank()) "isbn:$isbn" else book.title
        if (query.isBlank()) return@withContext emptyList()

        runCatching {
            val response = googleBooksApi.searchVolumes(query, maxResults = 5)
            response.items.orEmpty().flatMap { item ->
                listOfNotNull(
                    item.saleInfo?.retailPrice?.amount,
                    item.saleInfo?.listPrice?.amount
                )
            }.filter { it in 1.0..300.0 }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val NON_COLLECTOR_RESALE_CAP_RATIO = 0.75

        fun computeMedian(values: List<Double>): Double {
            if (values.isEmpty()) return 0.0
            val sorted = values.sorted()
            val mid = sorted.size / 2
            return if (sorted.size % 2 == 1) {
                sorted[mid]
            } else {
                (sorted[mid - 1] + sorted[mid]) / 2.0
            }
        }

        fun computeFromListings(
            filteredPrices: List<Double>,
            retailPrice: Double? = null,
            physicalFormat: PhysicalFormat? = null
        ): ResaleEstimate {
            if (filteredPrices.isEmpty()) {
                return ResaleEstimate(
                    minPrice = 0.0,
                    averagePrice = 0.0,
                    maxPrice = 0.0,
                    sourceDescription = "Aucune annonce valide",
                    sampleCount = 0,
                    isResalable = false,
                    sourceKind = ResaleEstimateSourceKind.NO_LISTINGS
                )
            }
            val rawMedian = computeMedian(filteredPrices)
            val isCollector = physicalFormat == PhysicalFormat.COLLECTOR
            val maxCap = if (!isCollector && retailPrice != null && retailPrice > 0.0) {
                floorToHalfEuro(retailPrice * NON_COLLECTOR_RESALE_CAP_RATIO)
                    .coerceAtMost(retailPrice * NON_COLLECTOR_RESALE_CAP_RATIO)
            } else {
                Double.MAX_VALUE
            }

            val cappedMedian = roundToHalfEuro(rawMedian).coerceAtMost(maxCap)
            val min = roundToHalfEuro(filteredPrices.min()).coerceAtMost(cappedMedian)
            val max = roundToHalfEuro(filteredPrices.max()).coerceAtMost(maxCap).coerceAtLeast(cappedMedian)
            val count = filteredPrices.size
            val desc = "Médiane sur $count annonce${if (count > 1) "s" else ""} d'occasion"
            return ResaleEstimate(
                minPrice = min,
                averagePrice = cappedMedian,
                maxPrice = max,
                sourceDescription = desc,
                sampleCount = count,
                isResalable = true,
                sourceKind = ResaleEstimateSourceKind.LISTING_MEDIAN
            )
        }

        fun defaultRetailPrice(format: PhysicalFormat?): Double =
            RetailPriceDefaults.defaultRetailPrice(MediaType.PHYSICAL, format)

        fun computeAlgorithmicEstimate(
            baseRetailPrice: Double,
            format: PhysicalFormat?,
            condition: BookCondition?
        ): ResaleEstimate {
            val safeRetail = baseRetailPrice.coerceAtLeast(1.0)
            val conditionFactor = when (condition) {
                BookCondition.NEW -> 0.55
                BookCondition.VERY_GOOD -> 0.45
                BookCondition.GOOD -> 0.35
                BookCondition.FAIR -> 0.20
                null -> 0.45
            }
            val isCollector = format == PhysicalFormat.COLLECTOR
            val rawTarget = if (isCollector) safeRetail * conditionFactor * 1.15 else safeRetail * conditionFactor
            val cap = if (isCollector) {
                Double.MAX_VALUE
            } else {
                floorToHalfEuro(safeRetail * NON_COLLECTOR_RESALE_CAP_RATIO)
                    .coerceAtMost(safeRetail * NON_COLLECTOR_RESALE_CAP_RATIO)
            }

            val algoAvg = roundToHalfEuro(rawTarget.coerceAtLeast(0.5)).coerceAtMost(cap)
            val minPrice = roundToHalfEuro((algoAvg * 0.80).coerceAtLeast(0.5)).coerceAtMost(algoAvg)
            val maxPrice = roundToHalfEuro((algoAvg * 1.20).coerceAtLeast(algoAvg))
                .coerceAtMost(if (isCollector) roundToHalfEuro(safeRetail * 2.0) else cap)
                .coerceAtLeast(algoAvg)

            return ResaleEstimate(
                minPrice = minPrice,
                averagePrice = algoAvg,
                maxPrice = maxPrice,
                sourceDescription = "Décote marché FR (${(conditionFactor * 100).roundToInt()} % du neuf)",
                sampleCount = 0,
                isResalable = true,
                sourceKind = ResaleEstimateSourceKind.MARKET_DISCOUNT,
                conditionDiscountPercent = (conditionFactor * 100).roundToInt()
            )
        }

        private fun roundToHalfEuro(value: Double): Double {
            return (value * 2.0).roundToInt() / 2.0
        }

        private fun floorToHalfEuro(value: Double): Double {
            return floor(value * 2.0) / 2.0
        }
    }
}
