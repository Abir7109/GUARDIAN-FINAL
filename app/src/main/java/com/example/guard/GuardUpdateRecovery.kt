package com.example.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.BuildConfig

/**
 * Schedules recovery checks around in-app APK updates.
 *
 * The old process is killed when a package is replaced, and some OEMs block
 * MY_PACKAGE_REPLACED or background foreground-service starts. An alarm
 * prepared before the installer opens wakes the new version so Guard can
 * restore protection and the notification listener binding.
 */
object GuardUpdateRecovery {
    private const val PREFS = "guard_update_recovery"
    private const val KEY_TARGET = "target_version_code"
    private const val KEY_DEADLINE = "deadline_ms"
    private const val KEY_ATTEMPTS = "attempts"
    const val ACTION_RECOVERY = "com.example.guard.ACTION_UPDATE_RECOVERY"

    private const val REQUEST_CODE = 8123
    private const val INITIAL_DELAY_MS = 15_000L
    private const val PENDING_WAIT_DELAY_MS = 30_000L
    private const val MAX_WINDOW_MS = 60 * 60 * 1000L

    fun prepareForUpdate(context: Context, targetVersionCode: Int) {
        val appContext = context.applicationContext
        val now = System.currentTimeMillis()
        prefs(appContext).edit()
            .putInt(KEY_TARGET, targetVersionCode)
            .putLong(KEY_DEADLINE, now + MAX_WINDOW_MS)
            .putInt(KEY_ATTEMPTS, 0)
            .apply()
        schedule(appContext, INITIAL_DELAY_MS)
        GuardRemoteLogger.logInfo(
            appContext,
            "update",
            "Post-update recovery armed before install",
            mapOf("target_version_code" to targetVersionCode.toString()),
        )
    }

    fun isPending(context: Context): Boolean =
        prefs(context.applicationContext).getInt(KEY_TARGET, 0) > 0

    suspend fun recover(context: Context, source: String) {
        val appContext = context.applicationContext
        val store = prefs(appContext)
        val target = store.getInt(KEY_TARGET, 0)
        if (target <= 0) return
        val now = System.currentTimeMillis()
        val deadline = store.getLong(KEY_DEADLINE, 0L)
        if (deadline > 0L && now > deadline) {
            clear(appContext)
            return
        }
        if (BuildConfig.VERSION_CODE < target) {
            if (deadline <= 0L) {
                store.edit().putLong(KEY_DEADLINE, now + MAX_WINDOW_MS).apply()
            }
            schedule(appContext, PENDING_WAIT_DELAY_MS)
            return
        }

        val app = appContext as? com.example.GuardianApplication
        val settings = app?.guardPreferencesRepository?.snapshot()
        if (settings != null && settings.armed) {
            GuardAutoRestore.restoreIfArmed(appContext, "update_recovery:$source", settings)
        }
        GuardNotificationRecovery.recover(appContext, "update_recovery:$source")

        val listenerReady = !GuardPermissions.isNotificationListenerEnabled(appContext) ||
            GuardNotificationListenerService.isConnected()
        val protectionReady = settings?.armed != true ||
            GuardController.value.protectionRunning
        if (listenerReady && protectionReady) {
            clear(appContext)
            GuardRemoteLogger.logInfo(
                appContext,
                "update",
                "Post-update recovery complete",
                mapOf("source" to source, "target_version_code" to target.toString()),
            )
            return
        }

        val attempts = store.getInt(KEY_ATTEMPTS, 0) + 1
        store.edit().putInt(KEY_ATTEMPTS, attempts).apply()
        val delay = when {
            attempts <= 1 -> 15_000L
            attempts == 2 -> 30_000L
            attempts == 3 -> 60_000L
            attempts <= 5 -> 120_000L
            else -> 300_000L
        }
        schedule(appContext, delay)
        GuardRemoteLogger.logWarn(
            appContext,
            "update",
            "Post-update recovery incomplete; retrying",
            mapOf(
                "source" to source,
                "attempts" to attempts.toString(),
                "listener_ready" to listenerReady.toString(),
                "protection_ready" to protectionReady.toString(),
            ),
        )
    }

    fun cancel(context: Context) {
        clear(context.applicationContext)
    }

    private fun clear(context: Context) {
        prefs(context).edit().clear().apply()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching {
            alarmManager.cancel(recoveryPendingIntent(context))
        }
    }

    private fun schedule(context: Context, delayMs: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = System.currentTimeMillis() + delayMs
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    recoveryPendingIntent(context),
                )
            } else {
                alarmManager.set(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    recoveryPendingIntent(context),
                )
            }
        } catch (error: Exception) {
            GuardRemoteLogger.logWarn(
                context,
                "update",
                "Unable to schedule update recovery alarm: ${error.javaClass.simpleName}",
            )
        }
    }

    private fun recoveryPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GuardUpdateRecoveryReceiver::class.java)
            .setAction(ACTION_RECOVERY)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
