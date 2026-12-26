package com.example.guard

import android.content.Context
import android.location.Location
import android.util.Log
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GuardLocationPingReq
import com.example.data.remote.GuardianApiService
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object GuardLocationUploader {
    private const val TAG = "GuardLocationUpload"

    suspend fun uploadCurrent(context: Context, source: String): Boolean {
        if (!GuardLocationConsent.isGranted(context)) return false
        if (!GuardLocationConsent.syncIfNeeded(context)) return false
        if (!GuardLocationHelper.hasLocationPermission(context)) return false
        if (!GuardLocationHelper.isLocationEnabled(context)) return false
        val location = GuardLocationHelper.getCurrentLocation(context) ?: return false
        return upload(context, location, source)
    }

    suspend fun upload(context: Context, location: Location, source: String): Boolean {
        if (!GuardLocationConsent.isGranted(context)) return false
        if (!GuardLocationConsent.syncIfNeeded(context)) return false
        if (!GuardLocationHelper.hasLocationPermission(context)) return false
        val prefs = UserPreferencesRepository(context).prefsFlow.first()
        if (prefs.accessToken.isBlank()) return false
        return try {
            val response = GuardianApiService.create(context).sendGuardLocation(
                "Bearer ${prefs.accessToken}",
                GuardLocationPingReq(
                    deviceFingerprint = GuardTelemetryQueue(context).deviceFingerprint(),
                    latitude = location.latitude,
                    longitude = location.longitude,
                    accuracyMeters = if (location.hasAccuracy()) {
                        location.accuracy.toDouble()
                    } else {
                        null
                    },
                    source = source,
                    capturedAt = isoNow(),
                ),
            )
            if (!response.isSuccessful) {
                Log.w(TAG, "Location upload rejected with HTTP ${response.code()}")
            }
            response.isSuccessful
        } catch (e: Exception) {
            Log.w(TAG, "Location upload failed", e)
            false
        }
    }

    private fun isoNow(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date())
    }
}
