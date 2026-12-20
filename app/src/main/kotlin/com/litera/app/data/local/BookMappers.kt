package com.litera.app.data.local

import com.litera.app.domain.util.SearchTextNormalizer
import com.litera.app.domain.model.PurchasePriceSource
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.litera.app.domain.model.Book
import com.litera.app.domain.model.BookCategory
import com.litera.app.domain.model.BookCondition
import com.litera.app.domain.model.DigitalFormat
import com.litera.app.domain.model.MediaType
import com.litera.app.domain.model.PhysicalFormat
import com.litera.app.domain.model.PurchaseType
import com.litera.app.domain.model.ReadingStatus
import com.litera.app.domain.model.Saga
import com.litera.app.domain.util.GenreShelfCatalog

object BookMappers {
    private val gson = Gson()
    private val stringListType = object : TypeToken<List<String>>() {}.type

    fun encodeStringList(items: List<String>): String = gson.toJson(items)

    fun decodeStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            gson.fromJson<List<String>>(json, stringListType) ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun BookEntity.toDomain(): Book {
        return Book(
            id = id,
            isbn13 = isbn13,
            isbn10 = isbn10,
            asin = asin,
            title = title,
            subtitle = subtitle,
            authors = decodeStringList(authorsJson),
            publisher = publisher,
            publishedYear = publishedYear,
            pageCount = pageCount,
            language = language,
            description = description,
            coverUrl = coverUrl,
            localCoverPath = localCoverPath,
            genres = decodeStringList(genresJson),
            seriesName = seriesName,
            seriesVolume = seriesVolume,
            customTags = decodeStringList(customTagsJson),
            mediaType = enumValueOrDefault(mediaType, MediaType.PHYSICAL),
            physicalFormat = physicalFormat?.let { enumValueOrNull<PhysicalFormat>(it) },
            condition = condition?.let { enumValueOrNull<BookCondition>(it) },
            location = location,
            digitalFormat = digitalFormat?.let { enumValueOrNull<DigitalFormat>(it) },
            platform = platform,
            readingStatus = enumValueOrDefault(readingStatus, ReadingStatus.TO_READ),
            rating = rating,
            personalNotes = personalNotes,
            dateAdded = dateAdded,
            dateStarted = dateStarted,
            dateFinished = dateFinished,
            publisherPrice = publisherPrice,
            purchasePrice = purchasePrice,
            purchasePriceSource = purchasePriceSource?.let { enumValueOrNull<PurchasePriceSource>(it) },
            purchaseType = enumValueOrDefault(purchaseType, PurchaseType.NEW),
            estimatedResalePrice = estimatedResalePrice,
            resalePriceLastUpdated = resalePriceLastUpdated,
            isLent = isLent,
            lentTo = lentTo,
            lentDate = lentDate,
            palPriority = palPriority,
            category = enumValueOrDefault(bookCategory, BookCategory.BOOK),
            illustrator = illustrator,
            colorist = colorist,
            narrator = narrator,
            durationMinutes = durationMinutes,
            audioSource = audioSource,
            sagaId = sagaId,
            metadataLocked = metadataLocked,
            absItemId = absItemId,
            progressPercent = progressPercent,
            lastAbsSyncAt = lastAbsSyncAt,
            kindleSource = kindleSource,
            kindleContentId = kindleContentId
        )
    }

