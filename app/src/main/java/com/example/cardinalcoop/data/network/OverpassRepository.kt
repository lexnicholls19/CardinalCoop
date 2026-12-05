package com.example.cardinalcoop.data.network

import com.example.cardinalcoop.data.model.OverpassResponse
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class OverpassRepository(
    private val mirrorUrls: List<String> = listOf(
        "https://overpass-api.de/api/",
        "https://overpass.kumi.systems/api/",
        "https://maps.mail.ru/osm/tools/overpass/api/"
    )
) {
    /**
     * Fetches the road network from Overpass API, automatically falling back to mirror instances
     * in priority order if HTTP 502, 503, 504, 429, timeout, or network errors occur.
     */
    suspend fun fetchRoadNetwork(query: String): OverpassResponse {
        var lastException: Exception? = null

        for (baseUrl in mirrorUrls) {
            try {
                val service = createApiServiceForUrl(baseUrl)
                val response = service.fetchRoadNetwork(query)
                if (response.elements.isNotEmpty()) {
                    return response
                }
            } catch (e: Exception) {
                lastException = e
            }
        }

        throw lastException ?: Exception("Servidores de Overpass no disponibles temporalmente.")
    }

    private fun createApiServiceForUrl(baseUrl: String): OverpassApiService {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("Accept", "*/*")
                    .header("User-Agent", "CardinalCoopAndroidApp/1.0")
                    .build()
                chain.proceed(request)
            }
            .addInterceptor(loggingInterceptor)
            .build()

        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OverpassApiService::class.java)
    }
}
