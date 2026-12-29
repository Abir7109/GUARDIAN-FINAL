package com.example.guard

import android.content.Context
import android.content.Intent
import android.location.Location
import android.util.Log

object GuardLockdownController {
    private const val TAG = "GuardLockdown"

    suspend fun engage(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        location: Location?,
    ) {
        val appContext = context.applicationContext
        val deviceOwner = GuardDeviceAdmin.isDeviceOwner(appContext)
        val safeLocation = location.takeIf { GuardLocationConsent.isGranted(appContext) }
        GuardRuntimeStore(appContext).startAlarm(source, sender)
        GuardNotificationHelper.showAlarmNotification(appContext, source, sender, safeLocation)
        val sirenStarted = GuardServiceController.startSiren(appContext, source)
        if (!sirenStarted) {
            GuardEventLogger.logAsync(
                appContext,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Siren service could not start; alarm notification remains active",
                actorRole = source.label,
                location = safeLocation,
            )
            GuardRemoteLogger.logError(
                appContext,
                "lockdown",
                "Siren service could not start; alarm notification remains active",
                mapOf("source" to source.label),
            )
        }
        GuardEmergencyLauncher.launch(appContext, source, sender, safeLocation)
        val accessibilityReady = GuardPermissions.isAccessibilityServiceEnabled(appContext)
        GuardEventLogger.logAsync(
            appContext,
            GuardEventLogger.Types.TRIGGER,
            "Lockdown engaged for ${source.label}",
            actorRole = source.label,
            location = safeLocation,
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
                "device_owner" to deviceOwner.toString(),
                "secure_lock" to GuardDeviceAdmin.hasSecureLock(appContext).toString(),
                "has_location" to (safeLocation != null).toString(),
            ),
        )
        runCatching {
            GuardTelemetryQueue(appContext).record(
                eventType = "lockdown_engaged",
                severity = "critical",
                source = source.label,
                note = "Guard alarm and best-effort lockdown engaged",
                latitude = safeLocation?.latitude,
                longitude = safeLocation?.longitude,
                metadata = mapOf(
                    "accessibility" to accessibilityReady.toString(),
                    "device_admin" to GuardDeviceAdmin.isActive(appContext).toString(),
                    "device_owner" to deviceOwner.toString(),
                    "lock_task_global_actions_blocked" to deviceOwner.toString(),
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

    suspend fun restoreAfterBoot(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        powerShieldBypassed: Boolean,
    ) {
        val appContext = context.applicationContext
        val runtime = GuardRuntimeStore(appContext)
        val incidentId = runtime.activeIncidentId
        val shutdownObservedAction = runtime.shutdownObservedAction
        val bypassKind = if (shutdownObservedAction != null) {
            "shutdown_broadcast"
        } else {
            "power_off_or_reboot"
        }
        GuardController.setAlarmActive(true)
        GuardController.setLockdownActive(true)
        GuardNotificationHelper.showAlarmNotification(appContext, source, sender, null)
        val sirenStarted = GuardServiceController.startSiren(appContext, source)
        GuardServiceController.startLocationSharing(
            appContext,
            sender = "",
            skipInitialSms = true,
        )
        GuardEmergencyLauncher.bringToFront(appContext)
        GuardEventLogger.log(
            appContext,
            GuardEventLogger.Types.BOOT_RESTART,
            "Alarm restored after boot",
            actorRole = source.label,
        )
        GuardRemoteLogger.logInfo(
            appContext,
            "boot",
            "Lockdown restored after boot",
            mapOf(
                "source" to source.label,
                "siren_started" to sirenStarted.toString(),
                "power_shield_bypassed" to powerShieldBypassed.toString(),
                "bypass_signal" to bypassKind,
            ),
        )
        if (powerShieldBypassed) {
            GuardEventLogger.log(
                appContext,
                GuardEventLogger.Types.POWER_SHIELD_BYPASSED,
                "Power-off shield was bypassed; active lockdown restored automatically after boot",
                actorRole = source.label,
            )
            val metadata = mutableMapOf(
                "source" to source.label,
                "restored" to "true",
                "bypass" to bypassKind,
            )
            shutdownObservedAction?.let { metadata["shutdown_action"] = it }
            if (GuardDeviceAdmin.isDeviceOwner(appContext)) {
                metadata["device_owner"] = "true"
            }
            runCatching {
                GuardTelemetryQueue(appContext).record(
                    eventType = "power_shield_bypassed",
                    severity = "critical",
                    source = "power",
                    note = "Power-off shield was bypassed; active lockdown restored automatically after boot",
                    incidentId = incidentId,
                    metadata = metadata,
                )
            }.onFailure { Log.w(TAG, "Unable to queue power-shield bypass telemetry", it) }
            GuardTelemetryWorker.enqueue(appContext)
        }
        runtime.clearShutdownObserved()
    }

    fun release(context: Context, releasedBy: String = "owner") {
        val appContext = context.applicationContext
        runCatching { GuardRuntimeStore(appContext).clearAlarm() }
            .onFailure { Log.w(TAG, "Unable to clear alarm state", it) }
        runCatching {
            appContext.sendBroadcast(
                Intent(GuardConstants.ACTION_LOCKDOWN_RELEASED).setPackage(appContext.packageName),
            )
        }.onFailure { Log.w(TAG, "Unable to broadcast alarm release", it) }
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

}
