package com.litera.app.data.remote.drive

import retrofit2.http.GET
import retrofit2.http.Headers

interface GitHubReleasesApi {
    @Headers("Accept: application/vnd.github+json")
    @GET("repos/Meresis/Litera/releases/latest")
    suspend fun getLatestReleaseRaw(): String
}
