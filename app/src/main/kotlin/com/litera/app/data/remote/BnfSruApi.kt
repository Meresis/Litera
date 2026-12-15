package com.litera.app.data.remote

import retrofit2.http.GET
import retrofit2.http.Query

interface BnfSruApi {
    @GET("SRU")
    suspend fun searchByIsbn(
        @Query("version") version: String = "1.2",
        @Query("operation") operation: String = "searchRetrieve",
        @Query("query") query: String,
        @Query("recordSchema") recordSchema: String = "unimarcxchange",
        @Query("maximumRecords") maximumRecords: Int = 3
    ): String
}
