package com.lexnicholls.cardinalcoop.data.network

import com.lexnicholls.cardinalcoop.data.model.OverpassResponse
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.Headers
import retrofit2.http.POST

interface OverpassApiService {

    @Headers(
        "Accept: application/json",
        "User-Agent: CardinalCoop/1.0 (Android; github.com/lexnicholls19/CardinalCoop)"
    )
    @FormUrlEncoded
    @POST("interpreter")
    suspend fun fetchRoadNetwork(
        @Field("data") query: String
    ): OverpassResponse
}
