package com.litera.app.data.remote

import com.litera.app.domain.model.PhysicalFormat
import kotlin.math.abs
import kotlin.math.max

object UsedBookPriceExtractor {

    private val scriptBlockRegex = Regex("""<script\b[^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
    private val styleBlockRegex = Regex("""<style\b[^>]*>[\s\S]*?</style>""", RegexOption.IGNORE_CASE)
    private val jsonLdPriceRegex = Regex(
        """"price"\s*:\s*"?(\d{1,3}(?:[.,]\d{1,2})?)"?""",
        RegexOption.IGNORE_CASE
    )
    private val metaItemPropPriceRegex = Regex(
        """<meta\b[^>]*itemprop\s*=\s*"price"[^>]*content\s*=\s*"(\d{1,3}(?:[.,]\d{1,2})?)"[^>]*/?>""",
        RegexOption.IGNORE_CASE
    )
    private val euroPriceRegex = Regex("""\b(\d{1,3})[.,](\d{2})\s*€""")

    fun extractEuroPrices(html: String): List<Double> {
        if (html.isBlank()) return emptyList()
        val found = mutableListOf<Double>()

        scriptBlockRegex.findAll(html).forEach { block ->
            val scriptBody = block.groupValues[1]
            jsonLdPriceRegex.findAll(scriptBody).forEach { m ->
                m.groupValues[1].replace(',', '.').toDoubleOrNull()?.let { found.add(it) }
            }
        }

        metaItemPropPriceRegex.findAll(html).forEach { m ->
            m.groupValues[1].replace(',', '.').toDoubleOrNull()?.let { found.add(it) }
        }

        val visibleText = html
            .replace(scriptBlockRegex, " ")
            .replace(styleBlockRegex, " ")
            .replace(Regex("<[^>]+>"), " ")

        euroPriceRegex.findAll(visibleText).forEach { m ->
            val value = "${m.groupValues[1]}.${m.groupValues[2]}".toDoubleOrNull()
            if (value != null) found.add(value)
        }

        return found
    }

    fun filterListingOutliers(
        rawPrices: List<Double>,
        publisherPrice: Double? = null,
        physicalFormat: PhysicalFormat? = null
    ): List<Double> {
        val retailRef = publisherPrice?.takeIf { it > 0.0 }
            ?: ResalePriceEstimatorImpl.defaultRetailPrice(physicalFormat)
        val maxUpperBound = if (physicalFormat == PhysicalFormat.COLLECTOR) {
            max(retailRef * 4.0, 250.0)
        } else {
            // Exclusion stricte de toute annonce > 110 % du prix neuf éditeur
            retailRef * 1.10
        }

        // Rejette toute annonce < 0,50 € ou spéculative au-delà du plafond
        val bounded = rawPrices.filter { it >= 0.50 && it <= maxUpperBound }.sorted()
        if (bounded.size < 3) return bounded

        if (bounded.size == 3) {
            val median = bounded[1]
            return bounded.filter { abs(it - median) <= max(median * 0.65, 6.0) }
                .ifEmpty { listOf(median) }
        }

        val q1 = bounded[bounded.size / 4]
        val q3 = bounded[(bounded.size * 3) / 4]
        val iqr = q3 - q1
        val lower = (q1 - 1.5 * iqr).coerceAtLeast(0.50)
        val upper = q3 + 1.5 * iqr
        return bounded.filter { it in lower..upper }.ifEmpty { bounded }
    }
}
