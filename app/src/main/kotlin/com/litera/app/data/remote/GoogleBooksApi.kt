package com.litera.app.data.remote

import retrofit2.http.GET
import retrofit2.http.Query

interface GoogleBooksApi {
    @GET("volumes")
    suspend fun searchVolumes(
        @Query("q") query: String,
        @Query("maxResults") maxResults: Int = 10,
        @Query("langRestrict") langRestrict: String? = null
    ): GoogleBooksResponse
}

data class GoogleBooksResponse(
    val totalItems: Int = 0,
    val items: List<GoogleVolumeItem>? = null
)

data class GoogleVolumeItem(
    val id: String? = null,
    val volumeInfo: GoogleVolumeInfo? = null,
    val saleInfo: GoogleSaleInfo? = null
)

data class GoogleVolumeInfo(
    val title: String? = null,
    val subtitle: String? = null,
    val authors: List<String>? = null,
    val publisher: String? = null,
    val publishedDate: String? = null,
    val description: String? = null,
    val industryIdentifiers: List<GoogleIndustryIdentifier>? = null,
    val pageCount: Int? = null,
    val categories: List<String>? = null,
    val imageLinks: GoogleImageLinks? = null,
    val language: String? = null
)

data class GoogleIndustryIdentifier(
    val type: String? = null,
    val identifier: String? = null
)

data class GoogleImageLinks(
    val smallThumbnail: String? = null,
    val thumbnail: String? = null,
    val medium: String? = null,
    val large: String? = null,
    val extraLarge: String? = null
)

data class GoogleSaleInfo(
    val listPrice: GooglePrice? = null,
    val retailPrice: GooglePrice? = null
)

data class GooglePrice(
    val amount: Double? = null,
    val currencyCode: String? = null
)
