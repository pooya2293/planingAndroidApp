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
    @Json(name = "total") val total: Int = 0,
    @Json(name = "limit") val limit: Int = 0,
    @Json(name = "start") val start: Int = 0
)

data class IconifyCollectionIndexResponse(
    @Json(name = "prefix") val prefix: String = "",
    @Json(name = "total") val total: Int = 0,
    @Json(name = "uncategorized") val uncategorized: List<String> = emptyList(),
    @Json(name = "categories") val categories: Map<String, List<String>> = emptyMap()
)

data class IconSearchPage(
    val icons: List<String>,
    val total: Int,
    val start: Int,
    val limit: Int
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
        @Query("limit") limit: Int = 48,
        @Query("start") start: Int = 0
    ): IconifySearchResponse

    @GET("collection")
    suspend fun fetchCollectionIndex(
        @Query("prefix") prefix: String
    ): IconifyCollectionIndexResponse

    @GET("{prefix}.json")
    suspend fun fetchIconVectors(
        @Path("prefix") prefix: String,
        @Query("icons") iconsCommaSeparated: String
    ): IconifyCollectionDataResponse
}

interface IconRemoteDataSource {
    suspend fun search(keyword: String, limit: Int = 24): List<String>
    suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord>

    suspend fun searchPage(keyword: String, limit: Int = 48, start: Int = 0): Result<IconSearchPage> {
        return try {
            val list = search(keyword, start + limit)
            val slice = if (start >= list.size) emptyList() else list.drop(start).take(limit)
            Result.success(IconSearchPage(icons = slice, total = list.size, start = start, limit = limit))
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun fetchCollectionIcons(prefix: String): Result<List<String>> {
        return Result.success(emptyList())
    }
}

class IconifyApiClient(
    private val service: IconifyRetrofitService = defaultService()
) : IconRemoteDataSource {

    override suspend fun search(keyword: String, limit: Int): List<String> {
        return searchPage(keyword = keyword, limit = limit, start = 0)
            .map { it.icons }
            .getOrDefault(emptyList())
    }

    override suspend fun searchPage(keyword: String, limit: Int, start: Int): Result<IconSearchPage> {
        return try {
            val res = service.searchIcons(
                query = keyword,
                prefixes = PREFERRED_PREFIXES,
                limit = limit,
                start = start
            )
            Result.success(
                IconSearchPage(
                    icons = res.icons,
                    total = res.total,
                    start = res.start,
                    limit = limit
                )
            )
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun fetchCollectionIcons(prefix: String): Result<List<String>> {
        return try {
            val res = service.fetchCollectionIndex(prefix)
            val names = LinkedHashSet<String>(res.uncategorized.size + 256)
            res.uncategorized.forEach { if (it.isNotBlank()) names.add("$prefix:$it") }
            res.categories.values.forEach { catList ->
                catList.forEach { if (it.isNotBlank()) names.add("$prefix:$it") }
            }
            Result.success(names.toList())
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override suspend fun fetchVectors(prefix: String, names: List<String>): Map<String, CachedSvgRecord> {
        if (names.isEmpty()) return emptyMap()
        return try {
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
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    companion object {
        const val BASE_URL = "https://api.iconify.design/"
        const val PREFERRED_PREFIXES = "lucide,tabler,material-symbols-light,mdi"
        val BROWSE_PREFIXES = listOf("lucide", "tabler", "material-symbols-light", "mdi")

        private fun defaultService(): IconifyRetrofitService {
            val client = OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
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
