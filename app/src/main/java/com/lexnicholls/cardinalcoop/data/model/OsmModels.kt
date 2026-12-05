package com.lexnicholls.cardinalcoop.data.model

import com.google.gson.annotations.SerializedName

/**
 * Data models representing OpenStreetMap Overpass API response.
 */
data class OverpassResponse(
    @SerializedName("version") val version: Double? = null,
    @SerializedName("generator") val generator: String? = null,
    @SerializedName("elements") val elements: List<OverpassElement> = emptyList()
)

data class OverpassElement(
    @SerializedName("type") val type: String, // "node" or "way"
    @SerializedName("id") val id: Long,
    @SerializedName("lat") val lat: Double? = null,
    @SerializedName("lon") val lon: Double? = null,
    @SerializedName("nodes") val nodes: List<Long>? = null,
    @SerializedName("tags") val tags: Map<String, String>? = null
)
