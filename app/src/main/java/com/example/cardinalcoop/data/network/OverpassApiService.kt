package com.example.cardinalcoop.data.network

import com.example.cardinalcoop.data.model.OverpassResponse
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.Headers
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

interface OverpassApiService {

    @Headers(
        "Accept: */*",
        "User-Agent: CardinalCoopAndroidApp/1.0"
    )
    @FormUrlEncoded
    @POST("interpreter")
    suspend fun fetchRoadNetwork(
        @Field("data") query: String
    ): OverpassResponse

    companion object {
        private const val BASE_URL = "https://overpass-api.de/api/"

        fun create(): OverpassApiService {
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
                .baseUrl(BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(OverpassApiService::class.java)
        }
    }
}
