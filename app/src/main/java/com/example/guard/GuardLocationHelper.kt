package com.example.guard

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

object GuardLocationHelper {
    private const val TAG = "GuardLocation"
    private const val FRESH_CACHE_AGE_MS = 5 * 60 * 1000L
    private const val FUSED_LAST_LOCATION_TIMEOUT_MS = 1_200L

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(
        context: Context,
        timeoutMs: Long = GuardConstants.LOCATION_TIMEOUT_MS,
    ): Location? {
        val hasLocation = hasLocationPermission(context)
        if (!hasLocation) {
            Log.w(TAG, "Location permission missing")
            return getLastKnownLocation(context)
        }

        val cached = getLastKnownLocation(context)
        if (isFreshCachedLocation(cached)) return cached

        val fusedTimeoutMs = (timeoutMs / 2).coerceAtLeast(3_000L)
        val current = withTimeoutOrNull(fusedTimeoutMs) {
            suspendCancellableCoroutine { continuation ->
                try {
                    val client = LocationServices.getFusedLocationProviderClient(context)
                    val request = CurrentLocationRequest.Builder()
                        .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                        .setMaxUpdateAgeMillis(60_000L)
                        .build()
                    val cancellation = CancellationTokenSource()
                    client.getCurrentLocation(request, cancellation.token)
                        .addOnSuccessListener { location ->
                            if (continuation.isActive) continuation.resume(location)
                        }
                        .addOnFailureListener { error ->
                            Log.w(TAG, "Fused current location failed", error)
                            if (continuation.isActive) continuation.resume(null)
                        }
                    continuation.invokeOnCancellation { cancellation.cancel() }
                } catch (e: Exception) {
                    Log.w(TAG, "Fused current location exception", e)
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }

        if (current != null && isValid(current)) return current

        val gps = getProviderLocation(
            context,
            LocationManager.GPS_PROVIDER,
            (timeoutMs / 2).coerceAtLeast(3_000L),
        )
        if (gps != null && isValid(gps)) return gps
        return getLastKnownLocation(context) ?: cached
    }

    @SuppressLint("MissingPermission")
    private suspend fun getProviderLocation(
        context: Context,
        provider: String,
        timeoutMs: Long,
    ): Location? {
        if (!hasLocationPermission(context)) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val enabled = runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        if (!enabled) return null
        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (!continuation.isActive) return
                        runCatching { manager.removeUpdates(this) }
                        continuation.resume(location)
                    }

                    override fun onProviderDisabled(provider: String) {
                        if (!continuation.isActive) return
                        runCatching { manager.removeUpdates(this) }
                        continuation.resume(null)
                    }

                    override fun onProviderEnabled(provider: String) = Unit

                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
                }
                try {
                    @Suppress("DEPRECATION")
                    manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                    continuation.invokeOnCancellation {
                        runCatching { manager.removeUpdates(listener) }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Direct $provider location failed", e)
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }
    }

    fun locationAgeMs(
        location: Location?,
        nowMillis: Long = System.currentTimeMillis(),
    ): Long? {
        if (location == null || location.time <= 0L) return null
        return (nowMillis - location.time).coerceAtLeast(0L)
    }

    internal fun isFreshCachedLocation(
        location: Location?,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val age = locationAgeMs(location, nowMillis) ?: return false
        return age <= FRESH_CACHE_AGE_MS
    }

    internal fun bestCachedLocation(candidates: Iterable<Location?>): Location? =
        candidates
            .filterNotNull()
            .filter {
                isValid(it) &&
                    it.latitude.isFinite() &&
                    it.longitude.isFinite()
            }
            .sortedWith(
                compareByDescending<Location> { it.time }
                    .thenBy { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE },
            )
            .firstOrNull()

    fun formatLocation(location: Location?): String {
        if (location == null) return "unavailable"
        val accuracy = if (location.hasAccuracy()) {
            " +/- ${location.accuracy.toInt()}m"
        } else {
            ""
        }
        val age = locationAgeMs(location)
        val ageLabel = when {
            age == null -> " age unknown"
            age < 60_000L -> " age ${age / 1000L}s"
            else -> " age ${age / 60_000L}m"
        }
        return String.format(
            Locale.US,
            "%.5f,%.5f%s%s (%s)",
            location.latitude,
            location.longitude,
            accuracy,
            ageLabel,
            location.provider ?: "unknown",
        )
    }

    fun mapLink(location: Location?): String? {
        if (location == null) return null
        return String.format(
            Locale.US,
            "https://maps.google.com/?q=%.6f,%.6f",
            location.latitude,
            location.longitude,
        )
    }

    @SuppressLint("MissingPermission")
    suspend fun getLastKnownLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val candidates = mutableListOf<Location?>()
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (lm != null) {
                val providers = linkedSetOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER,
                )
                runCatching { providers.addAll(lm.allProviders) }
                providers.forEach { provider ->
                    candidates.add(
                        runCatching { lm.getLastKnownLocation(provider) }
                            .onFailure { Log.w(TAG, "Last known location failed for $provider", it) }
                            .getOrNull(),
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Last known location failed", e)
        }
        candidates.add(getFusedLastLocation(context))
        return bestCachedLocation(candidates)
    }

    @SuppressLint("MissingPermission")
    private suspend fun getFusedLastLocation(context: Context): Location? =
        withTimeoutOrNull(FUSED_LAST_LOCATION_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                try {
                    val client = LocationServices.getFusedLocationProviderClient(context)
                    client.lastLocation
                        .addOnSuccessListener { location ->
                            if (continuation.isActive) continuation.resume(location)
                        }
                        .addOnFailureListener { error ->
                            Log.w(TAG, "Fused last location failed", error)
                            if (continuation.isActive) continuation.resume(null)
                        }
                } catch (e: Exception) {
                    Log.w(TAG, "Fused last location exception", e)
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun hasBackgroundLocationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    @Suppress("DEPRECATION")
    fun isLocationEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                manager.isLocationEnabled
            } else {
                Settings.Secure.getInt(
                    context.contentResolver,
                    Settings.Secure.LOCATION_MODE,
                    Settings.Secure.LOCATION_MODE_OFF,
                ) != Settings.Secure.LOCATION_MODE_OFF
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun isValid(location: Location): Boolean =
        location.latitude != 0.0 || location.longitude != 0.0
}
