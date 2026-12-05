package com.lexnicholls.cardinalcoop.data.network

import android.util.Log
import com.lexnicholls.cardinalcoop.data.model.OverpassResponse
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class OverpassRepository(
    private val mirrorUrls: List<String> = listOf(
        "https://overpass-api.de/api/",
        "https://overpass.kumi.systems/api/",
        "https://lz4.overpass-api.de/api/"
    )
) {
    companion object {
        private const val TAG = "CardinalGraph"
        private const val USER_AGENT = "CardinalCoop/1.0 (Android; github.com/lexnicholls19/CardinalCoop)"
    }

    /**
     * Fetches the road network from Overpass API, automatically falling back to mirror instances
     * in priority order if HTTP 502, 503, 504, 429, timeout, or network errors occur.
     */
    suspend fun fetchRoadNetwork(query: String): OverpassResponse {
        var lastException: Exception? = null

        for (baseUrl in mirrorUrls) {
            try {
                Log.d(TAG, "Solicitando red vial a servidor Overpass: $baseUrl")
                val startTime = System.currentTimeMillis()
                val service = createApiServiceForUrl(baseUrl)
                val response = service.fetchRoadNetwork(query)
                val durationMs = System.currentTimeMillis() - startTime

                val nodeCount = response.elements.count { it.type == "node" }
                val wayCount = response.elements.count { it.type == "way" }

                Log.d(TAG, "Descarga de Overpass exitosa desde $baseUrl | Tiempo: ${durationMs} ms | Recibidos: $nodeCount nodos, $wayCount vías")

                if (response.elements.isNotEmpty()) {
                    return response
                }
            } catch (e: Exception) {
                lastException = e
                Log.d(TAG, "Error o timeout al consultar Overpass en $baseUrl: ${e.localizedMessage}")
                if (e is HttpException) {
                    val code = e.code()
                    if (code in listOf(429, 502, 503, 504)) {
                        continue
                    }
                }
            }
        }

        throw lastException ?: Exception("Servidores de Overpass no disponibles temporalmente.")
    }

    private fun createApiServiceForUrl(baseUrl: String): OverpassApiService {
        val loggingInterceptor = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(50, TimeUnit.SECONDS)
            .readTimeout(50, TimeUnit.SECONDS)
            .writeTimeout(50, TimeUnit.SECONDS)
            .callTimeout(50, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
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
