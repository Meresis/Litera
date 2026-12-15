package com.litera.app.domain.util

import java.text.Normalizer

object DescriptionSanitizer {

    private val technicalMarkers = listOf(
        "code a barre",
        "code a barres",
        "code-barres",
        "code barre",
        "depot legal",
        "notice redigee",
        "couv. ill.",
        "bibliogr.",
        "la couv. porte en plus",
        "trad. de",
        "glossaire",
        "ean 13",
        "ean13",
        "isbn ",
        "issn "
    )

    private val shortPrefixRegex = Regex("""^(dl\s+\d{4}|ean\b|isbn\b|index\.)""", RegexOption.IGNORE_CASE)

    private val namedEntities = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to " ",
        "eacute" to "é",
        "egrave" to "è",
        "ecirc" to "ê",
        "euml" to "ë",
        "agrave" to "à",
        "acirc" to "â",
        "auml" to "ä",
        "ucirc" to "û",
        "ugrave" to "ù",
        "uuml" to "ü",
        "ocirc" to "ô",
        "ouml" to "ö",
        "icirc" to "î",
        "iuml" to "ï",
        "ccedil" to "ç",
        "oelig" to "œ",
        "aelig" to "æ",
        "Eacute" to "É",
        "Egrave" to "È",
        "Ecirc" to "Ê",
        "Euml" to "Ë",
        "Agrave" to "À",
        "Acirc" to "Â",
        "Ccedil" to "Ç",
        "OElig" to "Œ",
        "laquo" to "«",
        "raquo" to "»",
        "rsquo" to "’",
        "lsquo" to "‘",
        "ldquo" to "“",
        "rdquo" to "”",
        "ndash" to "–",
        "mdash" to "—",
        "hellip" to "…",
        "euro" to "€"
    )

    private val numericDecimalEntityRegex = Regex("""&#(\d{1,6});""")
    private val numericHexEntityRegex = Regex("""&#x([0-9a-fA-F]{1,6});""")
    private val namedEntityRegex = Regex("""&([a-zA-Z]{2,10});""")

    fun decodeHtmlEntities(input: String): String {
        var current = input
        repeat(2) {
            current = numericDecimalEntityRegex.replace(current) { match ->
                val code = match.groupValues[1].toIntOrNull()
                if (code != null && code in 32..0x10FFFF) {
                    String(Character.toChars(code))
                } else {
                    match.value
                }
            }
            current = numericHexEntityRegex.replace(current) { match ->
                val code = match.groupValues[1].toIntOrNull(16)
                if (code != null && code in 32..0x10FFFF) {
                    String(Character.toChars(code))
                } else {
                    match.value
                }
            }
            current = namedEntityRegex.replace(current) { match ->
                namedEntities[match.groupValues[1]] ?: match.value
            }
        }
        return current
    }

    fun sanitizeOrNull(raw: String?): String? {
        if (raw.isNullOrBlank()) return null

        val decoded = decodeHtmlEntities(raw)
        val cleaned = decoded
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        if (cleaned.length < 40) return null
        if (shortPrefixRegex.containsMatchIn(cleaned)) return null

        val normalized = stripAccents(cleaned.lowercase())
        if (technicalMarkers.any { marker -> normalized.contains(marker) }) {
            return null
        }
        if (normalized.matches(Regex("""^[\d\s\-./,:;()]+$"""))) return null

        return cleaned
    }

    private fun stripAccents(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }
}
