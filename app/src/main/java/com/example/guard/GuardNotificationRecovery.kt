package com.example.guard

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log

/**
 * Restores the notification listener binding after process restarts or app updates.
 *
 * Some OEM builds leave notification access granted but ignore
 * NotificationListenerService.requestRebind() after an app update. Re-enabling
 * the listener component forces the system to bind it again.
 */
object GuardNotificationRecovery {
    private const val TAG = "GuardNotifRecovery"
    private const val REBIND_VERIFY_DELAY_MS = 5_000L
    private const val REQUEST_THROTTLE_MS = 2_000L
    private const val TOGGLE_COOLDOWN_MS = 60_000L
    private const val POST_TOGGLE_REBIND_DELAY_MS = 1_500L

    @Volatile
    private var lastRequestAt = 0L

    @Volatile
    private var lastToggleAt = 0L

    fun recover(context: Context, source: String): Boolean {
        val appContext = context.applicationContext
        if (!GuardPermissions.isNotificationListenerEnabled(appContext)) return false
        if (GuardNotificationListenerService.isConnected()) return true

        val now = SystemClock.elapsedRealtime()
        if (now - lastRequestAt >= REQUEST_THROTTLE_MS) {
            lastRequestAt = now
            GuardNotificationListenerService.requestRebind(appContext)
        }
        scheduleVerification(appContext, source)
        return false
    }

    private fun scheduleVerification(context: Context, source: String) {
        Handler(Looper.getMainLooper()).postDelayed(
            {
                try {
                    if (GuardNotificationListenerService.isConnected()) return@postDelayed
                    if (!GuardPermissions.isNotificationListenerEnabled(context)) return@postDelayed
                    val now = SystemClock.elapsedRealtime()
                    if (lastToggleAt > 0L && now - lastToggleAt < TOGGLE_COOLDOWN_MS) return@postDelayed
                    lastToggleAt = now
                    resetListenerComponent(context, source)
                } catch (error: Exception) {
                    Log.w(TAG, "Notification listener recovery check failed", error)
                }
            },
            REBIND_VERIFY_DELAY_MS,
        )
    }

    private fun resetListenerComponent(context: Context, source: String) {
        val component = ComponentName(context, GuardNotificationListenerService::class.java)
        val packageManager = context.packageManager
        try {
            packageManager.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        } finally {
            packageManager.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        GuardRemoteLogger.logWarn(
            context,
            "trigger",
            "Notification listener was not bound; reset component to force rebind",
            mapOf("source" to source),
        )
        Handler(Looper.getMainLooper()).postDelayed(
            {
                try {
                    if (!GuardNotificationListenerService.isConnected()) {
                        GuardNotificationListenerService.requestRebind(context)
                    }
                } catch (error: Exception) {
                    Log.w(TAG, "Post-reset listener rebind failed", error)
                }
            },
            POST_TOGGLE_REBIND_DELAY_MS,
        )
    }
}
