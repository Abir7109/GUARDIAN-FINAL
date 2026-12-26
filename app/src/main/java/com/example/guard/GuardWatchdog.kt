package com.example.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.GuardianApplication

/**
 * Periodic alarm-based self-heal for OEMs that kill the protection foreground
 * service while the device is idle. WorkManager remains the longer fallback.
 */
object GuardWatchdog {
    private const val TAG = "GuardWatchdog"
    const val ACTION_WATCHDOG = "com.example.guard.ACTION_PROTECTION_WATCHDOG"
    private const val REQUEST_CODE = 8125
    internal const val INTERVAL_MS = 15 * 60 * 1000L
    internal const val RETRY_MS = 5 * 60 * 1000L

    suspend fun tick(context: Context, source: String): Boolean {
        val appContext = context.applicationContext
        val app = appContext as? GuardianApplication ?: return false
        val settings = app.guardPreferencesRepository.snapshot()
        if (!settings.armed || !settings.autoStart) {
            cancel(appContext)
            return false
        }
        if (GuardController.value.protectionRunning) {
            schedule(appContext)
            return false
        }
        val restored = runCatching {
            GuardAutoRestore.restoreIfArmed(appContext, "watchdog:$source", settings)
        }.getOrElse { error ->
            Log.w(TAG, "Protection watchdog restore failed", error)
            GuardRemoteLogger.logWarn(
                appContext,
                "service",
                "Protection watchdog restore failed: ${error.javaClass.simpleName}",
                mapOf("source" to source),
            )
            false
        }
        schedule(appContext, if (restored) INTERVAL_MS else RETRY_MS)
        return restored
    }

    fun schedule(context: Context, delayMs: Long = INTERVAL_MS) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = System.currentTimeMillis() + delayMs.coerceAtLeast(0L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    watchdogPendingIntent(appContext),
                )
            } else {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    watchdogPendingIntent(appContext),
                )
            }
        } catch (error: Exception) {
            GuardRemoteLogger.logWarn(
                appContext,
                "service",
                "Unable to schedule protection watchdog: ${error.javaClass.simpleName}",
            )
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { alarmManager.cancel(watchdogPendingIntent(appContext)) }
    }

    private fun watchdogPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GuardWatchdogReceiver::class.java)
            .setAction(ACTION_WATCHDOG)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
