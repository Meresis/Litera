package com.litera.app.data.local

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryProjectionDao {

    @Query("SELECT COUNT(*) FROM books WHERE readingStatus = 'WISHLIST'")
    fun observeWishlistBookCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM books WHERE readingStatus != 'WISHLIST'")
    fun observeOwnedBookCount(): Flow<Int>

    @Query(
        "SELECT DISTINCT publishedYear FROM books " +
            "WHERE readingStatus != 'WISHLIST' AND publishedYear IS NOT NULL " +
            "ORDER BY publishedYear DESC"
    )
    fun observeAvailableOwnedYears(): Flow<List<Int>>

    @Query(
        "SELECT DISTINCT TRIM(location) FROM books " +
            "WHERE readingStatus != 'WISHLIST' AND location IS NOT NULL AND TRIM(location) != '' " +
            "ORDER BY TRIM(location) ASC"
    )
    fun observeAvailableOwnedShelves(): Flow<List<String>>

    @Query(
        "SELECT genresJson FROM books " +
            "WHERE readingStatus != 'WISHLIST' AND genresJson != '[]' AND genresJson != ''"
    )
    fun observeOwnedGenresJson(): Flow<List<String>>
}
