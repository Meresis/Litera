package com.litera.app.data.remote.audiobookshelf

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.litera.app.domain.model.AudiobookshelfLibrary
import com.litera.app.domain.util.DescriptionSanitizer
import com.litera.app.domain.util.SagaNameNormalizer

object AudiobookshelfJsonParser {

    fun parseMe(json: String): AbsMeResponse {
        val root = JsonParser.parseString(json).asJsonObject
        val username = root.stringOrNull("username")
            ?: root.objOrNull("user")?.stringOrNull("username")
            ?: "Utilisateur"
        val progressArray = root.arrayOrNull("mediaProgress") ?: JsonArray()
        val progressList = progressArray.mapNotNull { elem ->
            val obj = elem.asObjOrNull() ?: return@mapNotNull null
            val itemId = obj.stringOrNull("libraryItemId") ?: return@mapNotNull null
            AbsMediaProgress(
                libraryItemId = itemId,
                progress = obj.doubleOrNull("progress") ?: 0.0,
                isFinished = obj.booleanOrNull("isFinished") ?: false,
                finishedAt = obj.longOrNull("finishedAt")?.takeIf { it > 0L },
                lastUpdate = obj.longOrNull("lastUpdate")?.takeIf { it > 0L }
            )
        }
        return AbsMeResponse(username = username, mediaProgress = progressList)
    }

    /** Filtre les bibliothèques ABS pour ne retenir que les bibliothèques de type `book` (hors podcasts). */
    fun parseBookLibraries(json: String): List<AudiobookshelfLibrary> {
        val root = JsonParser.parseString(json).asJsonObject
        val arr = root.arrayOrNull("libraries") ?: return emptyList()
        return arr.mapNotNull { elem ->
            val obj = elem.asObjOrNull() ?: return@mapNotNull null
            val id = obj.stringOrNull("id") ?: return@mapNotNull null
            val name = obj.stringOrNull("name") ?: "Bibliothèque audio"
            val mediaType = obj.stringOrNull("mediaType") ?: "book"
            if (!mediaType.equals("book", ignoreCase = true)) return@mapNotNull null
            AudiobookshelfLibrary(id = id, name = name, mediaType = mediaType)
        }
    }

    fun parseLibraryItemsPage(json: String): AbsLibraryItemsPage {
        val root = JsonParser.parseString(json).asJsonObject
        val arr = root.arrayOrNull("results") ?: JsonArray()
        val skipped = mutableListOf<AbsSkippedItem>()
        val items = arr.mapNotNull { element ->
            val obj = element.asObjOrNull()
            val item = obj?.let(::parseLibraryItem)
            if (item == null) {
                val id = obj?.stringOrNull("id")?.takeIf { it.isNotBlank() }
                val reason = when {
                    id == null -> AbsSkipReason.MISSING_ID
                    obj.objOrNull("media")?.objOrNull("metadata") == null -> AbsSkipReason.MISSING_MEDIA_METADATA
                    else -> AbsSkipReason.MISSING_TITLE
                }
                skipped += AbsSkippedItem(id, reason)
            }
            item
        }
        return AbsLibraryItemsPage(
            results = items,
            total = root.intOrNull("total") ?: items.size,
            limit = root.intOrNull("limit") ?: 100,
            page = root.intOrNull("page") ?: 0,
            rawResultsCount = arr.size(),
            skippedItems = skipped
        )
    }

    private fun parseLibraryItem(obj: JsonObject): AbsLibraryItem? {
        val id = obj.stringOrNull("id")?.takeIf { it.isNotBlank() } ?: return null
        val libraryId = obj.stringOrNull("libraryId")
        val media = obj.objOrNull("media") ?: return null
        val meta = media.objOrNull("metadata") ?: return null
        val title = meta.stringOrNull("title")?.takeIf { it.isNotBlank() } ?: return null

        val authors = parseAuthors(meta)
        val narrators = parseNarrators(meta)
        val genres = meta.arrayOrNull("genres")
            ?.mapNotNull { it.asStringOrNull()?.trim()?.takeIf { g -> g.isNotEmpty() } }
            ?.distinct()
            .orEmpty()
        val series = parseSeries(meta)

        val rawDuration = media.doubleOrNull("duration")
            ?: media.doubleOrNull("totalDuration")
        val hasCover = !media.stringOrNull("coverPath").isNullOrBlank()
        val description = DescriptionSanitizer.sanitizeOrNull(meta.stringOrNull("description"))
            ?: meta.stringOrNull("description")

        return AbsLibraryItem(
            id = id,
            libraryId = libraryId,
            title = title.trim(),
            subtitle = meta.stringOrNull("subtitle")?.trim()?.takeIf { it.isNotEmpty() },
            authors = authors,
            narrators = narrators,
            description = description,
            publisher = meta.stringOrNull("publisher")?.trim()?.takeIf { it.isNotEmpty() },
            publishedYear = meta.yearOrNull("publishedYear"),
            durationSeconds = rawDuration?.takeIf { it > 0.0 },
            asin = meta.stringOrNull("asin")?.trim()?.uppercase()?.takeIf { it.isNotEmpty() },
            isbn = meta.stringOrNull("isbn")?.trim()?.takeIf { it.isNotEmpty() },
            genres = genres,
            series = series,
            hasCover = hasCover
        )
    }

