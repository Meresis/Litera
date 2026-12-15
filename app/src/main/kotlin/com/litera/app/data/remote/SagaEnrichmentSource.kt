package com.litera.app.data.remote

import com.google.gson.JsonParser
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

data class EnrichedSeriesInfo(
    val seriesName: String,
    val volumeNumber: Double? = null,
    val totalVolumes: Int? = null
)

object WikidataSeriesParser {

    fun parseFirstEntityIdFromSearch(json: String): String? {
        if (json.isBlank()) return null
        return runCatching {
            val root = JsonParser.parseString(json).asJsonObject
            val arr = root.getAsJsonArray("search") ?: return null
            arr.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject?.get("id")?.asString
        }.getOrNull()
    }

    fun parseSeriesClaimRef(entityJson: String, entityId: String): Pair<String, Double?>? {
        if (entityJson.isBlank()) return null
        return runCatching {
            val root = JsonParser.parseString(entityJson).asJsonObject
            val entity = root.getAsJsonObject("entities")?.getAsJsonObject(entityId) ?: return null
            val claims = entity.getAsJsonObject("claims") ?: return null
            val p179Array = claims.getAsJsonArray("P179") ?: return null
            val firstClaim = p179Array.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject ?: return null

            val seriesId = firstClaim
                .getAsJsonObject("mainsnak")
                ?.getAsJsonObject("datavalue")
                ?.getAsJsonObject("value")
                ?.get("id")
                ?.asString ?: return null

            val ordinalRaw = firstClaim
                .getAsJsonObject("qualifiers")
                ?.getAsJsonArray("P1545")
                ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                ?.getAsJsonObject("datavalue")
                ?.get("value")
                ?.takeIf { it.isJsonPrimitive }
                ?.asString
                ?: claims.getAsJsonArray("P1545")
                    ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
                    ?.getAsJsonObject("mainsnak")
                    ?.getAsJsonObject("datavalue")
                    ?.get("value")
                    ?.takeIf { it.isJsonPrimitive }
                    ?.asString

            val volumeNumber = ordinalRaw?.replace(',', '.')?.toDoubleOrNull()
            seriesId to volumeNumber
        }.getOrNull()
    }

    fun parseSeriesLabelAndCount(seriesEntityJson: String, seriesEntityId: String): Pair<String, Int?>? {
        if (seriesEntityJson.isBlank()) return null
        return runCatching {
            val root = JsonParser.parseString(seriesEntityJson).asJsonObject
            val entity = root.getAsJsonObject("entities")?.getAsJsonObject(seriesEntityId) ?: return null
            val labels = entity.getAsJsonObject("labels")
            val name = labels?.getAsJsonObject("fr")?.get("value")?.asString
                ?: labels?.getAsJsonObject("en")?.get("value")?.asString
                ?: return null

            val claims = entity.getAsJsonObject("claims")
            val totalVolumes = extractIntClaim(claims, "P1114")
                ?: extractIntClaim(claims, "P2635")
            SagaNameNormalizer.cleanSeriesName(name).ifBlank { name } to totalVolumes
        }.getOrNull()
    }

    private fun extractIntClaim(claims: com.google.gson.JsonObject?, propId: String): Int? {
        val raw = claims?.getAsJsonArray(propId)
            ?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?.getAsJsonObject("mainsnak")
            ?.getAsJsonObject("datavalue")
            ?.getAsJsonObject("value")
            ?.get("amount")
            ?.takeIf { it.isJsonPrimitive }
            ?.asString ?: return null
        return raw.removePrefix("+").toDoubleOrNull()?.toInt()?.takeIf { it > 0 }
    }
}

@Singleton
class SagaEnrichmentSource @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val client: OkHttpClient by lazy {
        okHttpClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    suspend fun enrichSeries(
        title: String,
        author: String? = null,
        isbn13: String? = null
    ): EnrichedSeriesInfo? {
        val queryCandidates = buildList {
            isbn13?.let { IsbnUtils.sanitize(it) }?.takeIf { it.isNotEmpty() }?.let { add(it) }
            val titleClean = title.trim()
            if (titleClean.isNotEmpty()) {
                if (!author.isNullOrBlank()) add("$titleClean $author")
                add(titleClean)
            }
        }.distinct()

        for (q in queryCandidates) {
            val encoded = URLEncoder.encode(q, StandardCharsets.UTF_8.toString())
            val searchJson = fetchString(
                "https://www.wikidata.org/w/api.php?action=wbsearchentities&search=$encoded&language=fr&limit=2&format=json"
            ) ?: continue
            val entityId = WikidataSeriesParser.parseFirstEntityIdFromSearch(searchJson) ?: continue
            val entityJson = fetchString(
                "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=$entityId&props=claims&format=json"
            ) ?: continue
            val (seriesId, volume) = WikidataSeriesParser.parseSeriesClaimRef(entityJson, entityId)
                ?: continue
            val seriesJson = fetchString(
                "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=$seriesId&props=labels|claims&languages=fr|en&format=json"
            ) ?: continue
            val (seriesName, totalCount) = WikidataSeriesParser.parseSeriesLabelAndCount(seriesJson, seriesId)
                ?: continue
            val safeSeriesName = SeriesNameGuard.sanitize(seriesName) ?: continue
            return EnrichedSeriesInfo(
                seriesName = safeSeriesName,
                volumeNumber = volume,
                totalVolumes = totalCount
            )
        }
        return null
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
}
