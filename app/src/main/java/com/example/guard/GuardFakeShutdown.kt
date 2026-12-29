package com.example.guard

import android.content.Context
import android.content.Intent
import android.util.Log

object GuardFakeShutdown {
    private const val TAG = "GuardFakeShutdown"
    private const val COOLDOWN_MS = 5_000L

    @Volatile
    var isShowing: Boolean = false
        private set

    private var lastShownAt = 0L

    @Synchronized
    fun show(context: Context): Boolean {
        if (isShowing) return true
        // The decoy is allowed whenever the emergency shield is active, even if
        // the alarm activity is temporarily paused or the screen is off. A plain
        // power press while only armed must keep its normal behavior.
        if (!GuardVolumeShield.isShieldActive(context)) return false
        if (!GuardVolumeShield.isPowerGuardActive(context)) return false
        val now = System.currentTimeMillis()
        if (now - lastShownAt < COOLDOWN_MS) return false
        lastShownAt = now
        isShowing = true
        val appContext = context.applicationContext
        return try {
            val intent = Intent(appContext, GuardFakeShutdownActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
            }
            appContext.startActivity(intent)
            GuardEventLogger.logAsync(
                appContext,
                GuardEventLogger.Types.HARDWARE_BUTTON_BLOCKED,
                "Fake shutdown screen shown during a power-off attempt",
            )
            true
        } catch (e: Exception) {
            isShowing = false
            Log.w(TAG, "Unable to show fake shutdown screen", e)
            GuardRemoteLogger.logWarn(
                appContext,
                "power",
                "Unable to show fake shutdown screen: ${e.javaClass.simpleName}",
            )
            false
        }
    }

    fun markShowing() {
        isShowing = true
    }

    fun markHidden() {
        isShowing = false
    }
}
