package com.lexnicholls.cardinalcoop.data.network

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.Log
import com.lexnicholls.cardinalcoop.data.model.NominatimPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

class GeocoderRepository @JvmOverloads constructor(
    private val context: Context,
    private val nominatimApiService: NominatimApiService = NominatimApiService.create(),
) {
    companion object {
        private const val TAG = "CardinalGeocoder"
    }

    suspend fun searchPlaces(
        query: String,
        viewBoxString: String? = null
    ): List<NominatimPlace> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.length < 2) return emptyList()

        // 1. Try Native Android Geocoder first without bounding box constraints
        if (Geocoder.isPresent()) {
            val nativeResults = searchWithNativeGeocoder(query = trimmedQuery)
            if (nativeResults.isNotEmpty()) {
                return nativeResults
            }
        } else {
            Log.d(TAG, "Native Geocoder is not present on this device.")
        }

        // 2. Fallback: Nominatim API Service with cleaned text (# replaced with space)
        val cleanedQuery = cleanQueryForNominatim(trimmedQuery)
        Log.d(TAG, "Fallback to Nominatim API for '$cleanedQuery'")
        return try {
            val results = nominatimApiService.searchPlaces(
                query = cleanedQuery,
                viewBox = viewBoxString
            )
            Log.d(TAG, "Nominatim API returned ${results.size} results for '$cleanedQuery'")
            results
        } catch (e: Exception) {
            Log.d(TAG, "Nominatim API failed for '$cleanedQuery': ${e.localizedMessage}")
            emptyList()
        }
    }

    private suspend fun searchWithNativeGeocoder(query: String): List<NominatimPlace> {
        val geocoder = Geocoder(context, Locale("es", "CO"))

        val queriesToTry = mutableListOf(query)
        val hasColombia = query.contains("colombia", ignoreCase = true)
        if (!hasColombia) {
            queriesToTry.add("$query, Bogotá, Colombia")
            queriesToTry.add("$query, Colombia")
        }

        for (candidateQuery in queriesToTry) {
            try {
                val addresses = fetchAddressesFromGeocoder(geocoder, candidateQuery)
                if (addresses.isNotEmpty()) {
                    Log.d(TAG, "Native Geocoder succeeded for '$candidateQuery' (${addresses.size} results)")
                    return addresses.mapNotNull { addressToNominatimPlace(it) }
                } else {
                    Log.d(TAG, "Native Geocoder returned 0 results for '$candidateQuery'")
                }
            } catch (e: Exception) {
                Log.d(TAG, "Native Geocoder exception for '$candidateQuery': ${e.localizedMessage}")
            }
        }

        return emptyList()
    }

    @Suppress("DEPRECATION")
    private suspend fun fetchAddressesFromGeocoder(
        geocoder: Geocoder,
        query: String
    ): List<Address> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { continuation ->
                try {
                    geocoder.getFromLocationName(
                        query,
                        5,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (continuation.isActive) {
                                    continuation.resume(addresses)
                                }
                            }

                            override fun onError(errorMessage: String?) {
                                Log.d(TAG, "Native Geocoder listener error for '$query': $errorMessage")
                                if (continuation.isActive) {
                                    continuation.resume(emptyList())
                                }
                            }
                        }
                    )
                } catch (e: Exception) {
                    Log.d(TAG, "Native Geocoder call exception for '$query': ${e.localizedMessage}")
                    if (continuation.isActive) {
                        continuation.resume(emptyList())
                    }
                }
            }
        } else {
            withContext(Dispatchers.IO) {
                try {
                    geocoder.getFromLocationName(query, 5) ?: emptyList()
                } catch (e: Exception) {
                    Log.d(TAG, "Native Geocoder call exception for '$query': ${e.localizedMessage}")
                    emptyList()
                }
            }
        }
    }

    private fun cleanQueryForNominatim(query: String): String {
        return query.replace("#", " ")
            .replace("\\s+".toRegex(), " ")
            .trim()
    }

    private fun addressToNominatimPlace(address: Address): NominatimPlace? {
        if (!address.hasLatitude() || !address.hasLongitude()) return null

        val fullDisplayName = address.getAddressLine(0)
            ?: listOfNotNull(address.featureName, address.subLocality ?: address.locality, address.adminArea, address.countryName)
                .joinToString(", ")

        return NominatimPlace(
            placeId = null,
            displayName = fullDisplayName,
            lat = address.latitude.toString(),
            lon = address.longitude.toString(),
            type = address.subThoroughfare ?: address.featureName,
            category = "place"
        )
    }
}
