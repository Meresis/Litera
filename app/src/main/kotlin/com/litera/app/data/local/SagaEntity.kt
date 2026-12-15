package com.litera.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.litera.app.domain.model.BookCategory

@Entity(
    tableName = "sagas",
    indices = [
        Index(value = ["name"]),
        Index(value = ["mediaType"])
    ]
)
data class SagaEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val mediaType: String = BookCategory.BOOK.name,
    val totalExpectedVolumes: Int? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