    fun Book.toEntity(): BookEntity {
        return BookEntity(
            searchNormalized = SearchTextNormalizer.buildBookSearchIndex(
                title, subtitle, authors.joinToString(" "), seriesName, publisher,
                GenreShelfCatalog.normalizeGenreList(genres).joinToString(" "), customTags.joinToString(" "),
                illustrator, colorist, narrator, description, personalNotes, isbn13, isbn10, asin
            ),
            id = id,
            isbn13 = isbn13?.takeIf { it.isNotBlank() },
            isbn10 = isbn10?.takeIf { it.isNotBlank() },
            asin = asin?.trim()?.uppercase()?.takeIf { it.isNotBlank() },
            title = title.trim(),
            subtitle = subtitle?.takeIf { it.isNotBlank() },
            authorsJson = encodeStringList(authors.filter { it.isNotBlank() }),
            publisher = publisher?.takeIf { it.isNotBlank() },
            publishedYear = publishedYear,
            pageCount = pageCount,
            language = language?.takeIf { it.isNotBlank() },
            description = description?.takeIf { it.isNotBlank() },
            coverUrl = coverUrl?.takeIf { it.isNotBlank() },
            localCoverPath = localCoverPath?.takeIf { it.isNotBlank() },
            genresJson = encodeStringList(GenreShelfCatalog.normalizeGenreList(genres)),
            seriesName = seriesName?.takeIf { it.isNotBlank() },
            seriesVolume = seriesVolume,
            customTagsJson = encodeStringList(customTags.filter { it.isNotBlank() }),
            mediaType = mediaType.name,
            physicalFormat = if (mediaType == MediaType.DIGITAL) null else physicalFormat?.name,
            condition = if (mediaType == MediaType.DIGITAL) null else condition?.name,
            location = location?.takeIf { it.isNotBlank() },
            digitalFormat = digitalFormat?.name,
            platform = platform?.takeIf { it.isNotBlank() },
            readingStatus = readingStatus.name,
            rating = rating,
            personalNotes = personalNotes?.takeIf { it.isNotBlank() },
            dateAdded = dateAdded,
            dateStarted = dateStarted,
            dateFinished = dateFinished,
            publisherPrice = publisherPrice,
            purchasePrice = purchasePrice,
            purchasePriceSource = purchasePriceSource?.name,
            purchaseType = purchaseType.name,
            estimatedResalePrice = estimatedResalePrice,
            resalePriceLastUpdated = resalePriceLastUpdated,
            isLent = isLent,
            lentTo = lentTo?.takeIf { it.isNotBlank() },
            lentDate = lentDate,
            palPriority = palPriority,
            bookCategory = category.name,
            illustrator = illustrator?.takeIf { it.isNotBlank() },
            colorist = colorist?.takeIf { it.isNotBlank() },
            narrator = narrator?.takeIf { it.isNotBlank() },
            durationMinutes = durationMinutes?.takeIf { it > 0 },
            audioSource = audioSource?.takeIf { it.isNotBlank() },
            sagaId = sagaId,
            metadataLocked = metadataLocked,
            absItemId = absItemId?.takeIf { it.isNotBlank() },
            progressPercent = progressPercent?.coerceIn(0f, 100f),
            lastAbsSyncAt = lastAbsSyncAt,
            kindleSource = kindleSource?.takeIf { it.isNotBlank() },
            kindleContentId = kindleContentId?.trim()?.uppercase()?.takeIf { it.isNotBlank() }
        )
    }

    fun SagaEntity.toDomain(): Saga = Saga(
        id = id,
        name = name,
        mediaType = enumValueOrDefault(mediaType, BookCategory.BOOK),
        totalExpectedVolumes = totalExpectedVolumes,
        description = description,
        coverUrl = coverUrl,
        createdAt = createdAt
    )

    fun Saga.toEntity(): SagaEntity = SagaEntity(
        id = id,
        name = name.trim(),
        mediaType = mediaType.name,
        totalExpectedVolumes = totalExpectedVolumes?.takeIf { it > 0 },
        description = description?.takeIf { it.isNotBlank() },
        coverUrl = coverUrl?.takeIf { it.isNotBlank() },
        createdAt = createdAt
    )

    private inline fun <reified T : Enum<T>> enumValueOrDefault(name: String?, default: T): T {
        if (name.isNullOrBlank()) return default
        return enumValueOrNull<T>(name) ?: default
    }

    private inline fun <reified T : Enum<T>> enumValueOrNull(name: String): T? {
        return enumValues<T>().firstOrNull { it.name == name }
    }
}
