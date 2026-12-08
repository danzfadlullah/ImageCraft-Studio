package com.example.engine.ai

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

@JsonClass(generateAdapter = true)
data class HfModelDto(
    @Json(name = "id") val id: String,
    @Json(name = "author") val author: String? = null,
    @Json(name = "downloads") val downloads: Long? = null,
    @Json(name = "likes") val likes: Int? = null,
    @Json(name = "tags") val tags: List<String>? = null,
    @Json(name = "private") val isPrivate: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class HfTreeEntryDto(
    @Json(name = "type") val type: String,
    @Json(name = "path") val path: String,
    @Json(name = "size") val size: Long? = null
)

interface HuggingFaceApiService {

    @GET("api/models")
    suspend fun searchModels(
        @Query("search") query: String,
        @Query("sort") sort: String = "downloads",
        @Query("direction") direction: String = "-1",
        @Query("limit") limit: Int = 20,
        @Header("Authorization") authHeader: String? = null
    ): Response<List<HfModelDto>>

    @GET("api/models/{repoId}/tree/{revision}")
    suspend fun listRepoFiles(
        @Path("repoId", encoded = true) repoId: String,
        @Path("revision") revision: String = "main",
        @Header("Authorization") authHeader: String? = null
    ): Response<List<HfTreeEntryDto>>

    @Streaming
    @GET("{repoId}/resolve/{revision}/{filePath}")
    suspend fun downloadFile(
        @Path("repoId", encoded = true) repoId: String,
        @Path("revision") revision: String = "main",
        @Path("filePath", encoded = true) filePath: String,
        @Header("Authorization") authHeader: String? = null
    ): Response<ResponseBody>
}
