package app.crisis.feature.downloads

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.tan

/**
 * Heuristics for converting a place's bounding box into:
 *  - a sensible max-zoom (so countries don't try to download city-level detail)
 *  - an estimated tile count
 *  - an estimated byte size
 *
 * Empirical values used:
 *  - Average raster PNG tile from OSM: ~20 KB (conservative; sea tiles are smaller, city tiles bigger)
 *  - We always include zoom 0..maxZoom so the pyramid is usable while panning out.
 */
object TileEstimator {

    /** Avg bytes per OSM raster tile across a typical region (256×256 PNG). */
    private const val AVG_TILE_BYTES = 20_000L

    data class Estimate(
        val minZoom: Int,
        val maxZoom: Int,
        val tileCount: Long,
        val bytes: Long,
    )

    /**
     * Picks an appropriate max zoom from the geographic span. Smaller area → deeper zoom.
     * Sized so a country pulls ~30-200 MB and a city pulls ~50-300 MB.
     */
    fun pickMaxZoom(north: Double, south: Double, east: Double, west: Double): Int {
        val latSpan = (north - south).coerceAtLeast(0.0001)
        val lonSpan = lonSpanCorrected(east, west).coerceAtLeast(0.0001)
        val midLat = (north + south) / 2.0
        // Rough surface area in km².
        val areaKm2 = latSpan * 111.0 * lonSpan * 111.0 * cos(Math.toRadians(midLat))
        return when {
            areaKm2 >= 1_000_000.0 -> 7    // continental / huge country (Russia, USA, India)
            areaKm2 >= 200_000.0 -> 8     // medium country (Spain, Japan, Turkey)
            areaKm2 >= 50_000.0 -> 9      // small country / large state
            areaKm2 >= 5_000.0 -> 10      // state / large metro
            areaKm2 >= 500.0 -> 11        // city
            areaKm2 >= 50.0 -> 12         // district / small town
            else -> 13                     // neighborhood
        }
    }

    /**
     * Estimate the total tile count and byte size for the pyramid covering the given
     * bounding box from zoom 0 to maxZoom (inclusive).
     */
    fun estimate(north: Double, south: Double, east: Double, west: Double, maxZoom: Int): Estimate {
        var tiles = 0L
        for (z in 0..maxZoom) {
            tiles += tileCountAtZoom(north, south, east, west, z)
        }
        return Estimate(
            minZoom = 0,
            maxZoom = maxZoom,
            tileCount = tiles,
            bytes = tiles * AVG_TILE_BYTES,
        )
    }

    private fun tileCountAtZoom(
        north: Double,
        south: Double,
        east: Double,
        west: Double,
        z: Int,
    ): Long {
        val n = 1L shl z // 2^z
        val xMin = lonToTileX(west, z)
        val xMax = lonToTileX(east, z)
        val yMin = latToTileY(north, z) // north has smaller y
        val yMax = latToTileY(south, z)
        // Anti-meridian-safe x span (we don't really hit it for normal places, but keep it safe).
        val xCount = if (xMax >= xMin) (xMax - xMin + 1) else (n - xMin + xMax + 1)
        val yCount = (yMax - yMin + 1).coerceAtLeast(1L)
        return xCount.coerceAtLeast(1L) * yCount
    }

    private fun lonToTileX(lon: Double, z: Int): Long {
        val n = 1L shl z
        return ((lon + 180.0) / 360.0 * n).toLong().coerceIn(0L, n - 1)
    }

    private fun latToTileY(lat: Double, z: Int): Long {
        val n = 1L shl z
        val latRad = Math.toRadians(lat.coerceIn(-85.05112878, 85.05112878))
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n
        return y.toLong().coerceIn(0L, n - 1)
    }

    private fun lonSpanCorrected(east: Double, west: Double): Double {
        val raw = east - west
        return if (raw < 0) raw + 360.0 else raw
    }
}
