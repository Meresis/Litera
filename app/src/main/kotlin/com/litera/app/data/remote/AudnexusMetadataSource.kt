package com.litera.app.data.remote

import com.google.gson.JsonParser
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.MetadataSearchCandidate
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

@Singleton
class AudnexusMetadataSource @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val client: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun fetchByAsin(rawAsin: String): MetadataSearchCandidate? {
        val asin = IsbnUtils.extractAsin(rawAsin) ?: return null
        val regions = listOf("fr", "us")
        for (region in regions) {
            val json = fetchString("https://api.audnex.us/books/$asin?region=$region") ?: continue
            val candidate = parseAudnexusJson(json, asin)
            if (candidate != null) return candidate
        }
        return null
    }

    suspend fun searchItunesAudiobooks(term: String, limit: Int = 6): List<MetadataSearchCandidate> {
        val clean = term.trim()
        if (clean.isEmpty()) return emptyList()
        val encoded = URLEncoder.encode(clean, StandardCharsets.UTF_8.toString())
        val json = fetchString("https://itunes.apple.com/search?term=$encoded&media=audiobook&country=fr&limit=$limit")
            ?: return emptyList()
        return parseItunesAudiobookList(json)
    }

    private suspend fun fetchString(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    companion object {
        private val yearRegex = Regex("""(1[89]\d{2}|20[0-3]\d)""")

        fun parseAudnexusJson(json: String, queriedAsin: String? = null): MetadataSearchCandidate? {
            if (json.isBlank()) return null
            return runCatching {
                val obj = JsonParser.parseString(json).asJsonObject
                val title = obj.get("title")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    ?.takeIf { it.isNotEmpty() } ?: return@runCatching null
                val subtitle = obj.get("subtitle")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    ?.takeIf { it.isNotEmpty() }

                val authors = obj.getAsJsonArray("authors")?.mapNotNull { elem ->
                    if (elem.isJsonObject) {
                        elem.asJsonObject.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    } else null
                }?.filter { it.isNotEmpty() }?.distinct().orEmpty()

                val narrators = obj.getAsJsonArray("narrators")?.mapNotNull { elem ->
                    if (elem.isJsonObject) {
                        elem.asJsonObject.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    } else null
                }?.filter { it.isNotEmpty() }?.distinct().orEmpty()

                val publisher = obj.get("publisherName")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val rawDate = obj.get("releaseDate")?.takeIf { it.isJsonPrimitive }?.asString
                val publishedYear = rawDate?.let { yearRegex.find(it)?.groupValues?.get(1)?.toIntOrNull() }
                val durationMinutes = obj.get("runtimeLengthMin")?.takeIf { it.isJsonPrimitive }?.asInt
                    ?.takeIf { it > 0 }
                val rawDesc = obj.get("summary")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: obj.get("description")?.takeIf { it.isJsonPrimitive }?.asString
                val cleanDesc = DescriptionSanitizer.sanitizeOrNull(rawDesc)
                val coverUrl = obj.get("image")?.takeIf { it.isJsonPrimitive }?.asString
                    ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }
                val language = obj.get("language")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    ?.lowercase()?.take(2) ?: "fr"

                val genres = obj.getAsJsonArray("genres")?.mapNotNull { elem ->
                    if (elem.isJsonObject) {
                        elem.asJsonObject.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    } else null
                }?.filter { it.isNotEmpty() }?.distinct()?.take(5).orEmpty()

                val seriesObj = obj.get("seriesPrimary")?.takeIf { it.isJsonObject }?.asJsonObject
                val seriesName = seriesObj?.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    ?.let { SeriesNameGuard.sanitize(it, publisher) }
                val seriesPos = seriesObj?.get("position")?.takeIf { it.isJsonPrimitive }?.asString
                    ?.let { Regex("""(\d+(?:[.,]\d+)?)""").find(it)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() }

                val rawIsbn = obj.get("isbn")?.takeIf { it.isJsonPrimitive }?.asString
                    ?.let { IsbnUtils.sanitize(it) }
                val finalAsin = obj.get("asin")?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.uppercase()
                    ?: queriedAsin

                MetadataSearchCandidate(
                    source = "Audnexus",
                    isbn13 = rawIsbn?.takeIf { IsbnUtils.isValidIsbn13(it) },
                    isbn10 = rawIsbn?.takeIf { IsbnUtils.isValidIsbn10(it) },
                    asin = finalAsin,
                    title = title,
                    subtitle = subtitle,
                    authors = authors,
                    publisher = publisher,
                    publishedYear = publishedYear,
                    language = language,
                    description = cleanDesc,
                    coverUrl = coverUrl,
                    genres = genres,
                    mediaType = MediaType.DIGITAL,
                    digitalFormat = DigitalFormat.AUDIOBOOK,
                    platform = "Audible",
                    seriesName = seriesName,
                    seriesVolume = seriesPos,
                    bookCategory = BookCategory.AUDIOBOOK,
                    narrator = narrators.joinToString(", ").takeIf { it.isNotBlank() },
                    durationMinutes = durationMinutes,
                    audioSource = "Audible"
                )
            }.getOrNull()
        }

        fun parseItunesAudiobookList(json: String): List<MetadataSearchCandidate> {
            if (json.isBlank()) return emptyList()
            return runCatching {
                val root = JsonParser.parseString(json).asJsonObject
                val results = root.getAsJsonArray("results") ?: return emptyList()
                results.mapNotNull { elem ->
                    if (!elem.isJsonObject) return@mapNotNull null
                    val obj = elem.asJsonObject
                    val rawTitle = (
                        obj.get("collectionName")?.takeIf { it.isJsonPrimitive }?.asString
                            ?: obj.get("trackName")?.takeIf { it.isJsonPrimitive }?.asString
                        )?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null

                    val cleanTitle = rawTitle
                        .replace(Regex("""\s*\((?:Unabridged|Version intégrale|Audiobook|Livre audio)\)\s*$""", RegexOption.IGNORE_CASE), "")
                        .trim()
                    val author = obj.get("artistName")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    val rawDesc = obj.get("description")?.takeIf { it.isJsonPrimitive }?.asString
                    val cover = obj.get("artworkUrl100")?.takeIf { it.isJsonPrimitive }?.asString
                        ?.replace("100x100bb", "600x600bb")
                        ?.let { CoverDownloadManager.normalizeHttpsUrl(it) }
                    val price = (
                        obj.get("collectionPrice")?.takeIf { it.isJsonPrimitive }?.asDouble
                            ?: obj.get("trackPrice")?.takeIf { it.isJsonPrimitive }?.asDouble
                        )?.takeIf { it in 0.5..500.0 }
                    val currency = obj.get("currency")?.takeIf { it.isJsonPrimitive }?.asString
                    val eurPrice = if (currency.equals("EUR", ignoreCase = true) || currency == null) price else null
                    val releaseYear = obj.get("releaseDate")?.takeIf { it.isJsonPrimitive }?.asString
                        ?.let { yearRegex.find(it)?.groupValues?.get(1)?.toIntOrNull() }
                    val genre = obj.get("primaryGenreName")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                    val extractedSeries = SagaNameNormalizer.extractSeriesFromTitle(cleanTitle)

                    val safeSeries = SeriesNameGuard.sanitize(extractedSeries?.seriesName)
                    MetadataSearchCandidate(
                        source = "Apple Books Audio",
                        title = cleanTitle,
                        authors = listOfNotNull(author),
                        publishedYear = releaseYear,
                        language = "fr",
                        description = DescriptionSanitizer.sanitizeOrNull(rawDesc),
                        coverUrl = cover,
                        genres = listOfNotNull(genre),
                        publisherPrice = eurPrice,
                        mediaType = MediaType.DIGITAL,
                        digitalFormat = DigitalFormat.AUDIOBOOK,
                        platform = "Apple Books",
                        seriesName = safeSeries,
                        seriesVolume = if (safeSeries != null) extractedSeries?.volumeNumber else null,
                        bookCategory = BookCategory.AUDIOBOOK,
                        audioSource = "Apple Books"
                    )
                }
            }.getOrDefault(emptyList())
        }
    }
}
