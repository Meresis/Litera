package com.litera.app.data.remote

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.util.DescriptionSanitizer
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.TitleSubtitleNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

object FrenchBookstoreMetadataExtractor {

    const val BROWSER_USER_AGENT: String =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val ldJsonScriptRegex = Regex(
        """<script[^>]*type\s*=\s*["']application/ld\+json["'][^>]*>(.*?)</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val itempropDescriptionRegex = Regex(
        """<div[^>]*itemprop\s*=\s*["']description["'][^>]*>(.*?)</div>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val metaTagRegex = Regex("""<meta\b[^>]+>""", RegexOption.IGNORE_CASE)
    private val yearRegex = Regex("""(1[89]\d{2}|20[0-3]\d)""")

    fun parseBookstoreHtml(
        html: String,
        queriedIsbn: String,
        sourceName: String = "Librairie FR"
    ): MetadataSearchCandidate? {
        if (html.isBlank()) return null
        val cleanQueried = IsbnUtils.sanitize(queriedIsbn)
        if (cleanQueried.isEmpty()) return null

        val ogUrl = extractMetaContent(html, "og:url")
        val ogTitleRaw = extractMetaContent(html, "og:title")
        if (ogUrl?.contains("/login", ignoreCase = true) == true) return null
        if (html.contains("<title>Just a moment", ignoreCase = true)) return null

        val digitsOnlyHtml = html.replace("-", "")
        if (!html.contains(cleanQueried) && !digitsOnlyHtml.contains(cleanQueried)) {
            return null
        }

        val bookObjects = mutableListOf<JsonObject>()
        ldJsonScriptRegex.findAll(html).forEach { match ->
            val rawJson = match.groupValues[1].trim()
            if (rawJson.isEmpty()) return@forEach
            runCatching { JsonParser.parseString(rawJson) }.getOrNull()?.let { root ->
                collectBookJsonObjects(root, bookObjects)
            }
        }

        val primaryBook = bookObjects.firstOrNull { obj ->
            val directIsbn = obj.stringField("isbn")?.let { IsbnUtils.sanitize(it) }
            val workMatches = obj.arrayField("workExample").any { ex ->
                ex.stringField("isbn")?.let { IsbnUtils.sanitize(it) } == cleanQueried
            }
            directIsbn == cleanQueried || workMatches
        } ?: bookObjects.firstOrNull()

        val matchedExample = primaryBook?.let { bookObj ->
            val examples = bookObj.arrayField("workExample")
            examples.firstOrNull { ex ->
                ex.stringField("isbn")?.let { IsbnUtils.sanitize(it) } == cleanQueried
            } ?: examples.firstOrNull { ex ->
                ex.stringField("bookFormat")?.contains("EBook", ignoreCase = true) != true
            } ?: examples.firstOrNull()
        }

        val jsonTitle = primaryBook?.stringField("name")
            ?.let { DescriptionSanitizer.decodeHtmlEntities(it).trim() }
            ?.takeIf { it.isNotEmpty() }
        val ogTitle = ogTitleRaw
            ?.let { DescriptionSanitizer.decodeHtmlEntities(it) }
            ?.replace(Regex("""\s*[-|]\s*(Librairie Eyrolles|Eyrolles|Chasse aux livres.*)$""", RegexOption.IGNORE_CASE), "")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val title = jsonTitle ?: ogTitle ?: return null

        val rawAuthors = primaryBook?.extractNames("author").orEmpty()
            .ifEmpty {
                ogTitle?.substringAfter(" - ", "")?.trim()
                    ?.takeIf { it.isNotEmpty() && !title.equals(it, ignoreCase = true) }
                    ?.let { listOf(it) }
                    .orEmpty()
            }
        val authors = rawAuthors
            .map { DescriptionSanitizer.decodeHtmlEntities(it).trim() }
            .filter { it.isNotBlank() && !it.equals(title, ignoreCase = true) }
            .distinct()

        val publisher = (matchedExample?.extractNames("publisher").orEmpty() +
            primaryBook?.extractNames("publisher").orEmpty())
            .map { DescriptionSanitizer.decodeHtmlEntities(it).trim() }
            .firstOrNull { it.isNotBlank() }

        val publishedYear = (matchedExample?.stringField("datePublished")
            ?: primaryBook?.stringField("datePublished"))
            ?.let { yearRegex.find(it)?.groupValues?.get(1)?.toIntOrNull() }

        val pageCount = (matchedExample?.stringField("numberOfPages")
            ?: primaryBook?.stringField("numberOfPages"))
            ?.let { Regex("""(\d{2,4})""").find(it)?.groupValues?.get(1)?.toIntOrNull() }

        val rawFormat = matchedExample?.stringField("bookFormat")
            ?: primaryBook?.stringField("bookFormat")
        val physicalFormat = mapPhysicalFormat(rawFormat, title)

        val publisherPrice = extractEuroPrice(matchedExample)
            ?: extractEuroPrice(primaryBook)

        val rawDescriptions = buildList {
            itempropDescriptionRegex.findAll(html).forEach { m ->
                add(m.groupValues[1])
            }
            primaryBook?.stringField("description")?.let { add(it) }
            extractMetaContent(html, "og:description")?.let { add(it) }
            extractMetaContent(html, "description")?.let { add(it) }
        }
        val cleanDescription = rawDescriptions
            .mapNotNull { DescriptionSanitizer.sanitizeOrNull(it) }
            .maxByOrNull { it.length }

        val coverUrls = buildList {
            extractMetaContent(html, "og:image")?.let { add(it) }
            extractMetaContent(html, "twitter:image")?.let { add(it) }
            primaryBook?.extractImageUrls()?.let { addAll(it) }
            matchedExample?.extractImageUrls()?.let { addAll(it) }
        }
            .mapNotNull { normalizeHttpsOrProtocolRelative(it) }
            .filterNot { it.contains("logo-chasse-aux-livres", ignoreCase = true) }
            .distinct()

        val genres = primaryBook?.extractStringArray("genre").orEmpty()
            .map { DescriptionSanitizer.decodeHtmlEntities(it).trim() }
            .filter { it.isNotBlank() && it.length <= 40 }
            .distinct()
            .take(5)

        val lang = primaryBook?.stringField("inLanguage")?.trim()?.lowercase()?.take(2) ?: "fr"

        val isbn13 = IsbnUtils.normalizeToIsbn13(cleanQueried) ?: cleanQueried.takeIf { it.length == 13 }
        val isbn10 = IsbnUtils.isbn13ToIsbn10(isbn13 ?: "") ?: cleanQueried.takeIf { it.length == 10 }

        val normalizedTitles = TitleSubtitleNormalizer.normalize(title, null)

        return MetadataSearchCandidate(
            source = sourceName,
            isbn13 = isbn13,
            isbn10 = isbn10,
            title = normalizedTitles.title,
            subtitle = normalizedTitles.subtitle,
            authors = authors,
            publisher = publisher,
            publishedYear = publishedYear,
            pageCount = pageCount,
            language = lang,
            description = cleanDescription,
            coverUrl = coverUrls.firstOrNull(),
            fallbackCoverUrls = coverUrls.drop(1),
            genres = genres,
            publisherPrice = publisherPrice,
            physicalFormat = physicalFormat
        )
    }

    fun extractBestCoverUrl(html: String, queriedIsbn: String): String? {
        if (html.isBlank()) return null
        val cleanQueried = IsbnUtils.sanitize(queriedIsbn)
        if (cleanQueried.isEmpty()) return null
        if (!html.contains(cleanQueried) && !html.replace("-", "").contains(cleanQueried)) {
            return null
        }
        val ogImg = extractMetaContent(html, "og:image")
            ?: extractMetaContent(html, "twitter:image")
        return normalizeHttpsOrProtocolRelative(ogImg)
            ?.takeUnless { it.contains("logo-chasse-aux-livres", ignoreCase = true) }
    }

    private fun collectBookJsonObjects(elem: JsonElement, out: MutableList<JsonObject>) {
        when {
            elem.isJsonArray -> elem.asJsonArray.forEach { collectBookJsonObjects(it, out) }
            elem.isJsonObject -> {
                val obj = elem.asJsonObject
                if (obj.hasBookType()) {
                    out.add(obj)
                }
                obj.get("@graph")?.let { collectBookJsonObjects(it, out) }
                obj.get("dataFeedElement")?.let { collectBookJsonObjects(it, out) }
                obj.get("mainEntity")?.let { collectBookJsonObjects(it, out) }
            }
        }
    }

    private fun JsonObject.hasBookType(): Boolean {
        val typeElem = get("@type") ?: return false
        return when {
            typeElem.isJsonPrimitive -> typeElem.asString.equals("Book", ignoreCase = true)
            typeElem.isJsonArray -> typeElem.asJsonArray.any {
                it.isJsonPrimitive && it.asString.equals("Book", ignoreCase = true)
            }
            else -> false
        }
    }

    private fun JsonObject.stringField(key: String): String? {
        val elem = get(key) ?: return null
        return if (elem.isJsonPrimitive) elem.asString.takeIf { it.isNotBlank() } else null
    }

    private fun JsonObject.arrayField(key: String): List<JsonObject> {
        val elem = get(key) ?: return emptyList()
        return when {
            elem.isJsonArray -> elem.asJsonArray.mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
            elem.isJsonObject -> listOf(elem.asJsonObject)
            else -> emptyList()
        }
    }

    private fun JsonObject.extractNames(key: String): List<String> {
        val elem = get(key) ?: return emptyList()
        val raw = mutableListOf<String>()
        fun collect(node: JsonElement) {
            when {
                node.isJsonPrimitive -> raw.add(node.asString)
                node.isJsonArray -> node.asJsonArray.forEach { collect(it) }
                node.isJsonObject -> {
                    val obj = node.asJsonObject
                    obj.stringField("name")?.let { raw.add(it) }
                }
            }
        }
        collect(elem)
        return raw.map { it.trim() }.filter { it.isNotBlank() }
    }

    private fun JsonObject.extractStringArray(key: String): List<String> {
        val elem = get(key) ?: return emptyList()
        return when {
            elem.isJsonPrimitive -> listOf(elem.asString)
            elem.isJsonArray -> elem.asJsonArray.mapNotNull {
                if (it.isJsonPrimitive) it.asString else null
            }
            else -> emptyList()
        }
    }

    private fun JsonObject.extractImageUrls(): List<String> {
        val elem = get("image") ?: return emptyList()
        val urls = mutableListOf<String>()
        fun collect(node: JsonElement) {
            when {
                node.isJsonPrimitive -> urls.add(node.asString)
                node.isJsonArray -> node.asJsonArray.forEach { collect(it) }
                node.isJsonObject -> {
                    val obj = node.asJsonObject
                    obj.stringField("url")?.let { urls.add(it) }
                    obj.stringField("contentUrl")?.let { urls.add(it) }
                }
            }
        }
        collect(elem)
        return urls
    }

    private fun extractEuroPrice(obj: JsonObject?): Double? {
        if (obj == null) return null
        val candidates = mutableListOf<JsonObject>()
        obj.getAsJsonObject("potentialAction")
            ?.getAsJsonObject("expectsAcceptanceOf")
            ?.let { candidates.add(it) }
        obj.arrayField("offers").let { candidates.addAll(it) }

        for (offer in candidates) {
            val currency = offer.stringField("priceCurrency")
            if (currency != null && !currency.equals("EUR", ignoreCase = true)) continue
            val priceStr = offer.stringField("price") ?: continue
            val price = priceStr.replace(',', '.').toDoubleOrNull()
            if (price != null && price in 0.5..500.0) return price
        }
        return null
    }

    private fun mapPhysicalFormat(rawBookFormat: String?, title: String): PhysicalFormat? {
        val merged = listOfNotNull(rawBookFormat, title).joinToString(" ").lowercase()
        return when {
            "poche" in merged || "folio" in merged -> PhysicalFormat.POCHE
            "bd" in merged || "bande dessin" in merged || "manga" in merged -> PhysicalFormat.BD_MANGA
            "hardcover" in merged || "relie" in merged || "relié" in merged || "collector" in merged -> PhysicalFormat.RELIE
            "paperback" in merged || "broche" in merged || "broché" in merged -> PhysicalFormat.BROCHE
            else -> null
        }
    }

    private fun extractMetaContent(html: String, key: String): String? {
        val keyAttrRegex = Regex("""(?:property|name)\s*=\s*["']${Regex.escape(key)}["']""", RegexOption.IGNORE_CASE)
        val contentAttrRegex = Regex("""content\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        metaTagRegex.findAll(html).forEach { tagMatch ->
            val tag = tagMatch.value
            if (keyAttrRegex.containsMatchIn(tag)) {
                val content = contentAttrRegex.find(tag)?.groupValues?.get(1)?.trim()
                if (!content.isNullOrBlank()) return content
            }
        }
        return null
    }

    private fun normalizeHttpsOrProtocolRelative(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val withScheme = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        return CoverDownloadManager.normalizeHttpsUrl(withScheme)
    }
}

@Singleton
class FrenchBookstoreClient @Inject constructor(
    okHttpClient: OkHttpClient
) {
    private val bookstoreClient: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchByIsbn(rawIsbn: String): MetadataSearchCandidate? = withContext(Dispatchers.IO) {
        val cleanIsbn = IsbnUtils.sanitize(rawIsbn)
        if (cleanIsbn.isEmpty()) return@withContext null

        val eyrollesHtml = fetchHtml("https://www.eyrolles.com/Accueil/Recherche/?q=$cleanIsbn")
        if (eyrollesHtml != null) {
            FrenchBookstoreMetadataExtractor
                .parseBookstoreHtml(eyrollesHtml, cleanIsbn, "Librairie FR (Eyrolles)")
                ?.let { return@withContext it }
        }

        val chasseHtml = fetchHtml("https://www.chasse-aux-livres.fr/prix/$cleanIsbn")
        if (chasseHtml != null) {
            FrenchBookstoreMetadataExtractor
                .parseBookstoreHtml(chasseHtml, cleanIsbn, "Librairie FR")
                ?.let { return@withContext it }
        }

        null
    }

    suspend fun fetchCoverUrlByIsbn(rawIsbn: String): String? = withContext(Dispatchers.IO) {
        val cleanIsbn = IsbnUtils.sanitize(rawIsbn)
        if (cleanIsbn.isEmpty()) return@withContext null
        val eyrollesHtml = fetchHtml("https://www.eyrolles.com/Accueil/Recherche/?q=$cleanIsbn")
        if (eyrollesHtml != null) {
            FrenchBookstoreMetadataExtractor.extractBestCoverUrl(eyrollesHtml, cleanIsbn)
                ?.let { return@withContext it }
        }
        val chasseHtml = fetchHtml("https://www.chasse-aux-livres.fr/prix/$cleanIsbn")
        chasseHtml?.let { FrenchBookstoreMetadataExtractor.extractBestCoverUrl(it, cleanIsbn) }
    }

    private fun fetchHtml(url: String): String? {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", FrenchBookstoreMetadataExtractor.BROWSER_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "fr-FR,fr;q=0.9,en;q=0.5")
                .build()
            bookstoreClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                response.body?.string()
            }
        }.getOrNull()
    }
}
