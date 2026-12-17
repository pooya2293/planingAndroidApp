package com.example.icons

import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class IconifySearchResponse(
    @Json(name = "icons") val icons: List<String> = emptyList(),
    @Json(name = "total") val total: Int = 0
)

data class IconifyIconItemDto(
    @Json(name = "body") val body: String = "",
    @Json(name = "width") val width: Float? = null,
    @Json(name = "height") val height: Float? = null
)

data class IconifyCollectionDataResponse(
    @Json(name = "prefix") val prefix: String = "",
    @Json(name = "width") val width: Float = 24f,
    @Json(name = "height") val height: Float = 24f,
    @Json(name = "icons") val icons: Map<String, IconifyIconItemDto> = emptyMap()
)

interface IconifyRetrofitService {
    @GET("search")
    suspend fun searchIcons(
        @Query("query") query: String,
        @Query("prefixes") prefixes: String = "lucide,tabler,material-symbols-light,mdi",
        @Query("limit") limit: Int = 24
    ): IconifySearchResponse

    @GET("{prefix}.json")
    suspend fun fetchIconVectors(
        @Path("prefix") prefix: String,
        @Query("icons") iconsCommaSeparated: String
    ): IconifyCollectionDataResponse
}

interface IconRemoteDataSource {
    suspend fun search(keyword: String, limit: Int = 24): List<String>
    suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord>
}

class IconifyApiClient(
    private val service: IconifyRetrofitService = defaultService()
) : IconRemoteDataSource {

    override suspend fun search(keyword: String, limit: Int): List<String> {
        return runCatching {
            service.searchIcons(
                query = keyword,
                prefixes = PREFERRED_PREFIXES,
                limit = limit
            ).icons
        }.getOrDefault(emptyList())
    }

    override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> {
        if (names.isEmpty()) return emptyMap()
        return runCatching {
            val res = service.fetchIconVectors(
                prefix = prefix,
                iconsCommaSeparated = names.joinToString(",")
            )
            val defaultW = if (res.width > 0f) res.width else 24f
            val defaultH = if (res.height > 0f) res.height else 24f
            res.icons.mapNotNull { (name, dto) ->
                if (dto.body.isBlank()) null
                else {
                    "$prefix:$name" to CachedSvgRecord(
                        width = dto.width ?: defaultW,
                        height = dto.height ?: defaultH,
                        body = dto.body
                    )
                }
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    companion object {
        const val BASE_URL = "https://api.iconify.design/"
        const val PREFERRED_PREFIXES = "lucide,tabler,material-symbols-light,mdi"

        private fun defaultService(): IconifyRetrofitService {
            val client = OkHttpClient.Builder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build()
            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(IconifyRetrofitService::class.java)
        }
    }
}
