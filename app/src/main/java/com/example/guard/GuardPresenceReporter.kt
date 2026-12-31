package com.example.guard

import android.content.Context
import android.util.Log
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GuardPresenceReq
import com.example.data.remote.GuardianApiService
import kotlinx.coroutines.flow.first

object GuardPresenceReporter {
    private const val TAG = "GuardPresenceReporter"

    @Volatile
    private var api: GuardianApiService? = null

    suspend fun send(context: Context, armed: Boolean, lockdownActive: Boolean): Boolean {
        val appContext = context.applicationContext
        val prefs = UserPreferencesRepository(appContext).prefsFlow.first()
        if (prefs.accessToken.isBlank()) return false
        return try {
            val service = api ?: synchronized(this) {
                api ?: GuardianApiService.create(appContext).also { api = it }
            }
            val response = service.sendGuardPresence(
                "Bearer ${prefs.accessToken}",
                GuardPresenceReq(
                    deviceFingerprint = GuardTelemetryQueue(appContext).deviceFingerprint(),
                    armed = armed,
                    lockdownActive = lockdownActive,
                ),
            )
            if (!response.isSuccessful) {
                Log.w(TAG, "Presence update rejected with HTTP ${response.code()}")
            }
            response.isSuccessful
        } catch (e: Exception) {
            Log.w(TAG, "Presence update failed", e)
            false
        }
    }
}
