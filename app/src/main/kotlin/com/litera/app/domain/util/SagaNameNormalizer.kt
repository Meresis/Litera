package com.litera.app.domain.util

import java.text.Normalizer
import java.util.Locale

data class ExtractedSeries(
    val seriesName: String,
    val volumeNumber: Double? = null
)

object SagaNameNormalizer {

    private val trailingDelimiterRegex = Regex("""[\s\-–—:,;/|(\[]+$""")
    private val parenVolRegex = Regex(
        """^(.*?)\s*\((?:tome|tom|t\.?|vol\.?|volume|livre|n[°o]?|#)\s*(\d+(?:[.,]\d+)?)(?:\s*/\s*\d+)?\)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val trailingVolRegex = Regex(
        """^(.*?)(?:[\s,;:\-–—]+)(?:tome|tom|t\.?|vol\.?|volume|livre|book|part|épisode|episode|#)\s*(\d+(?:[.,]\d+)?)\s*(?:[:\-–—].*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val standalonePrefixVolRegex = Regex(
        """^(.*?)\s+(?:tome|t\.|vol\.|volume)\s*(\d+(?:[.,]\d+)?)\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val trailingBareNumberRegex = Regex(
        """^(.*?)\s*[,\-–—:]\s*(\d{1,3}(?:[.,]\d)?)\s*(?:[:\-–—].*)?$"""
    )
    private val seriesColonPrefixRegex = Regex(
        """^(?:série|serie|saga)\s*:\s*([^,\-–—]+?)(?:\s*[,(\-–—]+\s*(?:tome|t\.?|vol\.?|#)?\s*(\d+(?:[.,]\d+)?)\)?)?$""",
        RegexOption.IGNORE_CASE
    )

    fun normalizeKey(name: String): String {
        val decomposed = Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
        val withoutAccents = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        return withoutAccents
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
    }

    fun formatDurationMinutes(minutes: Int?): String? {
        if (minutes == null || minutes <= 0) return null
        val hours = minutes / 60
        val mins = minutes % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins.toString().padStart(2, '0')}min"
            hours > 0 -> "${hours}h"
            else -> "${mins}min"
        }
    }

    fun formatVolumeLabel(volume: Double?): String? {
        if (volume == null) return null
        return if (volume % 1.0 == 0.0) {
            "Tome ${volume.toInt()}"
        } else {
            "Tome $volume"
        }
    }

    fun extractSeriesFromTitle(title: String, subtitle: String? = null): ExtractedSeries? {
        val candidates = listOfNotNull(
            title.trim().takeIf { it.isNotEmpty() },
            subtitle?.trim()?.takeIf { it.isNotEmpty() },
            listOfNotNull(
                title.trim().takeIf { it.isNotEmpty() },
                subtitle?.trim()?.takeIf { it.isNotEmpty() }
            ).joinToString(" : ").takeIf { it.contains(" : ") }
        )

        for (raw in candidates) {
            seriesColonPrefixRegex.find(raw)?.let { m ->
                val series = cleanSeriesName(m.groupValues[1])
                val vol = parseVol(m.groupValues.getOrNull(2))
                if (series.length >= 2) {
                    return ExtractedSeries(series, vol)
                }
            }
            parenVolRegex.find(raw)?.let { m ->
                val series = cleanSeriesName(m.groupValues[1])
                val vol = parseVol(m.groupValues[2])
                if (series.length >= 2 && vol != null) {
                    return ExtractedSeries(series, vol)
                }
            }
            trailingVolRegex.find(raw)?.let { m ->
                val series = cleanSeriesName(m.groupValues[1])
                val vol = parseVol(m.groupValues[2])
                if (series.length >= 2 && vol != null) {
                    return ExtractedSeries(series, vol)
                }
            }
            standalonePrefixVolRegex.find(raw)?.let { m ->
                val series = cleanSeriesName(m.groupValues[1])
                val vol = parseVol(m.groupValues[2])
                if (series.length >= 2 && vol != null) {
                    return ExtractedSeries(series, vol)
                }
            }
            trailingBareNumberRegex.find(raw)?.let { m ->
                val series = cleanSeriesName(m.groupValues[1])
                val vol = parseVol(m.groupValues[2])
                if (series.length >= 2 && vol != null && vol in 1.0..200.0) {
                    return ExtractedSeries(series, vol)
                }
            }
        }
        return null
    }

    fun cleanSeriesName(raw: String): String {
        return raw.trim()
            .replace(Regex("""^(?:série|serie|saga)\s*:\s*""", RegexOption.IGNORE_CASE), "")
            .replace(trailingDelimiterRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun parseVol(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        return raw.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 && it < 1000.0 }
    }
}