    private fun parseAuthors(meta: JsonObject): List<String> {
        val list = meta.arrayOrNull("authors")
            ?.mapNotNull { elem ->
                elem.asObjOrNull()?.stringOrNull("name")
                    ?: elem.asStringOrNull()
            }
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            .orEmpty()
        if (list.isNotEmpty()) return list
        return meta.stringOrNull("authorName")
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }

    private fun parseNarrators(meta: JsonObject): List<String> {
        val list = meta.arrayOrNull("narrators")
            ?.mapNotNull { elem ->
                elem.asStringOrNull() ?: elem.asObjOrNull()?.stringOrNull("name")
            }
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            .orEmpty()
        if (list.isNotEmpty()) return list
        return meta.stringOrNull("narratorName")
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }

    private fun parseSeries(meta: JsonObject): List<AbsSeriesEntry> {
        val entries = meta.arrayOrNull("series")?.mapNotNull { elem ->
            val obj = elem.asObjOrNull() ?: return@mapNotNull null
            val name = obj.stringOrNull("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val seq = obj.stringOrNull("sequence")
                ?.replace(',', '.')
                ?.trim()
                ?.toDoubleOrNull()
                ?: obj.doubleOrNull("sequence")
            AbsSeriesEntry(name = name, sequence = seq)
        }.orEmpty()
        if (entries.isNotEmpty()) return entries

        val rawSeriesName = meta.stringOrNull("seriesName")?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val firstPart = rawSeriesName.split(",").firstOrNull()?.trim().orEmpty()
        if (firstPart.isEmpty()) return emptyList()
        val hashIdx = firstPart.lastIndexOf('#')
        return if (hashIdx > 0) {
            val name = SagaNameNormalizer.cleanSeriesName(firstPart.substring(0, hashIdx))
            val seq = firstPart.substring(hashIdx + 1).replace(',', '.').trim().toDoubleOrNull()
            if (name.isNotBlank()) listOf(AbsSeriesEntry(name = name, sequence = seq)) else emptyList()
        } else {
            val clean = SagaNameNormalizer.cleanSeriesName(firstPart)
            if (clean.isNotBlank()) listOf(AbsSeriesEntry(name = clean, sequence = null)) else emptyList()
        }
    }

    private fun JsonElement?.asObjOrNull(): JsonObject? =
        if (this != null && isJsonObject) asJsonObject else null

    private fun JsonElement?.asStringOrNull(): String? =
        if (this != null && isJsonPrimitive) runCatching { asString }.getOrNull() else null

    private fun JsonObject.objOrNull(key: String): JsonObject? = get(key).asObjOrNull()

    private fun JsonObject.arrayOrNull(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.stringOrNull(key: String): String? =
        get(key).asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

    private fun JsonObject.intOrNull(key: String): Int? =
        get(key)?.takeIf { it.isJsonPrimitive }?.let { prim ->
            runCatching { prim.asInt }.getOrNull() ?: prim.asStringOrNull()?.toIntOrNull()
        }

    private fun JsonObject.longOrNull(key: String): Long? =
        get(key)?.takeIf { it.isJsonPrimitive }?.let { prim ->
            runCatching { prim.asLong }.getOrNull() ?: prim.asStringOrNull()?.toLongOrNull()
        }

    private fun JsonObject.doubleOrNull(key: String): Double? =
        get(key)?.takeIf { it.isJsonPrimitive }?.let { prim ->
            runCatching { prim.asDouble }.getOrNull()
                ?: prim.asStringOrNull()?.replace(',', '.')?.toDoubleOrNull()
        }

    private fun JsonObject.booleanOrNull(key: String): Boolean? =
        get(key)?.takeIf { it.isJsonPrimitive }?.let { prim ->
            runCatching { prim.asBoolean }.getOrNull()
        }

    private fun JsonObject.yearOrNull(key: String): Int? {
        val raw = intOrNull(key) ?: stringOrNull(key)?.let { s ->
            Regex("""(19|20)\d{2}""").find(s)?.value?.toIntOrNull()
        }
        return raw?.takeIf { it in 1800..2100 }
    }
}
