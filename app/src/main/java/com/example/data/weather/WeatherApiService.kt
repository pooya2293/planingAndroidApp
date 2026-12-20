package com.example.data.weather

import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class OpenMeteoHourly(
    val time: List<String> = emptyList(),
    @param:Json(name = "temperature_2m") val temperature2m: List<Double?> = emptyList(),
    @param:Json(name = "weather_code") val weatherCode: List<Int?> = emptyList(),
    @param:Json(name = "is_day") val isDay: List<Int?> = emptyList()
)

data class OpenMeteoForecastResponse(
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val timezone: String? = null,
    val hourly: OpenMeteoHourly? = null
)

interface WeatherApiService {
    @GET("v1/forecast")
    suspend fun getHourlyForecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("start_date") startDate: String,
        @Query("end_date") endDate: String,
        @Query("timezone") timezone: String,
        @Query("hourly") hourly: String = "temperature_2m,weather_code,is_day"
    ): OpenMeteoForecastResponse

    companion object {
        private const val BASE_URL = "https://api.open-meteo.com/"

        fun createDefault(): WeatherApiService {
            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
            val okHttp = OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(okHttp)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(WeatherApiService::class.java)
        }
    }
}
