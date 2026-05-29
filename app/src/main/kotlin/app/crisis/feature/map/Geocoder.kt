package app.crisis.feature.map

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/**
 * Lightweight wrapper around OSM Nominatim search. Free, no API key required, but
 * usage policy expects a descriptive User-Agent and ≤1 req/sec. We only fire on
 * debounced user input so we stay well under that.
 */
data class GeoSuggestion(
    val displayName: String,
    val lat: Double,
    val lon: Double,
    val boxNorth: Double,
    val boxSouth: Double,
    val boxEast: Double,
    val boxWest: Double,
)

object Geocoder {
    private const val UA = "CrisisCompanion/1.0 (offline-first emergency assistant)"
    private const val ENDPOINT = "https://nominatim.openstreetmap.org/search"

    suspend fun search(query: String, limit: Int = 5): List<GeoSuggestion> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val q = URLEncoder.encode(query, "UTF-8")
            val url = "$ENDPOINT?q=$q&format=json&limit=$limit&addressdetails=0"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) return@withContext emptyList()
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(body)
                val out = mutableListOf<GeoSuggestion>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val lat = o.optString("lat").toDoubleOrNull() ?: continue
                    val lon = o.optString("lon").toDoubleOrNull() ?: continue
                    val name = o.optString("display_name").ifBlank { continue }
                    // boundingbox is [south, north, west, east] as strings
                    val bb = o.optJSONArray("boundingbox")
                    val south = bb?.optString(0)?.toDoubleOrNull() ?: (lat - 0.05)
                    val north = bb?.optString(1)?.toDoubleOrNull() ?: (lat + 0.05)
                    val west = bb?.optString(2)?.toDoubleOrNull() ?: (lon - 0.05)
                    val east = bb?.optString(3)?.toDoubleOrNull() ?: (lon + 0.05)
                    out += GeoSuggestion(name, lat, lon, north, south, east, west)
                }
                out
            } catch (_: Throwable) {
                emptyList()
            } finally {
                conn.disconnect()
            }
        }
}
