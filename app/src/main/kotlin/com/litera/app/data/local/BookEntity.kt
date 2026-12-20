package com.litera.app.data.local

import androidx.room.FtsOptions
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import com.litera.app.domain.model.BookCategory

@Entity(
    tableName = "books",
    foreignKeys = [
        ForeignKey(
            entity = SagaEntity::class,
            parentColumns = ["id"],
            childColumns = ["sagaId"],
            onDelete = ForeignKey.SET_NULL,
            onUpdate = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["isbn13"]),
        Index(value = ["isbn10"]),
        Index(value = ["asin"]),
        Index(value = ["title"]),
        Index(value = ["readingStatus"]),
        Index(value = ["mediaType"]),
        Index(value = ["bookCategory"]),
        Index(value = ["seriesName"]),
        Index(value = ["sagaId"]),
        Index(value = ["dateAdded"]),
        Index(value = ["rating"]),
        Index(value = ["isLent"]),
        Index(value = ["absItemId"]),
        Index(value = ["kindleContentId"])
    ]
)
data class BookEntity(
    @PrimaryKey
    val id: String,
    val isbn13: String?,
    val isbn10: String?,
    val asin: String? = null,
    val title: String,
    val subtitle: String?,
    val authorsJson: String,
    val publisher: String?,
    val publishedYear: Int?,
    val pageCount: Int?,
    val language: String?,
    val description: String?,
    val coverUrl: String?,
    val localCoverPath: String?,
    val genresJson: String,
    val seriesName: String?,
    val seriesVolume: Double?,
    val customTagsJson: String,
    val mediaType: String,
    val physicalFormat: String?,
    val condition: String?,
    val location: String?,
    val digitalFormat: String?,
    val platform: String?,
    val readingStatus: String,
    val rating: Float,
    val personalNotes: String?,
    val dateAdded: Long,
    val dateStarted: Long?,
    val dateFinished: Long?,
    val publisherPrice: Double?,
    val purchasePrice: Double?,
    val purchaseType: String,
    val estimatedResalePrice: Double?,
    val resalePriceLastUpdated: Long?,
    val isLent: Boolean,
    val lentTo: String?,
    val lentDate: Long?,
    val palPriority: Int = 0,
    val bookCategory: String = BookCategory.BOOK.name,
    val illustrator: String? = null,
    val colorist: String? = null,
    val narrator: String? = null,
    val durationMinutes: Int? = null,
    val audioSource: String? = null,
    val sagaId: Long? = null,
    val metadataLocked: Boolean = false,
    val absItemId: String? = null,
    val progressPercent: Float? = null,
    val lastAbsSyncAt: Long? = null,
    val kindleSource: String? = null,
    val kindleContentId: String? = null,
    val purchasePriceSource: String? = null,
    @ColumnInfo(defaultValue = "''") val searchNormalized: String = ""
)

@Fts4(contentEntity = BookEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "books_fts")
data class BookFtsEntity(
    val title: String,
    val subtitle: String?,
    val authorsJson: String,
    val seriesName: String?,
    val isbn13: String?,
    val isbn10: String?,
    val asin: String?,
    val description: String?,
    val personalNotes: String?,
    val publisher: String?,
    val genresJson: String,
    val customTagsJson: String,
    val illustrator: String?,
    val colorist: String?,
    val narrator: String?,
    val searchNormalized: String
)
