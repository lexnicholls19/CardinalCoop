package com.lexnicholls.cardinalcoop.data.network

import com.lexnicholls.cardinalcoop.data.model.NominatimPlace
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface NominatimApiService {

    @Headers(
        "Accept: application/json",
        "User-Agent: CardinalCoop/1.0 (Android; github.com/lexnicholls19/CardinalCoop)"
    )
    @GET("search")
    suspend fun searchPlaces(
        @Query("q") query: String,
        @Query("format") format: String = "json",
        @Query("accept-language") acceptLanguage: String = "es",
        @Query("countrycodes") countryCodes: String? = "co",
        @Query("viewbox") viewBox: String? = null,
        @Query("bounded") bounded: Int = 0,
        @Query("limit") limit: Int = 5,
        @Query("addressdetails") addressDetails: Int = 1
    ): List<NominatimPlace>

    companion object {
        private const val BASE_URL = "https://nominatim.openstreetmap.org/"
        private const val USER_AGENT = "CardinalCoop/1.0 (Android; github.com/lexnicholls19/CardinalCoop)"

        fun create(): NominatimApiService {
            val loggingInterceptor = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }

            val okHttpClient = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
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
                .baseUrl(BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(NominatimApiService::class.java)
        }
    }
}
