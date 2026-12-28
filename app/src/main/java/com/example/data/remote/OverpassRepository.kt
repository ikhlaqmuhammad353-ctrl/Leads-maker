package com.example.data.remote

import com.example.data.model.BusinessCategory
import com.example.data.model.CityLocation
import com.example.data.model.OsmBusiness
import com.example.data.util.BusinessUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class SearchBusinessesResult(
    val city: CityLocation,
    val businesses: List<OsmBusiness>,
    val sourceMirror: String
)

class OverpassRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val userAgent = "ClientFinderAndroid/1.0 (https://openstreetmap.org)"

    private val overpassEndpoints = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    suspend fun searchBusinessesWithoutWebsite(
        cityQuery: String,
        category: BusinessCategory,
        radiusMeters: Int,
        onProgress: (String) -> Unit = {}
    ): Result<SearchBusinessesResult> = withContext(Dispatchers.IO) {
        val cleanedCity = cityQuery.trim()
        if (cleanedCity.length < 2) {
            return@withContext Result.failure(
                IllegalArgumentException("Please enter a valid city or neighborhood name.")
            )
        }

        try {
            onProgress("Finding $cleanedCity on OpenStreetMap...")
            val location = geocodeCity(cleanedCity)
                ?: return@withContext Result.failure(
                    IllegalStateException(
                        "Could not locate \"$cleanedCity\". Try adding a country or state, like \"Austin, TX\" or \"Lahore, Pakistan\"."
                    )
                )

            val query = BusinessUtils.buildOverpassQuery(
                category = category,
                centerLat = location.latitude,
                centerLon = location.longitude,
                radiusMeters = radiusMeters
            )

            onProgress("Searching ${category.label.lowercase()} with no website...")
            var lastError: Exception? = null
            for ((index, endpoint) in overpassEndpoints.withIndex()) {
                try {
                    if (index > 0) {
                        onProgress("Primary map server busy — trying backup server...")
                    }
                    val body = executeOverpassQuery(endpoint, query)
                    val businesses = BusinessUtils.parseOverpassResponse(
                        jsonBody = body,
                        category = category,
                        cityLabel = location.shortName
                    )
                    return@withContext Result.success(
                        SearchBusinessesResult(
                            city = location,
                            businesses = businesses,
                            sourceMirror = if (index == 0) "overpass-api.de" else "overpass.kumi.systems"
                        )
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    if (e is UnknownHostException) {
                        // Offline: fail immediately instead of waiting on backup mirror
                        break
                    }
                }
            }

            Result.failure(Exception(friendlyErrorMessage(lastError), lastError))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(Exception(friendlyErrorMessage(e), e))
        }
    }

    private fun geocodeCity(query: String): CityLocation? {
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=$encoded"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(
                    when (response.code) {
                        429 -> "City lookup rate limit reached (HTTP 429). Please wait a moment and retry."
                        in 500..599 -> "City lookup server is temporarily unavailable (HTTP ${response.code})."
                        else -> "City lookup failed (HTTP ${response.code})."
                    }
                )
            }
            val body = response.body?.string().orEmpty()
            return BusinessUtils.parseNominatimResponse(body, query)
        }
    }

    private fun executeOverpassQuery(endpoint: String, query: String): String {
        val formBody = FormBody.Builder()
            .add("data", query)
            .build()
        val request = Request.Builder()
            .url(endpoint)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json")
            .post(formBody)
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(
                    when (response.code) {
                        429 -> "OpenStreetMap Overpass is rate-limiting requests (HTTP 429). Please retry in a few seconds."
                        504 -> "OpenStreetMap Overpass timed out (HTTP 504). Try a smaller search radius."
                        in 500..599 -> "OpenStreetMap Overpass is temporarily busy (HTTP ${response.code})."
                        else -> "OpenStreetMap query failed (HTTP ${response.code})."
                    }
                )
            }
            return response.body?.string().orEmpty()
        }
    }

    private fun friendlyErrorMessage(e: Exception?): String {
        return when (e) {
            null -> "Unable to fetch businesses from OpenStreetMap."
            is UnknownHostException -> "No internet connection. Check your network and try again."
            is SocketTimeoutException -> "OpenStreetMap took too long to respond. Try a smaller radius or retry."
            else -> e.message?.takeIf { it.isNotBlank() }
                ?: "Unable to reach OpenStreetMap Overpass API. Please try again."
        }
    }
}
