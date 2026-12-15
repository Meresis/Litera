package com.litera.app.data.remote

import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.util.DescriptionSanitizer
import com.litera.app.domain.util.IsbnUtils
import com.litera.app.domain.util.SagaNameNormalizer
import com.litera.app.domain.util.SeriesNameGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

object ComicHtmlParser {

    private val albumLinkRegex = Regex(
        """href=["'](https?://(?:www\.)?bedetheque\.com/BD-[^"']+\.html)["']""",
        RegexOption.IGNORE_CASE
    )
    private val titleMetaRegex = Regex(
        """<meta[^>]*property=["']og:title["'][^>]*content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val imageMetaRegex = Regex(
        """<meta[^>]*property=["']og:image["'][^>]*content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val descMetaRegex = Regex(
        """<meta[^>]*property=["']og:description["'][^>]*content=["']([^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val bedethequeCoverRegex = Regex(
        """https?://(?:www\.)?bedetheque\.com/media/Couvertures/[^"'\s<>]+\.(?:jpg|jpeg|png|webp)""",
        RegexOption.IGNORE_CASE
    )
    private val searchResultItemRegex = Regex(
        """<a[^>]*href=["'](https?://(?:www\.)?bedetheque\.com/BD-[^"']+\.html)["'][^>]*>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    fun extractFirstAlbumUrl(searchHtml: String): String? {
        return albumLinkRegex.find(searchHtml)?.groupValues?.get(1)
    }

    fun parseBedethequeSearchResultsHtml(html: String, limit: Int = 6): List<MetadataSearchCandidate> {
        if (html.isBlank()) return emptyList()
        val results = mutableListOf<MetadataSearchCandidate>()
        val seenUrls = mutableSetOf<String>()

        for (match in searchResultItemRegex.findAll(html)) {
            if (results.size >= limit) break
            val url = match.groupValues[1]
            if (!seenUrls.add(url)) continue
            val innerText = cleanText(match.groupValues[2])
            if (innerText.length < 2) continue
            if (
                innerText.contains("bedetheque", ignoreCase = true) ||
                innerText.contains("rechercher", ignoreCase = true) ||
                innerText.contains("voir l'album", ignoreCase = true)
            ) {
                continue
            }

            val windowEnd = (match.range.last + 1200).coerceAtMost(html.length)
            val windowStart = (match.range.first - 600).coerceAtLeast(0)
            val snippet = html.substring(windowStart, windowEnd)
            val coverUrl = bedethequeCoverRegex.find(snippet)?.value
                ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }
            val parenMatch = Regex(
                """^(.+?)\s*\(\s*(?:Tome|T\.?|Vol\.?)\s*(\d+(?:[.,]\d+)?)\s*\)""",
                RegexOption.IGNORE_CASE
            ).find(innerText)
            val parsedSeries = SagaNameNormalizer.extractSeriesFromTitle(innerText)
            val resolvedSeriesName = SeriesNameGuard.sanitize(
                parsedSeries?.seriesName ?: parenMatch?.groupValues?.get(1)?.trim()
            )
            val resolvedSeriesVol = if (resolvedSeriesName != null) {
                parsedSeries?.volumeNumber
                    ?: parenMatch?.groupValues?.get(2)?.replace(',', '.')?.toDoubleOrNull()
            } else {
                null
            }
            val cleanTitle = innerText
                .replace(Regex("""\s*\(\s*Tome\s+\d+[^)]*\)""", RegexOption.IGNORE_CASE), "")
                .trim()
                .ifBlank { innerText }

            results.add(
                MetadataSearchCandidate(
                    source = "Bedetheque",
                    title = cleanTitle,
                    language = "fr",
                    coverUrl = coverUrl,
                    genres = listOf("Bande dessinée"),
                    mediaType = MediaType.PHYSICAL,
                    physicalFormat = PhysicalFormat.BD_MANGA,
                    seriesName = resolvedSeriesName,
                    seriesVolume = resolvedSeriesVol,
                    bookCategory = BookCategory.COMIC
                )
            )
        }
        return results
    }

    fun parseBedethequeAlbumHtml(html: String, queriedIsbn: String? = null): MetadataSearchCandidate? {
        if (html.isBlank()) return null

        val scenario = extractLabelValue(html, "Scénario")
        val dessin = extractLabelValue(html, "Dessin")
        val couleurs = extractLabelValue(html, "Couleurs")
        val serieFromHtml = extractLabelValue(html, "Série")
            ?: Regex("""<a[^>]*class=["'][^"']*titre[^"']*["'][^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)?.groupValues?.get(1)?.let { cleanText(it) }

        // Exiger au moins un champ d'album BD réel pour ne jamais matcher une page de recherche vide
        if (scenario.isNullOrBlank() && dessin.isNullOrBlank() && serieFromHtml.isNullOrBlank()) {
            return null
        }

        val rawOgTitle = titleMetaRegex.find(html)?.groupValues?.get(1)
            ?.let { DescriptionSanitizer.decodeHtmlEntities(it).trim() }

        val albumTitleRaw = Regex("""<span[^>]*class=["'][^"']*titre[^"']*["'][^>]*>(.*?)</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)?.let { cleanText(it) }
            ?: rawOgTitle

        if (albumTitleRaw != null && (
                albumTitleRaw.contains("bedetheque", ignoreCase = true) ||
                    albumTitleRaw.contains("recherche", ignoreCase = true) ||
                    albumTitleRaw.contains("bdgest", ignoreCase = true)
                )
        ) {
            return null
        }

        val publisher = extractLabelValue(html, "Editeur") ?: extractLabelValue(html, "Éditeur")
        val parsedOg = rawOgTitle?.let { parseOgSeriesAndVolume(it) }
        val seriesName = (serieFromHtml ?: parsedOg?.first)
            ?.let { SeriesNameGuard.sanitize(it, publisher) }

        val rawTome = extractLabelValue(html, "Tome")
            ?: albumTitleRaw
            ?: rawOgTitle
        val seriesVolume = rawTome?.let {
            Regex("""(?:tome\s*|t\.?\s*|^)(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)
                .find(it)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        } ?: parsedOg?.second

        val title = albumTitleRaw?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(seriesName, SagaNameNormalizer.formatVolumeLabel(seriesVolume))
                .joinToString(" - ")
                .takeIf { it.isNotBlank() }
            ?: return null

        val year = extractLabelValue(html, "Dépot légal")?.let {
            Regex("""(1[89]\d{2}|20[0-3]\d)""").find(it)?.groupValues?.get(1)?.toIntOrNull()
        }
        val pageCount = extractLabelValue(html, "Planches")?.let {
            Regex("""(\d{2,4})""").find(it)?.groupValues?.get(1)?.toIntOrNull()
        }

        val coverUrl = bedethequeCoverRegex.find(html)?.value
            ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }
            ?: imageMetaRegex.find(html)?.groupValues?.get(1)
                ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }

