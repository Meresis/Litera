package com.litera.app.domain.util

data class ParsedBookIdentifier(
    val isbn13: String? = null,
    val isbn10: String? = null,
    val asin: String? = null,
    val isAmazonUrl: Boolean = false
) {
    val isKindleAsin: Boolean
        get() = asin?.startsWith("B0") == true && isbn13 == null
}

object IsbnUtils {

    private val isbnLineRegex = Regex(
        pattern = """(?:ISBN(?:-?1[03])?\s*[:#]?\s*)([0-9XxOIl\s\-]{9,22})""",
        option = RegexOption.IGNORE_CASE
    )
    private val standalone13Regex = Regex("""\b(97[89][\d\-\s]{10,16}\d)\b""")
    private val standalone10Regex = Regex("""\b(\d[\d\-\s]{8,12}[\dXx])\b""")
    private val asinRegex = Regex("""^[A-Z0-9]{10}$""")
    private val amazonUrlAsinRegex = Regex(
        pattern = """(?:amazon\.[a-z.]{2,6}/(?:[^/?#\s]+/)?(?:dp|gp/product|gp/aw/d|gp/offer-listing|ebook/dp|product)/|[?&]asin=)([A-Z0-9]{10})(?:[/?#&\s]|$)""",
        option = RegexOption.IGNORE_CASE
    )

    fun sanitize(raw: String): String {
        return raw.trim()
            .uppercase()
            .replace(Regex("[^0-9X]"), "")
    }

    fun sanitizeAsin(raw: String): String {
        return raw.trim()
            .uppercase()
            .replace(Regex("[\\s-]"), "")
    }

    fun isValidAsin(raw: String): Boolean {
        if (raw.trim().contains(Regex("\\s"))) return false
        val clean = sanitizeAsin(raw)
        return asinRegex.matches(clean) && clean.any { it.isDigit() }
    }

    fun isKindleAsin(raw: String): Boolean {
        return extractAsin(raw)?.startsWith("B0") == true
    }

    fun extractAsinFromUrl(raw: String): String? {
        val match = amazonUrlAsinRegex.find(raw.trim()) ?: return null
        val code = match.groupValues[1].uppercase()
        return code.takeIf { asinRegex.matches(it) }
    }

    fun extractAsin(raw: String): String? {
        extractAsinFromUrl(raw)?.let { return it }
        if (raw.trim().contains(Regex("\\s"))) return null
        val clean = sanitizeAsin(raw)
        return clean.takeIf { asinRegex.matches(it) && it.any { ch -> ch.isDigit() } }
    }

    fun parseIdentifier(raw: String): ParsedBookIdentifier {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ParsedBookIdentifier()

        extractAsinFromUrl(trimmed)?.let { code ->
            return if (isValidIsbn10(code)) {
                ParsedBookIdentifier(
                    isbn13 = isbn10ToIsbn13(code),
                    isbn10 = code,
                    asin = code,
                    isAmazonUrl = true
                )
            } else {
                ParsedBookIdentifier(
                    asin = code,
                    isAmazonUrl = true
                )
            }
        }

        val numericClean = sanitize(trimmed)
        if (isValidIsbn13(numericClean)) {
            return ParsedBookIdentifier(
                isbn13 = numericClean,
                isbn10 = isbn13ToIsbn10(numericClean)
            )
        }
        if (isValidIsbn10(numericClean)) {
            return ParsedBookIdentifier(
                isbn13 = isbn10ToIsbn13(numericClean),
                isbn10 = numericClean
            )
        }

        if (!trimmed.contains(Regex("\\s"))) {
            val asinClean = sanitizeAsin(trimmed)
            if (asinRegex.matches(asinClean) && asinClean.any { it.isDigit() }) {
                return ParsedBookIdentifier(asin = asinClean)
            }
        }

        return ParsedBookIdentifier()
    }

