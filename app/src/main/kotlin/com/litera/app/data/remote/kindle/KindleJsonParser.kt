package com.litera.app.data.remote.kindle

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.litera.app.domain.model.KindleScrapedBook
import com.litera.app.domain.model.KindleSource
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.SagaNameNormalizer

data class CleanedBookIdentity(
    val title: String,
    val author: String?
)

object KindleJsonParser {

    private val contentIdRegex = Regex("""^[A-Z0-9][A-Z0-9_-]{3,63}$""")
    private val fileExtRegex = Regex("""\.(?:epub|pdf|mobi|azw3?|kfx|docx?|txt|rtf|html?)$""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""\s+""")
    private val bracketTagRegex = Regex("""\[[^\]]*]""")
    private val parenEditionNoiseRegex = Regex(
        """\(\s*(?:french edition|édition française|edition francaise|format kindle|kindle edition|epub|pdf|mobi|azw3?|ebook|unabridged|version intégrale|version integrale|french|français|francais|retail|libgen|z-lib(?:rary)?|copy|copie|v\d+(?:\.\d+)?|\d{1,2})\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val inlineFormatTagRegex = Regex("""\b(?:epub|pdf|mobi|azw3)\b\s*$""", RegexOption.IGNORE_CASE)
    private val decimalDotRegex = Regex("""(?<=\d)\.(?=\d)""")
    private val volumeSuffixRegex = Regex("""^(?:tome|vol(?:ume)?|livre|part(?:ie)?|book|cycle|épisode|episode|saison|\d+)\b""", RegexOption.IGNORE_CASE)
    private val emailRegex = Regex("""[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,}""", RegexOption.IGNORE_CASE)
    private val noiseAuthors = setOf(
        "unknown", "unknown author", "inconnu", "inconnue", "auteur inconnu",
        "sans auteur", "no author", "calibre", "kindle", "amazon",
        "n/a", "na", "none", "user", "admin", "owner", "utilisateur", "send to kindle"
    )
    private val nonAuthorStartWords = setOf(
        "le", "la", "les", "un", "une", "des", "du", "de", "d", "l",
        "the", "a", "an", "tome", "vol", "volume", "livre", "book", "part", "partie",
        "cycle", "saga", "trilogie", "intégrale", "integrale", "chapitre", "chroniques",
        "légendes", "legendes", "histoire", "guide", "manuel", "secrets", "secret"
    )
    private val lowercaseTitleWords = setOf(
        "a", "à", "an", "and", "au", "aux", "avec", "d", "dans", "de", "des", "du",
        "en", "et", "for", "in", "l", "la", "le", "les", "of", "on", "ou", "par",
        "pour", "sans", "sur", "the", "to", "un", "une"
    )

    fun sanitizeKindleContentId(raw: String?): String? {
        val cleaned = raw?.trim()?.uppercase()?.replace(Regex("""[^A-Z0-9_-]"""), "") ?: return null
        return cleaned.takeIf { contentIdRegex.matches(it) }
    }

    /**
     * Nettoie un couple brut (titre, auteur) provenant d'un Document Personnel (EPUB/PDF) :
     * - supprime les extensions (.epub, .pdf, .mobi, .azw3, .txt...)
     * - remplace les underscores (_) et points séparateurs par des espaces
     * - supprime les balises/mentions parasites ([EPUB], (French Edition), (Z-Library), (v2)...)
     * - filtre les auteurs emails / génériques (calibre, unknown...)
     * - extrait Auteur et Titre si le titre suit un schéma « Auteur - Titre » ou « Titre - Auteur »
     * - applique une casse propre si tout est en minuscules ou tout en majuscules
     */
    fun cleanBookTitleAndAuthor(rawTitle: String, rawAuthor: String? = null): CleanedBookIdentity {
        var cleanedAuthor = rawAuthor
            ?.let { stripNoiseFromField(it, allowEmptyOnNoiseAuthor = true) }
            ?.let { normalizeAuthorString(it) }
            ?.takeIf { it.isNotBlank() }

        var title = stripNoiseFromField(rawTitle, allowEmptyOnNoiseAuthor = false)
        if (!title.contains(' ') && title.count { it == '-' } >= 2) {
            title = title.replace('-', ' ').replace(multiSpaceRegex, " ").trim()
        }

        if (title.isNotBlank()) {
            val splitParts = title.split(Regex("""\s+[–—-]\s+|\s+\|\s+"""), limit = 2)
                .map { it.trim(' ', '-', '_', '–', '—') }
            if (splitParts.size == 2 && splitParts[0].isNotBlank() && splitParts[1].isNotBlank()) {
                val left = splitParts[0]
                val right = splitParts[1]
                val normAuthor = cleanedAuthor?.let { SagaNameNormalizer.normalizeKey(it) }

                if (!normAuthor.isNullOrBlank()) {
                    val normLeft = SagaNameNormalizer.normalizeKey(left)
                    val normRight = SagaNameNormalizer.normalizeKey(right)
                    when {
                        normLeft == normAuthor -> title = right
                        normRight == normAuthor -> title = left
                    }
                } else if (!volumeSuffixRegex.containsMatchIn(right)) {
                    val leftIsAuthor = looksLikeAuthorName(left)
                    val rightIsAuthor = looksLikeAuthorName(right)
                    when {
                        leftIsAuthor && !rightIsAuthor -> {
                            cleanedAuthor = normalizeAuthorString(left)
                            title = right
                        }
                        rightIsAuthor && !leftIsAuthor -> {
                            title = left
                            cleanedAuthor = normalizeAuthorString(right)
                        }
                        leftIsAuthor && rightIsAuthor -> {
                            cleanedAuthor = normalizeAuthorString(left)
                            title = right
                        }
                    }
                }
            }
        }

        val finalTitle = normalizeDisplayCase(title.replace(multiSpaceRegex, " ").trim())
        val finalAuthor = cleanedAuthor?.let { normalizeDisplayCase(it) }?.takeIf { it.isNotBlank() }
        return CleanedBookIdentity(title = finalTitle, author = finalAuthor)
    }

    fun cleanTitleForMetadataSearch(rawTitle: String): String {
        return cleanBookTitleAndAuthor(rawTitle, null).title
    }

    fun cleanAuthorForMetadataSearch(rawAuthor: String): String {
        return cleanBookTitleAndAuthor("Placeholder", rawAuthor).author.orEmpty()
    }

    fun cleanKindleTitle(rawTitle: String, source: KindleSource): String {
        return if (source == KindleSource.KINDLE_PDOC) {
            cleanBookTitleAndAuthor(rawTitle, null).title
        } else {
            rawTitle.replace(multiSpaceRegex, " ")
                .let { s ->
                    var cur = s
                    repeat(2) { cur = cur.replace(fileExtRegex, "").trim() }
                    cur.replace('_', ' ').replace(multiSpaceRegex, " ").trim(' ', '-', '_', '–', '—').trim()
                }
        }
    }

    private fun stripNoiseFromField(raw: String, allowEmptyOnNoiseAuthor: Boolean): String {
        var value = raw.replace(multiSpaceRegex, " ").trim()
        if (value.isEmpty()) return ""
        if (allowEmptyOnNoiseAuthor && (emailRegex.containsMatchIn(value) || value.contains("http", ignoreCase = true) || value.contains("www.", ignoreCase = true))) {
            return ""
        }
        value = emailRegex.replace(value, " ")
        repeat(2) {
            value = value.replace(fileExtRegex, "").trim()
        }
        value = value.replace('_', ' ')
        value = value.replace(bracketTagRegex, " ")
        value = value.replace(parenEditionNoiseRegex, " ")
        value = value.replace(Regex("""\(\s*\)|\[\s*]"""), " ")
        value = replaceDotSeparators(value)
        value = value.replace(inlineFormatTagRegex, " ")
        value = value.replace(multiSpaceRegex, " ").trim(' ', '-', '_', '–', '—', ':', ';', ',').trim()
        if (allowEmptyOnNoiseAuthor && value.lowercase() in noiseAuthors) return ""
        return value
    }

    private fun replaceDotSeparators(input: String): String {
        if (!input.contains('.')) return input
        val out = StringBuilder(input.length)
        input.forEachIndexed { idx, ch ->
            if (ch != '.') {
                out.append(ch)
            } else {
                val isDecimal = decimalDotRegex.find(input, (idx - 1).coerceAtLeast(0))?.range?.contains(idx) == true
                val prev = input.getOrNull(idx - 1)
                val prev2 = input.getOrNull(idx - 2)
                val next = input.getOrNull(idx + 1)
                val isUpperInitial = prev != null && prev.isUpperCase() &&
                    (prev2 == null || prev2 == ' ' || prev2 == '.') &&
                    (next == null || next == ' ' || next == '.' || next.isUpperCase())
                if (isDecimal || isUpperInitial) {
                    out.append('.')
                } else {
                    out.append(' ')
                }
            }
        }
        return out.toString()
    }

    private fun normalizeAuthorString(cleaned: String): String? {
        val list = splitAuthorList(cleaned)
        return list.firstOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun looksLikeAuthorName(candidate: String): Boolean {
        if (candidate.length !in 4..42) return false
        if (candidate.any { it.isDigit() }) return false
        val words = candidate.split(' ').filter { it.isNotBlank() }
        if (words.size !in 2..3) return false
        val firstWordLower = words.first().lowercase().trimEnd('\'', '’')
        if (firstWordLower in nonAuthorStartWords) return false
        return words.all { w -> w.any { it.isLetter() } }
    }

    internal fun normalizeDisplayCase(input: String): String {
        val trimmed = input.replace(multiSpaceRegex, " ").trim()
        if (trimmed.isEmpty()) return ""
        val letters = trimmed.filter { it.isLetter() }
        if (letters.isEmpty()) return trimmed
        val allLower = letters.all { it.isLowerCase() }
        val allUpper = letters.all { it.isUpperCase() }
        if (!allLower && !allUpper) return trimmed

        return trimmed.split(' ').mapIndexed { idx, word ->
            if (word.isEmpty()) return@mapIndexed word
            val lowerWord = word.lowercase()
            if (idx > 0 && lowerWord in lowercaseTitleWords) {
                lowerWord
            } else {
                capitalizeWithApostrophes(lowerWord)
            }
        }.joinToString(" ")
    }

    private fun capitalizeWithApostrophes(word: String): String {
        val apoIdx = word.indexOfFirst { it == '\'' || it == '’' }
        if (apoIdx in 1..2 && apoIdx + 1 < word.length) {
            val prefix = word.substring(0, apoIdx + 1)
            val rest = word.substring(apoIdx + 1).replaceFirstChar { it.titlecase() }
            return prefix + rest
        }
        return word.split('-').joinToString("-") { seg ->
            seg.replaceFirstChar { it.titlecase() }
        }
    }

    fun parseScrapedBooks(rawJson: String): List<KindleScrapedBook> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || trimmed == "null") return emptyList()

        val rootElement: JsonElement = runCatching {
            val first = JsonParser.parseString(trimmed)
            if (first.isJsonPrimitive && first.asJsonPrimitive.isString) {
                JsonParser.parseString(first.asString)
            } else {
                first
            }
        }.getOrNull() ?: return emptyList()

        if (!rootElement.isJsonArray) return emptyList()

        val result = mutableListOf<KindleScrapedBook>()
        for (elem in rootElement.asJsonArray) {
            if (!elem.isJsonObject) continue
            val obj = elem.asJsonObject
            val rawTitle = obj.optStringOrNull("title") ?: continue

            val source = KindleSource.fromRaw(
                obj.optStringOrNull("source")
                    ?: obj.optStringOrNull("originType")
                    ?: obj.optStringOrNull("contentType")
            )

            val rawAuthorsList = obj.get("authors")?.takeIf { it.isJsonArray }?.asJsonArray
                ?.mapNotNull { a -> a.takeIf { it.isJsonPrimitive }?.asString }
                ?.flatMap { splitAuthorList(it) }
                ?.distinct()
                ?: emptyList()

            val title: String
            val authors: List<String>
            if (source == KindleSource.KINDLE_PDOC) {
                val identity = cleanBookTitleAndAuthor(rawTitle, rawAuthorsList.firstOrNull())
                title = identity.title
                authors = if (rawAuthorsList.size > 1) {
                    (listOfNotNull(identity.author) + rawAuthorsList.drop(1)).distinct()
                } else {
                    listOfNotNull(identity.author)
                }
            } else {
                title = cleanKindleTitle(rawTitle, source)
                authors = rawAuthorsList
            }
            if (title.isBlank()) continue

            val rawAsin = obj.optStringOrNull("asin")
            val rawContentId = obj.optStringOrNull("contentId")

            val asin = if (source == KindleSource.KINDLE_STORE) {
                rawAsin?.let { IsbnUtils.extractAsin(it) }
            } else {
                null
            }
            val contentId = if (source == KindleSource.KINDLE_STORE) {
                asin ?: sanitizeKindleContentId(rawContentId ?: rawAsin)
            } else {
                sanitizeKindleContentId(rawContentId ?: rawAsin)
            }

            val coverUrl = obj.optStringOrNull("coverUrl")
                ?.let { KindleWebScraper.upgradeCoverUrlToHd(it) }

            val rawPct = obj.get("progressPercent")?.takeIf { it.isJsonPrimitive }?.let { prim ->
                runCatching { prim.asFloat }.getOrNull()
                    ?: prim.asString.replace(',', '.').toFloatOrNull()
            }?.coerceIn(0f, 100f)

            val rawRead = obj.get("isRead")?.takeIf { it.isJsonPrimitive }?.let { prim ->
                runCatching { prim.asBoolean }.getOrNull()
            } ?: false

            val isRead = rawRead || (rawPct != null && rawPct >= 98f)
            val finalPct = when {
                isRead -> 100f
                rawPct != null -> rawPct
                else -> null
            }

            result.add(
                KindleScrapedBook(
                    asin = asin,
                    title = title,
                    authors = authors,
                    coverUrl = coverUrl,
                    isRead = isRead,
                    progressPercent = finalPct,
                    contentId = contentId,
                    source = source
                )
            )
        }
        return result.distinctBy { KindleSyncMapper.exclusionKey(it) }
    }

    private fun JsonObject.optStringOrNull(key: String): String? {
        return get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun splitAuthorList(raw: String): List<String> {
        val preCleaned = stripNoiseFromField(raw, allowEmptyOnNoiseAuthor = true)
            .replace(Regex("""^(?:par|by|de)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(multiSpaceRegex, " ")
            .trimEnd(':', ';', ',')
            .trim()
        if (preCleaned.isEmpty() || preCleaned.lowercase() in noiseAuthors) return emptyList()

        // L'API interne Kindle renvoie souvent un auteur sous la forme « Nom, Prénom: »
        val singleCommaParts = preCleaned.split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (singleCommaParts.size == 2 &&
            !singleCommaParts[0].contains(" ") &&
            !preCleaned.contains(";") &&
            !preCleaned.contains("&")
        ) {
            val formatted = "${singleCommaParts[1]} ${singleCommaParts[0]}".replace(multiSpaceRegex, " ").trim()
            return if (formatted.lowercase() in noiseAuthors) emptyList() else listOf(formatted)
        }

        return preCleaned.split(Regex("""\s*;\s*|\s*&\s*|\s+\band\b\s+|\s+\bet\b\s+""", RegexOption.IGNORE_CASE))
            .map { part ->
                val p = part.trimEnd(':', ';', ',').trim()
                val commaParts = p.split(",").map { it.trim() }.filter { it.isNotBlank() }
                if (commaParts.size == 2 && !commaParts[0].contains(" ")) {
                    "${commaParts[1]} ${commaParts[0]}"
                } else {
                    p
                }
            }
            .map { it.replace(multiSpaceRegex, " ").trim() }
            .filter { it.isNotBlank() && it.lowercase() !in noiseAuthors && !emailRegex.containsMatchIn(it) }
    }
}