        val rawDesc = Regex("""<p[^>]*itemprop=["']description["'][^>]*>(.*?)</p>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)
            ?: descMetaRegex.find(html)?.groupValues?.get(1)
        val cleanDesc = DescriptionSanitizer.sanitizeOrNull(rawDesc)

        val authors = buildList {
            scenario?.split(",")?.forEach { a ->
                val clean = a.trim()
                if (clean.isNotEmpty() && !clean.equals("<Indéterminé>", ignoreCase = true)) add(clean)
            }
            if (isEmpty() && !dessin.isNullOrBlank()) {
                add(dessin)
            }
        }.distinct()

        val cleanIsbn = queriedIsbn?.let { IsbnUtils.sanitize(it) }
        return MetadataSearchCandidate(
            source = "Bedetheque",
            isbn13 = cleanIsbn?.takeIf { IsbnUtils.isValidIsbn13(it) },
            isbn10 = cleanIsbn?.takeIf { IsbnUtils.isValidIsbn10(it) },
            title = title,
            authors = authors,
            publisher = publisher,
            publishedYear = year,
            pageCount = pageCount,
            language = "fr",
            description = cleanDesc,
            coverUrl = coverUrl,
            genres = listOf("Bande dessinée"),
            mediaType = MediaType.PHYSICAL,
            physicalFormat = PhysicalFormat.BD_MANGA,
            seriesName = seriesName,
            seriesVolume = seriesVolume,
            bookCategory = BookCategory.COMIC,
            illustrator = dessin?.takeIf { it.isNotBlank() && !it.equals("<Indéterminé>", ignoreCase = true) },
            colorist = couleurs?.takeIf { it.isNotBlank() && !it.equals("<N&B>", ignoreCase = true) && !it.equals("<Indéterminé>", ignoreCase = true) }
        )
    }

    private fun parseOgSeriesAndVolume(raw: String): Pair<String, Double?>? {
        val m = Regex("""^(.+?)\s*-\s*Tome\s+(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE).find(raw)
        if (m != null) {
            return m.groupValues[1].trim() to m.groupValues[2].replace(',', '.').toDoubleOrNull()
        }
        return null
    }

    private fun extractLabelValue(html: String, label: String): String? {
        val pattern = Regex(
            """<label[^>]*>\s*${Regex.escape(label)}\s*:?\s*</label>\s*(?:<span[^>]*>)?(.*?)(?:</span>|</li>)""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        val raw = pattern.find(html)?.groupValues?.get(1) ?: return null
        return cleanText(raw).takeIf { it.isNotBlank() }
    }

    private fun cleanText(raw: String): String {
        return DescriptionSanitizer.decodeHtmlEntities(raw.replace(Regex("<[^>]+>"), " "))
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

@Singleton
class ComicMetadataSource @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val client: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun fetchByIsbn(rawIsbn: String): MetadataSearchCandidate? {
        val clean = IsbnUtils.sanitize(rawIsbn)
        if (clean.length != 10 && clean.length != 13) return null
        val encoded = URLEncoder.encode(clean, StandardCharsets.UTF_8.toString())
        val searchUrl = "https://www.bedetheque.com/search/albums?RechId=&RechSerie=&RechTitre=&RechEditeur=&RechCollection=&RechStyle=&RechAuteur=&RechISBN=$encoded"
        val searchHtml = fetchHtml(searchUrl) ?: return null

        ComicHtmlParser.parseBedethequeAlbumHtml(searchHtml, clean)?.let { return it }

        val albumUrl = ComicHtmlParser.extractFirstAlbumUrl(searchHtml) ?: return null
        val albumHtml = fetchHtml(albumUrl) ?: return null
        return ComicHtmlParser.parseBedethequeAlbumHtml(albumHtml, clean)
    }

    suspend fun searchByTitle(query: String, limit: Int = 6): List<MetadataSearchCandidate> {
        val clean = query.trim()
        if (clean.length < 2) return emptyList()
        val encoded = URLEncoder.encode(clean, StandardCharsets.UTF_8.toString())
        val searchUrl = "https://www.bedetheque.com/search/albums?RechId=&RechSerie=$encoded&RechTitre=$encoded&RechEditeur=&RechCollection=&RechStyle=&RechAuteur=&RechISBN="
        val html = fetchHtml(searchUrl) ?: return emptyList()
        return ComicHtmlParser.parseBedethequeSearchResultsHtml(html, limit = limit)
    }

    private suspend fun fetchHtml(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", "fr-FR,fr;q=0.9")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }
}