    fun isValidIsbn13(raw: String): Boolean {
        val clean = sanitize(raw)
        if (clean.length != 13 || !clean.all { it.isDigit() }) return false
        if (!clean.startsWith("978") && !clean.startsWith("979")) return false
        val sum = clean.substring(0, 12).mapIndexed { index, c ->
            val digit = c - '0'
            if (index % 2 == 0) digit else digit * 3
        }.sum()
        val expectedCheck = (10 - (sum % 10)) % 10
        return (clean[12] - '0') == expectedCheck
    }

    fun isValidIsbn10(raw: String): Boolean {
        val clean = sanitize(raw)
        if (clean.length != 10) return false
        var sum = 0
        for (i in 0 until 9) {
            if (!clean[i].isDigit()) return false
            sum += (10 - i) * (clean[i] - '0')
        }
        val lastChar = clean[9]
        val lastValue = when {
            lastChar == 'X' -> 10
            lastChar.isDigit() -> lastChar - '0'
            else -> return false
        }
        sum += lastValue
        return sum % 11 == 0
    }

    fun isValidIsbn(raw: String): Boolean = isValidIsbn13(raw) || isValidIsbn10(raw)

    fun normalizeToIsbn13(raw: String): String? {
        val clean = sanitize(raw)
        return when {
            isValidIsbn13(clean) -> clean
            isValidIsbn10(clean) -> isbn10ToIsbn13(clean)
            else -> null
        }
    }

    fun isbn10ToIsbn13(isbn10: String): String? {
        val clean = sanitize(isbn10)
        if (!isValidIsbn10(clean)) return null
        val core = "978" + clean.substring(0, 9)
        val sum = core.mapIndexed { index, c ->
            val digit = c - '0'
            if (index % 2 == 0) digit else digit * 3
        }.sum()
        val check = (10 - (sum % 10)) % 10
        return core + check.toString()
    }

    fun isbn13ToIsbn10(isbn13: String): String? {
        val clean = sanitize(isbn13)
        if (!isValidIsbn13(clean) || !clean.startsWith("978")) return null
        val core = clean.substring(3, 12)
        var sum = 0
        for (i in 0 until 9) {
            sum += (10 - i) * (core[i] - '0')
        }
        val rem = (11 - (sum % 11)) % 11
        val checkChar = if (rem == 10) 'X' else ('0' + rem)
        return core + checkChar
    }

    /**
     * Extrait tous les ISBN-13 / ISBN-10 valides (validés par clé de contrôle) depuis un texte OCR brut.
     * Gère les confusions OCR courantes (O->0, I/l->1) uniquement sur les lignes explicitement préfixées "ISBN".
     */
    fun extractValidIsbnsFromText(rawText: String): List<String> {
        if (rawText.isBlank()) return emptyList()
        val results = linkedSetOf<String>()

        isbnLineRegex.findAll(rawText).forEach { match ->
            val candidateRaw = match.groupValues[1]
                .uppercase()
                .replace('O', '0')
                .replace('I', '1')
                .replace('L', '1')
            val clean = sanitize(candidateRaw)
            when {
                clean.length >= 13 -> {
                    val sub13 = clean.substring(0, 13)
                    if (isValidIsbn13(sub13)) results.add(sub13)
                }
                clean.length >= 10 -> {
                    val sub10 = clean.substring(0, 10)
                    if (isValidIsbn10(sub10)) {
                        results.add(isbn10ToIsbn13(sub10) ?: sub10)
                    }
                }
            }
        }

        standalone13Regex.findAll(rawText).forEach { match ->
            val clean = sanitize(match.groupValues[1])
            if (isValidIsbn13(clean)) results.add(clean)
        }

        standalone10Regex.findAll(rawText).forEach { match ->
            val clean = sanitize(match.groupValues[1])
            if (isValidIsbn10(clean)) {
                results.add(isbn10ToIsbn13(clean) ?: clean)
            }
        }

        return results.toList()
    }
}
