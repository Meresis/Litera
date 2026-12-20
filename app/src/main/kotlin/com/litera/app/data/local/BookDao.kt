package com.litera.app.data.local

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {

    @RawQuery(observedEntities = [BookEntity::class])
    fun observeBooksCount(query: SupportSQLiteQuery): Flow<Int>

    @RawQuery(observedEntities = [BookEntity::class])
    fun getBooksPaged(query: SupportSQLiteQuery): PagingSource<Int, BookEntity>

    @Query("SELECT * FROM books ORDER BY dateAdded DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books ORDER BY dateAdded DESC")
    suspend fun getAllBooksOnce(): List<BookEntity>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): BookEntity?

    @Query("SELECT * FROM books WHERE isbn13 = :isbn OR isbn10 = :isbn LIMIT 1")
    suspend fun findByIsbn(isbn: String): BookEntity?

    @Query("SELECT * FROM books WHERE LOWER(asin) = LOWER(:asin) LIMIT 1")
    suspend fun findByAsin(asin: String): BookEntity?

    @Query("SELECT * FROM books WHERE absItemId = :absItemId LIMIT 1")
    suspend fun findByAbsItemId(absItemId: String): BookEntity?

    @Query("SELECT * FROM books WHERE LOWER(title) = LOWER(:title) LIMIT 10")
    suspend fun findByExactTitle(title: String): List<BookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(books: List<BookEntity>)

    @Transaction
    suspend fun replaceAll(books: List<BookEntity>) {
        deleteAll()
        upsertAll(books)
    }

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM books")
    suspend fun deleteAll()

    @Query("SELECT COUNT(*) FROM books")
    suspend fun getCount(): Int

    @Query("UPDATE books SET palPriority = :priority WHERE id = :id")
    suspend fun updatePalPriority(id: String, priority: Int)

    @Query("UPDATE books SET localCoverPath = :path WHERE id = :id")
    suspend fun updateLocalCoverPath(id: String, path: String)

    @Query("UPDATE books SET sagaId = :sagaId, seriesName = :seriesName, seriesVolume = :seriesVolume WHERE id = :bookId")
    suspend fun updateBookSaga(bookId: String, sagaId: Long?, seriesName: String?, seriesVolume: Double?)

    @Query("UPDATE books SET seriesName = :seriesName WHERE sagaId = :sagaId")
    suspend fun updateSeriesNameForSaga(sagaId: Long, seriesName: String)

    @Query("UPDATE books SET sagaId = :targetSagaId, seriesName = :targetSeriesName WHERE sagaId = :sourceSagaId")
    suspend fun reassignBooksToSaga(sourceSagaId: Long, targetSagaId: Long, targetSeriesName: String)

    @Query("UPDATE books SET sagaId = NULL, seriesName = NULL, seriesVolume = NULL WHERE sagaId = :sagaId")
    suspend fun clearSagaReference(sagaId: Long)
}
