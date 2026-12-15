package com.litera.app.data.remote

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.litera.app.domain.util.IsbnUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class CoverHttpResponse(
    val code: Int,
    val contentType: String?,
    val bytes: ByteArray
)

fun interface CoverFetcher {
    suspend fun fetch(url: String): CoverHttpResponse?
}

data class ResolvedCover(
    val localPath: String,
    val sourceUrl: String,
    val sourceName: String
)

data class CoverProposal(
    val url: String,
    val sourceName: String
)

data class ValidatedCoverCandidate(
    val url: String,
    val sourceName: String,
    val bytes: ByteArray
)

data class CoverQueryAttempt(
    val title: String,
    val author: String?
)

object CoverSearchQueryBuilder {
    private val multiSpaceRegex = Regex("""\s+""")
    private val subtitleSplitRegex = Regex("""\s*(?::|\s+[–—-]\s+|\()""")
    private val seriesVolumeRegex = Regex(
        """(?:\b(?:tome|t\.|vol\.?|volume|livre|book|part(?:ie)?|saison|épisode|episode|n°)\s*\d+(?:\.\d+)?|\s*#\s*\d+(?:\.\d+)?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val trailingNumberRegex = Regex("""\s+\d{1,2}$""")

    fun stripSubtitle(title: String): String {
        val match = subtitleSplitRegex.find(title)
        val base = if (match != null && match.range.first >= 2) {
            title.substring(0, match.range.first)
        } else {
            title
        }
        return base.replace(multiSpaceRegex, " ").trim(' ', '-', '_', '–', '—', ':', ',', ';').trim()
    }

    fun stripSeriesAndVolume(title: String): String {
        val stripped = title
            .replace(seriesVolumeRegex, " ")
            .replace(Regex("""#\s*\d+(?:\.\d+)?"""), " ")
            .replace(multiSpaceRegex, " ")
            .trim(' ', '-', '_', '–', '—', ':', ',', ';')
            .replace(trailingNumberRegex, "")
            .trim(' ', '-', '_', '–', '—', ':', ',', ';')
            .trim()
        return stripped.ifBlank { title.trim() }
    }

    fun extractAuthorLastName(author: String?): String? {
        val clean = author?.replace(multiSpaceRegex, " ")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val tokens = clean.split(' ').filter { it.isNotBlank() }
        if (tokens.size <= 1) return clean
        return tokens.lastOrNull { it.length >= 2 } ?: tokens.last()
    }

    fun buildProgressiveAttempts(rawTitle: String?, rawAuthor: String?): List<CoverQueryAttempt> {
        val t1 = rawTitle?.replace(multiSpaceRegex, " ")?.trim()?.takeIf { it.isNotBlank() } ?: return emptyList()
        val a1 = rawAuthor?.replace(multiSpaceRegex, " ")?.trim()?.takeIf { it.isNotBlank() }

        val attempts = mutableListOf<CoverQueryAttempt>()
        val seen = mutableSetOf<Pair<String, String>>()

        fun addIfNew(t: String, a: String?) {
            val cleanT = t.replace(multiSpaceRegex, " ").trim()
            if (cleanT.length < 2) return
            val cleanA = a?.replace(multiSpaceRegex, " ")?.trim()?.takeIf { it.isNotBlank() }
            val key = cleanT.lowercase() to (cleanA?.lowercase().orEmpty())
            if (seen.add(key)) {
                attempts.add(CoverQueryAttempt(title = cleanT, author = cleanA))
            }
        }

        // Tentative 1 (précise) : titre nettoyé + auteur
        addIfNew(t1, a1)

        // Tentative 2 (sans sous-titre) : titre court + nom de famille de l'auteur
        val t2 = stripSubtitle(t1).ifBlank { t1 }
        val a2 = extractAuthorLastName(a1)
        addIfNew(t2, a2)

        // Tentative 3 (sans mention de série/tome, titre seul)
        val t3 = stripSeriesAndVolume(t2).ifBlank { t2 }
        addIfNew(t3, null)

        return attempts
    }
}

