package com.example.guard

import android.content.Context
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.util.Log

object GuardLockdownController {
    private const val TAG = "GuardLockdown"
    private const val LOCK_DELAY_MS = 1_200L
    private val handler = Handler(Looper.getMainLooper())

    fun engage(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        location: Location?,
    ) {
        val appContext = context.applicationContext
        GuardRuntimeStore(appContext).startAlarm(source, sender)
        GuardNotificationHelper.showAlarmNotification(appContext, source, sender, location)
        val sirenStarted = GuardServiceController.startSiren(appContext, source)
        if (!sirenStarted) {
            GuardEventLogger.logAsync(
                appContext,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Siren service could not start; alarm notification remains active",
                actorRole = source.label,
                location = location,
            )
            GuardRemoteLogger.logError(
                appContext,
                "lockdown",
                "Siren service could not start; alarm notification remains active",
                mapOf("source" to source.label),
            )
        }
        GuardEmergencyLauncher.launch(appContext, source, sender, location)
        scheduleSystemLock(appContext)
        val accessibilityReady = GuardPermissions.isAccessibilityServiceEnabled(appContext)
        GuardEventLogger.logAsync(
            appContext,
            GuardEventLogger.Types.TRIGGER,
            "Lockdown engaged for ${source.label}",
            actorRole = source.label,
            location = location,
        )
        if (!accessibilityReady) {
            GuardEventLogger.logAsync(
                appContext,
                GuardEventLogger.Types.LOCKDOWN_DEGRADED,
                "Accessibility is off: power-menu dismissal and system-wide hardware button blocking are degraded",
            )
        }
        GuardRemoteLogger.logInfo(
            appContext,
            "lockdown",
            "Lockdown engaged",
            mapOf(
                "source" to source.label,
                "siren_started" to sirenStarted.toString(),
                "accessibility" to accessibilityReady.toString(),
                "device_admin" to GuardDeviceAdmin.isActive(appContext).toString(),
                "secure_lock" to GuardDeviceAdmin.hasSecureLock(appContext).toString(),
                "has_location" to (location != null).toString(),
            ),
        )
        runCatching {
            GuardTelemetryQueue(appContext).record(
                eventType = "lockdown_engaged",
                severity = "critical",
                source = source.label,
                note = "Guard alarm and best-effort lockdown engaged",
                latitude = location?.latitude,
                longitude = location?.longitude,
                metadata = mapOf(
                    "accessibility" to accessibilityReady.toString(),
                    "device_admin" to GuardDeviceAdmin.isActive(appContext).toString(),
                    "secure_lock" to GuardDeviceAdmin.hasSecureLock(appContext).toString(),
                    "power_menu_guard" to accessibilityReady.toString(),
                    "volume_key_shield" to accessibilityReady.toString(),
                    "volume_key_shield_alarm_ui" to "true",
                    "hardware_button_shield" to accessibilityReady.toString(),
                    "hardware_button_shield_alarm_ui" to "true",
                ),
            )
        }.onFailure { Log.w(TAG, "Unable to queue lockdown telemetry", it) }
        GuardTelemetryWorker.enqueue(appContext)
    }

    fun release(context: Context, releasedBy: String = "owner") {
        val appContext = context.applicationContext
        handler.removeCallbacksAndMessages(null)
        runCatching { GuardRuntimeStore(appContext).clearAlarm() }
            .onFailure { Log.w(TAG, "Unable to clear alarm state", it) }
        runCatching { GuardServiceController.stopEverything(appContext) }
            .onFailure {
                Log.w(TAG, "Unable to stop guard services", it)
                GuardRemoteLogger.logWarn(
                    appContext,
                    "lockdown",
                    "Unable to stop guard services: ${it.javaClass.simpleName}",
                )
            }
        GuardEventLogger.logAsync(
            appContext,
            GuardEventLogger.Types.SIREN_STOPPED,
            "Alarm released by $releasedBy",
            actorRole = releasedBy,
        )
        GuardRemoteLogger.logInfo(
            appContext,
            "lockdown",
            "Alarm released",
            mapOf("released_by" to releasedBy),
        )
        runCatching {
            GuardTelemetryQueue(appContext).record(
                eventType = "alarm_released",
                severity = "info",
                source = releasedBy,
                note = "Guard alarm released",
            )
        }.onFailure { Log.w(TAG, "Unable to queue alarm release telemetry", it) }
        GuardTelemetryWorker.enqueue(appContext)
    }

    fun scheduleSystemLock(context: Context) {
        val appContext = context.applicationContext
        handler.postDelayed(
            {
                try {
                    val store = GuardRuntimeStore(appContext)
                    if (!store.isLockdownActive) return@postDelayed
                    if (!GuardDeviceAdmin.isActive(appContext)) {
                        Log.w(TAG, "Device admin unavailable; alarm UI remains but system lock is degraded")
                        GuardEventLogger.logAsync(
                            appContext,
                            GuardEventLogger.Types.PERMISSION_MISSING,
                            "Device admin unavailable during lockdown; automatic system lock skipped",
                        )
                        GuardRemoteLogger.logWarn(
                            appContext,
                            "lockdown",
                            "Device admin unavailable; automatic system lock skipped",
                        )
                        return@postDelayed
                    }
                    if (!GuardDeviceAdmin.hasSecureLock(appContext)) {
                        Log.w(TAG, "Secure lock unavailable; system lock skipped")
                        GuardEventLogger.logAsync(
                            appContext,
                            GuardEventLogger.Types.PERMISSION_MISSING,
                            "Secure system lock unavailable during lockdown",
                        )
                        GuardRemoteLogger.logWarn(
                            appContext,
                            "lockdown",
                            "Secure system lock unavailable; automatic lock skipped",
                        )
                        return@postDelayed
                    }
                    GuardRemoteLogger.logInfo(
                        appContext,
                        "lockdown",
                        "Locking device after trigger",
                    )
                    GuardDeviceAdmin.lockNow(appContext)
                } catch (e: Exception) {
                    Log.w(TAG, "Automatic system lock failed", e)
                    GuardRemoteLogger.logError(
                        appContext,
                        "lockdown",
                        "Automatic system lock failed: ${e.javaClass.simpleName}",
                    )
                }
            },
            LOCK_DELAY_MS,
        )
    }
}
