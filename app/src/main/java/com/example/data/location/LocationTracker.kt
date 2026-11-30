package com.example.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.domain.model.GeoPoint
import com.example.domain.model.GpsFix
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Streams real device GPS telemetry via FusedLocationProviderClient with automatic fallback
 * to Android LocationManager when Google Play Services is unavailable.
 */
class LocationTracker(private val appContext: Context) {

    private val fusedClient: FusedLocationProviderClient? by lazy {
        runCatching { LocationServices.getFusedLocationProviderClient(appContext) }.getOrNull()
    }
    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _gpsFix = MutableStateFlow(GpsFix())
    val gpsFix: StateFlow<GpsFix> = _gpsFix.asStateFlow()

    private var isTracking = false
    private var usingFallbackManager = false

    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun startTracking(highFrequency: Boolean = true) {
        if (!hasLocationPermission()) return
        stopTracking()

        val intervalMs = if (highFrequency) 1_000L else 3_000L
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(if (highFrequency) 500L else 1_500L)
            .setMinUpdateDistanceMeters(0f)
            .build()

        val client = fusedClient
        if (client == null) {
            startLocationManagerFallback(intervalMs)
            return
        }
        try {
            client.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) publishLocation(loc)
            }
            client.requestLocationUpdates(request, fusedCallback, Looper.getMainLooper())
            isTracking = true
            usingFallbackManager = false
        } catch (_: Exception) {
            startLocationManagerFallback(intervalMs)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationManagerFallback(intervalMs: Long) {
        val mgr = locationManager ?: return
        try {
            val lastGps = mgr.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val lastNet = mgr.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            (lastGps ?: lastNet)?.let { publishLocation(it) }

            if (mgr.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                mgr.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    intervalMs,
                    1f,
                    legacyListener,
                    Looper.getMainLooper()
                )
            }
            if (mgr.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                mgr.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    intervalMs * 2,
                    5f,
                    legacyListener,
                    Looper.getMainLooper()
                )
            }
            isTracking = true
            usingFallbackManager = true
        } catch (_: Exception) {
        }
    }

    fun stopTracking() {
        if (!isTracking) return
        try {
            fusedClient?.removeLocationUpdates(fusedCallback)
        } catch (_: Exception) {
        }
        if (usingFallbackManager) {
            try {
                locationManager?.removeUpdates(legacyListener)
            } catch (_: Exception) {
            }
        }
        isTracking = false
        usingFallbackManager = false
    }

    private val fusedCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.lastLocation?.let { publishLocation(it) }
        }
    }

    private val legacyListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            publishLocation(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private fun publishLocation(location: Location) {
        _gpsFix.value = GpsFix(
            point = GeoPoint(location.latitude, location.longitude),
            speedMps = if (location.hasSpeed()) location.speed else 0f,
            bearingDegrees = if (location.hasBearing()) location.bearing else _gpsFix.value.bearingDegrees,
            accuracyMeters = location.accuracy,
            timestampMs = location.time,
            provider = location.provider.orEmpty()
        )
    }
}