class CoverCascadeEngine(
    private val fetcher: CoverFetcher
) {
    private val gson = Gson()

    suspend fun resolveFirstValid(
        isbn13: String? = null,
        isbn10: String? = null,
        asin: String? = null,
        title: String? = null,
        author: String? = null,
        initialUrls: List<String> = emptyList(),
        bnfArk: String? = null,
        saveBytes: (ByteArray) -> String
    ): ResolvedCover? {
        val clean13 = isbn13?.let { IsbnUtils.sanitize(it) }?.takeIf { it.length == 13 }
        val clean10 = isbn10?.let { IsbnUtils.sanitize(it) }?.takeIf { it.length == 10 }
        val cleanAsin = asin?.let { IsbnUtils.extractAsin(it) }
        val primaryIsbn = clean13 ?: clean10
        val tried = mutableSetOf<String>()

        suspend fun tryImageUrl(rawUrl: String?, sourceName: String): ResolvedCover? {
            val url = CoverDownloadManager.normalizeHttpsUrl(rawUrl) ?: return null
            if (!tried.add(url)) return null
            val res = fetcher.fetch(url) ?: return null
            if (!CoverImageValidator.isValidHttpImage(res.code, res.contentType, res.bytes)) return null
            val localPath = saveBytes(res.bytes)
            return ResolvedCover(localPath = localPath, sourceUrl = url, sourceName = sourceName)
        }

        // === NIVEAU 1 : RECHERCHE PAR ISBN EXACT / ASIN ===
        // 1. Google Books API (URLs initiales + requête ISBN directe)
        for (url in initialUrls) {
            tryImageUrl(url, "Google Books")?.let { return it }
        }
        if (cleanAsin != null && clean13 == null) {
            fetchAmazonCoverUrl(cleanAsin)?.let { url ->
                tryImageUrl(url, "Amazon.fr")?.let { return it }
            }
        }
        if (primaryIsbn != null) {
            fetchGoogleBooksCoverUrls("isbn:$primaryIsbn").forEach { url ->
                tryImageUrl(url, "Google Books")?.let { return it }
            }
        }

        // 2. API BnF (Couverture ARK)
        val resolvedArk = bnfArk?.takeIf { it.isNotBlank() }
            ?: primaryIsbn?.let { fetchBnfArkByIsbn(it) }
        if (resolvedArk != null) {
            tryImageUrl(BnfXmlParser.buildBnfCoverUrl(resolvedArk), "BnF ARK")?.let { return it }
        }

        // 3. Apple Books / iTunes Search API par ISBN
        if (primaryIsbn != null) {
            fetchItunesCoverUrls(primaryIsbn, limit = 2).forEach { url ->
                tryImageUrl(url, "Apple Books")?.let { return it }
            }
        }

        // 4. Open Library Covers API
        if (clean13 != null) {
            tryImageUrl("https://covers.openlibrary.org/b/isbn/$clean13-L.jpg?default=false", "Open Library")?.let { return it }
        }
        if (clean10 != null) {
            tryImageUrl("https://covers.openlibrary.org/b/isbn/$clean10-L.jpg?default=false", "Open Library")?.let { return it }
        }

        // 5. Longitood Bookcover API (Agrégateur Goodreads) par ISBN
        if (primaryIsbn != null) {
            fetchLongitoodUrl("https://bookcover.longitood.com/bookcover/$primaryIsbn")?.let { url ->
                tryImageUrl(url, "Longitood")?.let { return it }
            }
        }

        // 6. Librairies FR (Eyrolles / Chasse-aux-livres) par ISBN
        if (primaryIsbn != null) {
            fetchFrenchBookstoreCoverUrl(primaryIsbn)?.let { url ->
                tryImageUrl(url, "Librairie FR")?.let { return it }
            }
        }

        // 7. Amazon.fr en fallback par ASIN ou ISBN-10
        val amazonCode = cleanAsin ?: clean10
        if (amazonCode != null) {
            fetchAmazonCoverUrl(amazonCode)?.let { url ->
                tryImageUrl(url, "Amazon.fr")?.let { return it }
            }
        }

        // === NIVEAU 2 : SECOURS PAR TITRE + AUTEUR ===
        val cleanTitle = title?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val cleanAuthor = author?.trim()?.takeIf { it.isNotBlank() }

        // 1. Apple Books / iTunes par Titre + Auteur (rapide et couvertures HD HTTPS fiables)
        val termQuery = listOfNotNull(cleanTitle, cleanAuthor).joinToString(" ")
        fetchItunesCoverUrls(termQuery, limit = 3).forEach { url ->
            tryImageUrl(url, "Apple Books (Titre/Auteur)")?.let { return it }
        }
        if (cleanAuthor != null) {
            fetchItunesCoverUrls(cleanTitle, limit = 2).forEach { url ->
                tryImageUrl(url, "Apple Books (Titre/Auteur)")?.let { return it }
            }
        }

        // 2. Google Books intitle / inauthor (avec espace correct, sans %2B bloquant)
        val googleQuery = buildString {
            append("intitle:").append(cleanTitle)
            if (cleanAuthor != null) append(" inauthor:").append(cleanAuthor)
        }
        fetchGoogleBooksCoverUrls(googleQuery, langRestrict = "fr").forEach { url ->
            tryImageUrl(url, "Google Books (Titre/Auteur)")?.let { return it }
        }
        fetchGoogleBooksCoverUrls(googleQuery, langRestrict = null).forEach { url ->
            tryImageUrl(url, "Google Books (Titre/Auteur)")?.let { return it }
        }
        fetchGoogleBooksCoverUrls(termQuery, langRestrict = null).forEach { url ->
            tryImageUrl(url, "Google Books (Titre/Auteur)")?.let { return it }
        }

        // 3. Open Library Covers API par Titre + Auteur
        fetchOpenLibraryCoverUrls(cleanTitle, cleanAuthor).forEach { url ->
            tryImageUrl(url, "Open Library (Titre/Auteur)")?.let { return it }
        }

        // 4. Longitood en dernier recours (latence plus élevée)
        if (cleanAuthor != null) {
            val longitoodUrl = "https://bookcover.longitood.com/bookcover?book_title=${encode(cleanTitle)}&author_name=${encode(cleanAuthor)}"
            fetchLongitoodUrl(longitoodUrl)?.let { url ->
                tryImageUrl(url, "Longitood (Titre/Auteur)")?.let { return it }
            }
        }

        return null
    }

    /**
     * Moteur partagé de recherche de couvertures utilisé à la fois par la recherche manuelle
     * (« Rechercher une autre couverture ») et l'import automatique des Documents personnels (PDOC).
     * Applique une stratégie de requêtes progressives (précise → sans sous-titre + nom de famille
     * → sans tome/série, titre seul) en s'arrêtant dès qu'une tentative renvoie au moins une image valide.
     */
    suspend fun searchBookCovers(
        isbn13: String? = null,
        isbn10: String? = null,
        asin: String? = null,
        title: String? = null,
        author: String? = null,
        bnfArk: String? = null,
        fallbackUrls: List<String> = emptyList(),
        limit: Int = 3
    ): List<ValidatedCoverCandidate> {
        val results = mutableListOf<ValidatedCoverCandidate>()
        val seenUrls = mutableSetOf<String>()
        val clean13 = isbn13?.let { IsbnUtils.sanitize(it) }?.takeIf { it.length == 13 }
        val clean10 = isbn10?.let { IsbnUtils.sanitize(it) }?.takeIf { it.length == 10 }
        val cleanAsin = asin?.let { IsbnUtils.extractAsin(it) }
        val primaryIsbn = clean13 ?: clean10

        suspend fun checkAndAdd(rawUrl: String?, sourceName: String) {
            if (results.size >= limit) return
            val url = CoverDownloadManager.normalizeHttpsUrl(rawUrl) ?: return
            if (!seenUrls.add(url)) return
            val res = fetcher.fetch(url) ?: return
            if (CoverImageValidator.isValidHttpImage(res.code, res.contentType, res.bytes)) {
                results.add(ValidatedCoverCandidate(url = url, sourceName = sourceName, bytes = res.bytes))
            }
        }

        val attempts = CoverSearchQueryBuilder.buildProgressiveAttempts(title, author)
        for (attempt in attempts) {
            val qTitle = attempt.title
            val qAuthor = attempt.author

            // 1. Longitood (Goodreads) en priorité — excellente précision sur Titre + Auteur
            if (qAuthor != null && results.size < limit) {
                val longitoodUrl = "https://bookcover.longitood.com/bookcover?book_title=${encode(qTitle)}&author_name=${encode(qAuthor)}"
                fetchLongitoodUrl(longitoodUrl)?.let { checkAndAdd(it, "Longitood") }
            }

            // 2. Apple Books / iTunes FR
            if (results.size < limit) {
                val termQuery = listOfNotNull(qTitle, qAuthor).joinToString(" ")
                fetchItunesCoverUrls(termQuery, limit = 3).forEach {
                    checkAndAdd(it, "Apple Books")
                }
            }

            // 3. Google Books (FR puis toutes langues)
            if (results.size < limit) {
                val googleQuery = buildString {
                    append("intitle:").append(qTitle)
                    if (qAuthor != null) append(" inauthor:").append(qAuthor)
                }
                fetchGoogleBooksCoverUrls(googleQuery, langRestrict = "fr").forEach {
                    checkAndAdd(it, "Google Books")
                }
                if (results.size < limit) {
                    fetchGoogleBooksCoverUrls(googleQuery, langRestrict = null).forEach {
                        checkAndAdd(it, "Google Books")
                    }
                }
            }

            // 4. Open Library Covers par Titre + Auteur
            if (results.size < limit) {
                fetchOpenLibraryCoverUrls(qTitle, qAuthor).forEach {
                    checkAndAdd(it, "Open Library")
                }
            }

            // Arrêt immédiat de la cascade de requêtes dès qu'une tentative trouve au moins 1 couverture valide
            if (results.isNotEmpty()) break
        }

        if (results.size < limit && primaryIsbn != null) {
            fetchFrenchBookstoreCoverUrl(primaryIsbn)?.let { checkAndAdd(it, "Librairie FR") }
            val ark = bnfArk ?: fetchBnfArkByIsbn(primaryIsbn)
            if (ark != null) checkAndAdd(BnfXmlParser.buildBnfCoverUrl(ark), "BnF")
            checkAndAdd("https://covers.openlibrary.org/b/isbn/$primaryIsbn-L.jpg?default=false", "Open Library")
            fetchLongitoodUrl("https://bookcover.longitood.com/bookcover/$primaryIsbn")?.let {
                checkAndAdd(it, "Goodreads / Longitood")
            }
        }

        if (results.size < limit) {
            val amazonCode = cleanAsin ?: clean10
            if (amazonCode != null) {
                fetchAmazonCoverUrl(amazonCode)?.let { checkAndAdd(it, "Amazon.fr") }
            }
        }

        if (results.size < limit && fallbackUrls.isNotEmpty()) {
            fallbackUrls.forEach { fallbackUrl ->
                checkAndAdd(fallbackUrl, "Métadonnées")
            }
        }

        return results
    }

    suspend fun findTopProposals(
        isbn13: String? = null,
        isbn10: String? = null,
        asin: String? = null,
        title: String? = null,
        author: String? = null,
        bnfArk: String? = null,
        limit: Int = 3
    ): List<CoverProposal> {
        return searchBookCovers(
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = asin,
            title = title,
            author = author,
            bnfArk = bnfArk,
            limit = limit
        ).map { CoverProposal(url = it.url, sourceName = it.sourceName) }
    }

    private suspend fun fetchGoogleBooksCoverUrls(query: String, langRestrict: String? = null): List<String> {
        val url = buildString {
            append("https://www.googleapis.com/books/v1/volumes?q=").append(encode(query))
            append("&maxResults=5")
            if (!langRestrict.isNullOrBlank()) append("&langRestrict=").append(langRestrict)
        }
        val res = fetcher.fetch(url) ?: return emptyList()
        if (res.code != 200) return emptyList()
        return runCatching {
            val parsed = gson.fromJson(res.bytes.toString(StandardCharsets.UTF_8), GoogleBooksResponse::class.java)
            parsed.items.orEmpty()
                .flatMap { MetadataCascadeRepositoryImpl.selectBestCoverUrls(it.volumeInfo?.imageLinks) }
                .mapNotNull { CoverDownloadManager.normalizeHttpsUrl(it) }
                .distinct()
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchOpenLibraryCoverUrls(title: String, author: String?): List<String> {
        val url = buildString {
            append("https://openlibrary.org/search.json?title=").append(encode(title))
            if (!author.isNullOrBlank()) append("&author=").append(encode(author))
            append("&limit=3")
        }
        val res = fetcher.fetch(url) ?: return emptyList()
        if (res.code != 200) return emptyList()
        return runCatching {
            val root = JsonParser.parseString(res.bytes.toString(StandardCharsets.UTF_8)).asJsonObject
            val docs = root.getAsJsonArray("docs") ?: return emptyList()
            docs.mapNotNull { elem ->
                val obj = elem.asJsonObject
                val coverId = obj.get("cover_i")?.takeIf { it.isJsonPrimitive }?.asLong?.takeIf { it > 0L }
                if (coverId != null) {
                    "https://covers.openlibrary.org/b/id/$coverId-L.jpg?default=false"
                } else {
                    val isbn = obj.getAsJsonArray("isbn")?.firstOrNull()?.asString
                        ?.takeIf { it.length == 13 || it.length == 10 }
                    isbn?.let { "https://covers.openlibrary.org/b/isbn/$it-L.jpg?default=false" }
                }
            }.distinct()
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchBnfArkByIsbn(isbn: String): String? {
        val queries = listOf(
            """bib.ean all "$isbn"""",
            """bib.isbn all "$isbn""""
        )
        for (rawQuery in queries) {
            val sruQuery = encode(rawQuery)
            val url = "https://catalogue.bnf.fr/api/SRU?version=1.2&operation=searchRetrieve&query=$sruQuery&recordSchema=unimarcxchange&maximumRecords=1"
            val res = fetcher.fetch(url) ?: continue
            if (res.code != 200) continue
            val ark = BnfXmlParser.extractArkFromXml(res.bytes.toString(StandardCharsets.UTF_8))
            if (ark != null) return ark
        }
        return null
    }

    private suspend fun fetchFrenchBookstoreCoverUrl(isbn: String): String? {
        val eyrollesRes = fetcher.fetch("https://www.eyrolles.com/Accueil/Recherche/?q=$isbn")
        if (eyrollesRes != null && eyrollesRes.code == 200) {
            FrenchBookstoreMetadataExtractor.extractBestCoverUrl(
                eyrollesRes.bytes.toString(StandardCharsets.UTF_8),
                isbn
            )?.let { return it }
        }
        return null
    }

    private suspend fun fetchAmazonCoverUrl(code: String): String? {
        val res = fetcher.fetch("https://www.amazon.fr/dp/$code") ?: return null
        if (res.code != 200) return null
        val html = res.bytes.toString(StandardCharsets.UTF_8)
        if (AmazonHtmlParser.isBlockedOrCaptcha(html)) return null
        return AmazonHtmlParser.extractBestCoverFromHtml(html)
    }

    private suspend fun fetchItunesCoverUrls(term: String, limit: Int): List<String> {
        val url = "https://itunes.apple.com/search?term=${encode(term)}&media=ebook&country=fr&limit=$limit"
        val res = fetcher.fetch(url) ?: return emptyList()
        if (res.code != 200) return emptyList()
        return runCatching {
            val root = JsonParser.parseString(res.bytes.toString(StandardCharsets.UTF_8)).asJsonObject
            val results = root.getAsJsonArray("results") ?: return emptyList()
            results.mapNotNull { elem ->
                val raw = elem.asJsonObject.get("artworkUrl100")?.asString ?: return@mapNotNull null
                raw.replace("100x100bb", "600x600bb")
                    .replace("http://", "https://")
            }.distinct()
        }.getOrDefault(emptyList())
    }

    private suspend fun fetchLongitoodUrl(endpointUrl: String): String? {
        val res = fetcher.fetch(endpointUrl) ?: return null
        if (res.code != 200) return null
        return runCatching {
            val root = JsonParser.parseString(res.bytes.toString(StandardCharsets.UTF_8)).asJsonObject
            root.get("url")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun encode(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.toString())
    }
}

@Singleton
class CoverResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val shortClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .build()
    }

    private val engine by lazy {
        CoverCascadeEngine { url -> fetchOverHttp(url) }
    }

    suspend fun resolveAndSaveCover(
        bookId: String,
        primaryUrl: String? = null,
        fallbackUrls: List<String> = emptyList(),
        bnfArk: String? = null,
        isbn13: String? = null,
        isbn10: String? = null,
        asin: String? = null,
        title: String? = null,
        author: String? = null
    ): ResolvedCover? = withContext(Dispatchers.IO) {
        val initial = (listOfNotNull(primaryUrl) + fallbackUrls).distinct()
        engine.resolveFirstValid(
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = asin,
            title = title,
            author = author,
            initialUrls = initial,
            bnfArk = bnfArk,
            saveBytes = { bytes -> writeCoverFile(bookId, bytes) }
        )
    }

    suspend fun findCoverProposals(
        isbn13: String? = null,
        isbn10: String? = null,
        asin: String? = null,
        title: String? = null,
        author: String? = null,
        bnfArk: String? = null,
        limit: Int = 3
    ): List<CoverProposal> = searchBookCovers(
        isbn13 = isbn13,
        isbn10 = isbn10,
        asin = asin,
        title = title,
        author = author,
        bnfArk = bnfArk,
        limit = limit
    )

    suspend fun searchBookCovers(
        isbn13: String? = null,
        isbn10: String? = null,
        asin: String? = null,
        title: String? = null,
        author: String? = null,
        bnfArk: String? = null,
        limit: Int = 3
    ): List<CoverProposal> = withContext(Dispatchers.IO) {
        engine.findTopProposals(
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = asin,
            title = title,
            author = author,
            bnfArk = bnfArk,
            limit = limit
        )
    }

    /**
     * Utilise exactement le même moteur partagé `searchBookCovers` que la recherche manuelle
     * (« Rechercher une autre couverture ») et sauvegarde localement la toute première
     * couverture valide sans double téléchargement HTTP.
     */
    suspend fun resolveBestCoverFromSharedSearch(
        bookId: String,
        isbn13: String? = null,
        isbn10: String? = null,
        asin: String? = null,
        title: String? = null,
        author: String? = null,
        bnfArk: String? = null,
        fallbackUrls: List<String> = emptyList()
    ): ResolvedCover? = withContext(Dispatchers.IO) {
        val first = engine.searchBookCovers(
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = asin,
            title = title,
            author = author,
            bnfArk = bnfArk,
            fallbackUrls = fallbackUrls,
            limit = 1
        ).firstOrNull() ?: return@withContext null

        val localPath = writeCoverFile(bookId, first.bytes)
        ResolvedCover(
            localPath = localPath,
            sourceUrl = first.url,
            sourceName = first.sourceName
        )
    }

    suspend fun downloadAndSaveSpecificUrl(bookId: String, url: String): String? = withContext(Dispatchers.IO) {
        val normalized = CoverDownloadManager.normalizeHttpsUrl(url) ?: return@withContext null
        val res = fetchOverHttp(normalized) ?: return@withContext null
        if (!CoverImageValidator.isValidHttpImage(res.code, res.contentType, res.bytes)) {
            return@withContext null
        }
        writeCoverFile(bookId, res.bytes)
    }

    suspend fun importCoverFromUri(bookId: String, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val target = createCameraCoverFile(bookId)
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: return@withContext null
            if (target.length() > 0L) target.absolutePath else null
        }.getOrNull()
    }

    fun createCameraCoverFile(bookId: String): File {
        val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
        return File(coversDir, "$bookId.jpg")
    }

    private fun writeCoverFile(bookId: String, bytes: ByteArray): String {
        val target = createCameraCoverFile(bookId)
        target.writeBytes(bytes)
        return target.absolutePath
    }

    private fun fetchOverHttp(url: String): CoverHttpResponse? {
        return runCatching {
            val reqBuilder = Request.Builder().url(url)
            if (url.contains("eyrolles.com", ignoreCase = true) ||
                url.contains("chasse-aux-livres.fr", ignoreCase = true) ||
                url.contains("amazon.", ignoreCase = true)
            ) {
                reqBuilder.header("User-Agent", AmazonHtmlParser.DESKTOP_USER_AGENT)
                    .header("Accept-Language", "fr-FR,fr;q=0.9")
            }
            shortClient.newCall(reqBuilder.build()).execute().use { response ->
                val contentType = response.header("Content-Type")
                val bytes = response.body?.bytes() ?: ByteArray(0)
                CoverHttpResponse(code = response.code, contentType = contentType, bytes = bytes)
            }
        }.getOrNull()
    }
}
