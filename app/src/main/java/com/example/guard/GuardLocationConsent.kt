package com.example.guard

import android.content.Context
import android.util.Log
import com.example.GuardianApplication
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GuardianApiService
import com.example.data.remote.UserProfileUpdateReq
import kotlinx.coroutines.flow.first

object GuardLocationConsent {
    private const val TAG = "GuardLocationConsent"

    suspend fun isGranted(context: Context): Boolean {
        return UserPreferencesRepository(context.applicationContext)
            .prefsFlow.first()
            .hasGuardLocationConsent
    }

    suspend fun updatePrivacy(
        context: Context,
        locationConsent: Boolean,
        aiConsent: Boolean,
        notifySync: Boolean,
    ): Boolean {
        val appContext = context.applicationContext
        val repo = UserPreferencesRepository(appContext)
        val prefs = repo.prefsFlow.first()
        if (locationConsent != prefs.hasGuardLocationConsent) {
            if (!setGranted(appContext, locationConsent)) return false
            repo.updatePrivacy(locationConsent, aiConsent, notifySync)
            return true
        }
        repo.updatePrivacy(locationConsent, aiConsent, notifySync)
        return true
    }

    suspend fun setGranted(context: Context, granted: Boolean): Boolean {
        val appContext = context.applicationContext
        val repo = UserPreferencesRepository(appContext)
        val prefs = repo.prefsFlow.first()
        if (prefs.hasGuardLocationConsent == granted) return true
        val owner = prefs.email.trim()
        if (owner.isBlank()) return false
        if (!granted && GuardPreferencesRepository(appContext).snapshot().armed) return false
        repo.updatePrivacy(granted, prefs.consentAi, prefs.notifySync)
        repo.setLocationConsentOwner(owner, synced = false)
        if (!granted) purgeLocalLocation(appContext)
        syncRemote(appContext, owner, granted, prefs.accessToken)
        return true
    }

    suspend fun purgeLocalLocation(context: Context) {
        val appContext = context.applicationContext
        GuardTelemetryQueue(appContext).stripLocation()
        GuardSmsQueue(appContext).purgeLocation()
        runCatching {
            (appContext as? GuardianApplication)?.database?.guardEventDao()?.clearLocationCoordinates()
        }.onFailure { Log.w(TAG, "Unable to clear local Guard event coordinates", it) }
    }

    suspend fun syncIfNeeded(context: Context): Boolean {
        val appContext = context.applicationContext
        val repo = UserPreferencesRepository(appContext)
        val prefs = repo.prefsFlow.first()
        if (prefs.consentLocationSynced) return true
        if (!prefs.isLoggedIn || prefs.offlineModeOnly) return false
        if (!prefs.consentLocationOwner.equals(prefs.email.trim(), ignoreCase = true)) return false
        return syncRemote(appContext, prefs.email.trim(), prefs.hasGuardLocationConsent, prefs.accessToken)
    }

    private suspend fun syncRemote(
        context: Context,
        owner: String,
        granted: Boolean,
        accessToken: String,
    ): Boolean {
        val repo = UserPreferencesRepository(context)
        if (accessToken.isBlank()) return false
        return try {
            val response = GuardianApiService.create(context).updateUserProfile(
                bearer = "Bearer $accessToken",
                req = UserProfileUpdateReq(consentLocationCapture = granted),
            )
            if (!response.isSuccessful) {
                Log.w(TAG, "Consent sync failed: HTTP ${response.code()}")
                return false
            }
            val latest = repo.prefsFlow.first()
            if (latest.consentLocationOwner.equals(owner, ignoreCase = true) &&
                latest.consentLocation == granted
            ) {
                repo.markLocationConsentSynced(true)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Consent sync failed: ${e.message}")
            false
        }
    }
}
