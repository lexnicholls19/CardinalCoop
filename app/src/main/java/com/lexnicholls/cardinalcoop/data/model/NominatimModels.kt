package com.lexnicholls.cardinalcoop.data.model

import com.google.gson.annotations.SerializedName

/**
 * Data model for Nominatim (OpenStreetMap) geocoding search results.
 */
data class NominatimPlace(
    @SerializedName("place_id") val placeId: Any? = null,
    @SerializedName("display_name") val displayName: String = "",
    @SerializedName("lat") val lat: String = "0.0",
    @SerializedName("lon") val lon: String = "0.0",
    @SerializedName("type") val type: String? = null,
    @SerializedName("class") val category: String? = null
) {
    val latDouble: Double
        get() = lat.toDoubleOrNull() ?: 0.0

    val lonDouble: Double
        get() = lon.toDoubleOrNull() ?: 0.0

    val shortName: String
        get() {
            val parts = displayName.split(",")
            return parts.firstOrNull()?.trim() ?: displayName
        }

    val secondaryName: String
        get() {
            val parts = displayName.split(",")
            return if (parts.size > 1) {
                parts.drop(1).take(2).joinToString(", ").trim()
            } else {
                ""
            }
        }
}
