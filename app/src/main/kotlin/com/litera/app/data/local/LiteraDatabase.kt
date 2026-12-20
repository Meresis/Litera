package com.litera.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [BookEntity::class, BookFtsEntity::class, SagaEntity::class],
    version = 10,
    exportSchema = true
)
abstract class LiteraDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun sagaDao(): SagaDao
    abstract fun libraryProjectionDao(): LibraryProjectionDao
}
