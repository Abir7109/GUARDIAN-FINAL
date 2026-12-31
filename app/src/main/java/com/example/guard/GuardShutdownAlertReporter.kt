package com.example.guard

import android.content.Context
import android.location.Location
import android.util.Log
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GuardianApiService
import kotlinx.coroutines.flow.first
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object GuardShutdownAlertReporter {
    private const val TAG = "GuardShutdownAlert"

    suspend fun report(
        context: Context,
        action: String,
        lockdownActive: Boolean,
        location: Location?,
    ): Boolean {
        val appContext = context.applicationContext
        val prefs = UserPreferencesRepository(appContext).prefsFlow.first()
        if (prefs.accessToken.isBlank()) {
            Log.w(TAG, "Skipping shutdown alert: no signed-in session")
            return false
        }
        val textType = "text/plain".toMediaType()
        fun part(value: String) = value.toRequestBody(textType)

        val capture = runCatching { GuardLatestCapture.find(appContext) }.getOrNull()
        val photoPart = capture?.let { latest ->
            runCatching {
                MultipartBody.Part.createFormData(
                    "photo",
                    "intruder.jpg",
                    latest.file.asRequestBody("image/jpeg".toMediaType()),
                )
            }.getOrNull()
        }
        val capturedAt = location?.time?.takeIf { it > 0L }?.let { isoTime(it) } ?: isoNow()
        return try {
            val response = GuardianApiService.createForShutdown(appContext).reportGuardShutdown(
                bearer = "Bearer ${prefs.accessToken}",
                deviceFingerprint = part(GuardTelemetryQueue(appContext).deviceFingerprint()),
                action = part(action.ifBlank { "shutdown" }),
                lockdownActive = part(lockdownActive.toString()),
                latitude = part(location?.latitude?.toString().orEmpty()),
                longitude = part(location?.longitude?.toString().orEmpty()),
                accuracyMeters = part(
                    if (location?.hasAccuracy() == true) location.accuracy.toString() else "",
                ),
                capturedAt = part(capturedAt),
                photoCapturedAt = part(capture?.let { isoTime(it.capturedAtMillis) }.orEmpty()),
                photoCamera = part(capture?.camera ?: "front"),
                photo = photoPart,
            )
            if (!response.isSuccessful) {
                Log.w(TAG, "Shutdown alert rejected with HTTP ${response.code()}")
            }
            response.isSuccessful
        } catch (e: Exception) {
            Log.w(TAG, "Shutdown alert upload failed", e)
            false
        }
    }

    private fun isoNow(): String = isoTime(System.currentTimeMillis())

    private fun isoTime(millis: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(millis))
    }
}
