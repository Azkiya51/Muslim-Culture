
package lat.pam.muslimculture.data.repository

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class LocationRepository(context: Context) {

    private val appContext = context.applicationContext

    private val locationManager =
        appContext.getSystemService(Context.LOCATION_SERVICE)
                as LocationManager

    fun hasPermission(): Boolean {
        return hasFinePermission() ||
                ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasFinePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isLocationEnabled(): Boolean {
        return LocationManagerCompat.isLocationEnabled(
            locationManager
        )
    }

    suspend fun getCurrentLocation(): Location? {

        if (!hasPermission() || !isLocationEnabled()) {
            return null
        }

        val providers = buildList {
            if (hasFinePermission()) {
                add(LocationManager.GPS_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
        }

        for (provider in providers) {
            if (!locationManager.isProviderEnabled(provider)) {
                continue
            }

            val location = withTimeoutOrNull(15_000L) {
                requestLocation(provider)
            }

            if (location != null) {
                return location
            }
        }

        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestLocation(
        provider: String
    ): Location? = suspendCancellableCoroutine { continuation ->

        val cancellationSignal = CancellationSignal()

        continuation.invokeOnCancellation {
            cancellationSignal.cancel()
        }

        try {
            LocationManagerCompat.getCurrentLocation(
                locationManager,
                provider,
                cancellationSignal,
                ContextCompat.getMainExecutor(appContext)
            ) { location ->
                if (continuation.isActive) {
                    continuation.resume(location)
                }
            }

        } catch (e: SecurityException) {
            if (continuation.isActive) {
                continuation.resume(null)
            }
        } catch (e: IllegalArgumentException) {
            if (continuation.isActive) {
                continuation.resume(null)
            }
        }
    }
}
