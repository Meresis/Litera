package com.litera.app.data.remote

import com.google.gson.JsonElement
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface OpenLibraryApi {
    @GET("api/books")
    suspend fun getBooksByIsbn(
        @Query("bibkeys") bibkeys: String,
        @Query("format") format: String = "json",
        @Query("jscmd") jscmd: String = "data"
    ): Map<String, OpenLibraryBookData>

    @GET("isbn/{isbn}.json")
    suspend fun getEditionByIsbn(
        @Path("isbn") isbn: String
    ): OpenLibraryEditionResponse

    @GET("{workPath}.json")
    suspend fun getWork(
        @Path(value = "workPath", encoded = true) workPath: String
    ): OpenLibraryWorkResponse

    @GET("search.json")
    suspend fun search(
        @Query("q") query: String,
        @Query("limit") limit: Int = 15
    ): OpenLibrarySearchResponse
}

data class OpenLibraryBookData(
    val title: String? = null,
    val subtitle: String? = null,
    val authors: List<OpenLibraryName>? = null,
    val publishers: List<OpenLibraryName>? = null,
    val publish_date: String? = null,
    val number_of_pages: Int? = null,
    val subjects: List<OpenLibraryName>? = null,
    val cover: OpenLibraryCover? = null,
    val notes: JsonElement? = null
)

data class OpenLibraryName(
    val name: String? = null
)

data class OpenLibraryCover(
    val small: String? = null,
    val medium: String? = null,
    val large: String? = null
)

data class OpenLibrarySearchResponse(
    val docs: List<OpenLibrarySearchDoc>? = null
)

data class OpenLibrarySearchDoc(
    val title: String? = null,
    val subtitle: String? = null,
    val author_name: List<String>? = null,
    val publisher: List<String>? = null,
    val first_publish_year: Int? = null,
    val isbn: List<String>? = null,
    val number_of_pages_median: Int? = null,
    val subject: List<String>? = null,
    val cover_i: Long? = null,
    val language: List<String>? = null,
    val series: List<String>? = null
)

data class OpenLibraryEditionResponse(
    val title: String? = null,
    val subtitle: String? = null,
    val publishers: List<String>? = null,
    val publish_date: String? = null,
    val number_of_pages: Int? = null,
    val description: JsonElement? = null,
    val works: List<OpenLibraryKeyRef>? = null,
    val covers: List<Long>? = null,
    val series: List<String>? = null
)

data class OpenLibraryKeyRef(
    val key: String? = null
)

data class OpenLibraryWorkResponse(
    val description: JsonElement? = null,
    val subjects: List<String>? = null
)
