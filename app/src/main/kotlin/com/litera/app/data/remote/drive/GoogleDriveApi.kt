package com.litera.app.data.remote.drive

import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface GoogleDriveApi {

    @GET("drive/v3/files")
    suspend fun listFiles(
        @Header("Authorization") authHeader: String,
        @Query("q") query: String,
        @Query("fields") fields: String = "nextPageToken,files(id,name,modifiedTime,size,md5Checksum)",
        @Query("orderBy") orderBy: String = "modifiedTime desc",
        @Query("pageSize") pageSize: Int = 50,
        @Query("pageToken") pageToken: String? = null
    ): DriveFileListResponse

    @Multipart
    @POST("upload/drive/v3/files?uploadType=multipart")
    suspend fun createFile(
        @Header("Authorization") authHeader: String,
        @Part metadata: MultipartBody.Part,
        @Part media: MultipartBody.Part,
        @Query("fields") fields: String = "id,name,modifiedTime,size,md5Checksum"
    ): DriveFileItem

    @POST("drive/v3/files")
    suspend fun createMetadataOnly(
        @Header("Authorization") authHeader: String,
        @retrofit2.http.Body metadata: RequestBody
    ): DriveFileItem

    @PATCH("upload/drive/v3/files/{fileId}?uploadType=media")
    suspend fun updateFileMedia(
        @Header("Authorization") authHeader: String,
        @Path("fileId") fileId: String,
        @retrofit2.http.Body media: RequestBody,
        @Query("fields") fields: String = "id,name,modifiedTime,size,md5Checksum"
    ): DriveFileItem

    @GET("drive/v3/files/{fileId}?alt=media")
    suspend fun downloadFile(
        @Header("Authorization") authHeader: String,
        @Path("fileId") fileId: String
    ): ResponseBody

    @DELETE("drive/v3/files/{fileId}")
    suspend fun deleteFile(
        @Header("Authorization") authHeader: String,
        @Path("fileId") fileId: String
    )
}

data class DriveFileListResponse(
    val files: List<DriveFileItem>? = null,
    val nextPageToken: String? = null
)

data class DriveFileItem(
    val id: String = "",
    val name: String = "",
    val modifiedTime: String? = null,
    val size: String? = null,
    val md5Checksum: String? = null
)
