package app.crisis.feature.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class LocationProvider(private val context: Context) {

    fun hasFinePermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED

    /**
     * Emits live [Location] updates from GPS + NETWORK providers, whichever fixes first.
     * Cancels and unregisters when the collecting coroutine cancels.
     */
    @SuppressLint("MissingPermission")
    fun locations(minIntervalMs: Long = 2_000L, minDistanceM: Float = 5f): Flow<Location> = callbackFlow {
        if (!hasFinePermission()) {
            close()
            return@callbackFlow
        }
        val lm = context.getSystemService<LocationManager>() ?: run {
            close(); return@callbackFlow
        }

        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) { trySend(location) }
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        val providers = buildList {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        if (providers.isEmpty()) {
            close()
            return@callbackFlow
        }

        providers.firstNotNullOfOrNull { lm.getLastKnownLocation(it) }?.let { trySend(it) }
        providers.forEach { p ->
            lm.requestLocationUpdates(p, minIntervalMs, minDistanceM, listener, context.mainLooper)
        }

        awaitClose { lm.removeUpdates(listener) }
    }
}
