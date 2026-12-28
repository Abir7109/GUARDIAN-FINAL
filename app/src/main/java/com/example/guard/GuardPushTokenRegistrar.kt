package com.example.guard

import android.content.Context
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GuardianApiService
import com.example.data.remote.PushTokenReq
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object GuardPushTokenRegistrar {
    private const val PREFS = "guard_push_token"
    private const val KEY_TOKEN = "last_token"
    private const val KEY_FINGERPRINT = "last_fingerprint"
    private const val KEY_EMAIL = "last_email"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun register(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                if (FirebaseApp.getApps(appContext).isEmpty()) return@launch
                val token = Tasks.await(FirebaseMessaging.getInstance().token)
                registerWithToken(appContext, token)
            }.onFailure {
                GuardRemoteLogger.logWarn(
                    appContext,
                    "push",
                    "FCM token registration failed: ${it.javaClass.simpleName}",
                )
            }
        }
    }

    fun registerWithToken(context: Context, token: String) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching {
                if (token.isBlank()) return@launch
                val prefs = UserPreferencesRepository(appContext).prefsFlow.first()
                if (prefs.accessToken.isBlank()) return@launch
                val fingerprint = GuardTelemetryQueue(appContext).deviceFingerprint()
                val stored = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (
                    stored.getString(KEY_TOKEN, null) == token &&
                    stored.getString(KEY_FINGERPRINT, null) == fingerprint &&
                    stored.getString(KEY_EMAIL, null) == prefs.email
                ) {
                    return@launch
                }
                val api = GuardianApiService.create(appContext)
                val response = api.registerPushToken(
                    "Bearer ${prefs.accessToken}",
                    PushTokenReq(deviceFingerprint = fingerprint, fcmToken = token),
                )
                if (response.isSuccessful) {
                    stored.edit()
                        .putString(KEY_TOKEN, token)
                        .putString(KEY_FINGERPRINT, fingerprint)
                        .putString(KEY_EMAIL, prefs.email)
                        .apply()
                }
            }.onFailure {
                GuardRemoteLogger.logWarn(
                    appContext,
                    "push",
                    "Unable to publish FCM token: ${it.javaClass.simpleName}",
                )
            }
        }
    }

    fun clearLocalState(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    suspend fun unregister(context: Context) {
        runCatching {
            val prefs = UserPreferencesRepository(context).prefsFlow.first()
            if (prefs.accessToken.isBlank()) return@runCatching
            val fingerprint = GuardTelemetryQueue(context).deviceFingerprint()
            GuardianApiService.create(context).clearPushToken(
                "Bearer ${prefs.accessToken}",
                fingerprint,
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
