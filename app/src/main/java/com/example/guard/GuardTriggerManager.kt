package com.example.guard

import android.content.Context
import com.example.GuardianApplication
import java.util.concurrent.atomic.AtomicLong

object GuardTriggerManager {
    private const val TAG = "GuardTrigger"
    private val lastTriggerAt = AtomicLong(0L)

    @Volatile
    var debugDryRun: Boolean = false

    suspend fun onSmsReceived(context: Context, body: String, sender: String): Boolean {
        val app = context.applicationContext as? GuardianApplication ?: return false
        val settings = app.guardPreferencesRepository.snapshot()
        val keyword = settings.triggerKeyword.trim()
        val matchedKeyword = GuardKeywordMatcher.firstMatch(body, keyword)
        val matched = matchedKeyword != null
        val metadata = triggerMetadata(
            source = GuardTriggerSource.SMS.label,
            armed = settings.armed,
            matched = matched,
            keyword = matchedKeyword,
            sender = sender,
            preview = GuardRemoteLogger.preview(body),
        )
        when {
            !settings.armed && matched -> GuardRemoteLogger.logWarn(
                context,
                "trigger",
                "SMS keyword matched but Guard is disarmed",
                metadata,
            )
            !settings.armed -> GuardRemoteLogger.logDebug(
                context,
                "trigger",
                "SMS received while Guard is disarmed",
                metadata,
            )
            matched -> GuardRemoteLogger.logInfo(
                context,
                "trigger",
                "SMS keyword matched; starting alarm",
                metadata,
            )
            else -> GuardRemoteLogger.logDebug(
                context,
                "trigger",
                "SMS received without a keyword match",
                metadata,
            )
        }
        if (!settings.armed) return false
        if (keyword.isEmpty()) {
            GuardRemoteLogger.logWarn(context, "trigger", "Trigger keyword is empty", metadata)
            return false
        }
        if (!matched) return false
        val triggered = trigger(context, GuardTriggerSource.SMS, sender, bypassCooldown = false)
        if (!triggered) {
            GuardRemoteLogger.logWarn(
                context,
                "trigger",
                "SMS trigger matched but was not activated (cooldown or pipeline failure)",
                metadata,
            )
            sendLateReplyIfAlarmActive(context, sender)
        }
        return triggered
    }

    suspend fun onNotificationKeyword(
        context: Context,
        text: String,
        sender: String,
        source: GuardTriggerSource = GuardTriggerSource.NOTIFICATION,
        notificationContext: GuardNotificationContext? = null,
    ): Boolean {
        val app = context.applicationContext as? GuardianApplication ?: return false
        val settings = app.guardPreferencesRepository.snapshot()
        val keyword = settings.triggerKeyword.trim()
        val matchedKeyword = GuardKeywordMatcher.firstMatch(text, keyword)
        val matched = matchedKeyword != null
        val metadata = triggerMetadata(
            source = source.label,
            armed = settings.armed,
            matched = matched,
            keyword = matchedKeyword,
            sender = sender,
            preview = GuardRemoteLogger.preview(text),
        ) + buildMap {
            notificationContext?.let { put("package", it.packageName) }
        }
        when {
            !settings.armed && matched -> GuardRemoteLogger.logWarn(
                context,
                "trigger",
                "Chat keyword matched but Guard is disarmed",
                metadata,
            )
            !settings.armed -> GuardRemoteLogger.logDebug(
                context,
                "trigger",
                "Chat notification received while Guard is disarmed",
                metadata,
            )
            matched -> GuardRemoteLogger.logInfo(
                context,
                "trigger",
                "Chat keyword matched; starting alarm",
                metadata,
            )
            else -> GuardRemoteLogger.logDebug(
                context,
                "trigger",
                "Chat notification received without a keyword match",
                metadata,
            )
        }
        if (!settings.armed) return false
        if (keyword.isEmpty()) {
            GuardRemoteLogger.logWarn(context, "trigger", "Trigger keyword is empty", metadata)
            return false
        }
        if (!matched) return false
        val triggered = trigger(
            context = context,
            source = source,
            sender = sender,
            bypassCooldown = false,
            notificationContext = notificationContext,
        )
        if (!triggered) {
            GuardRemoteLogger.logDebug(
                context,
                "trigger",
                "Chat trigger matched but was not activated (cooldown or pipeline failure)",
                metadata,
            )
        }
        return triggered
    }

    suspend fun triggerFromSensor(
        context: Context,
        source: GuardTriggerSource,
        tamper: Boolean = false,
    ): Boolean {
        val app = context.applicationContext as? GuardianApplication ?: return false
        val settings = app.guardPreferencesRepository.snapshot()
        if (!settings.armed) {
            GuardRemoteLogger.logDebug(
                context,
                "trigger",
                "${source.label} sensor event ignored while disarmed",
            )
            return false
        }

        if (!tamper) {
            val location = if (GuardLocationConsent.isGranted(context)) {
                GuardLocationHelper.getCurrentLocation(context)
            } else {
                null
            }
            if (GuardSafeZone.isInside(settings, location)) {
                GuardEventLogger.log(
                    context,
                    GuardEventLogger.Types.TRIGGER,
                    "${source.label} detected inside configured safe zone; siren suppressed",
                    location = location,
                )
                GuardRemoteLogger.logInfo(
                    context,
                    "trigger",
                    "${source.label} sensor event suppressed inside safe zone",
                    mapOf("source" to source.label),
                )
                return false
            }
        }

        return trigger(
            context = context,
            source = source,
            sender = settings.lastTriggerSender.ifBlank { null },
            bypassCooldown = tamper,
        )
    }

    suspend fun trigger(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        bypassCooldown: Boolean = false,
        notificationContext: GuardNotificationContext? = null,
    ): Boolean {
        if (debugDryRun) {
            GuardRemoteLogger.logInfo(
                context,
                "trigger",
                "Dry run: ${source.label} trigger matched but was not activated",
                mapOf("source" to source.label),
            )
            return false
        }
        if (!bypassCooldown && !acquireCooldown()) {
            GuardRemoteLogger.logWarn(
                context,
                "trigger",
                "Trigger suppressed by cooldown",
                mapOf(
                    "source" to source.label,
                    "cooldown_ms" to GuardConstants.TRIGGER_COOLDOWN_MS.toString(),
                ),
            )
            return false
        }

        val app = context.applicationContext as? GuardianApplication ?: return false
        val settings = app.guardPreferencesRepository.snapshot()
        val packageName = notificationContext?.packageName

        return try {
            if (!GuardPermissions.isAccessibilityServiceEnabled(context)) {
                GuardRemoteLogger.logWarn(
                    context,
                    "power",
                    "Emergency started without accessibility; power-off shield unavailable",
                    mapOf("source" to source.label),
                )
            }
            GuardLockdownController.engage(context, source, sender, null)
            GuardEventLogger.log(
                context,
                GuardEventLogger.Types.TRIGGER,
                "Triggered by ${source.label}${sender?.let { " from $it" } ?: ""}",
                actorRole = source.label,
            )

            val location = if (GuardLocationConsent.isGranted(context)) {
                GuardLocationHelper.getCurrentLocation(context)
            } else {
                null
            }
            val device = GuardSystemInfo.collect(context)
            GuardEmergencyOrchestrator.respond(
                context = context,
                source = source,
                sender = sender,
                settings = settings,
                device = device,
                location = location,
                notificationContext = notificationContext,
            )
            GuardRemoteLogger.logInfo(
                context,
                "trigger",
                "Alarm activated by ${source.label}",
                buildMap {
                    put("source", source.label)
                    put("sender", maskSender(sender))
                    put("has_location", (location != null).toString())
                    put("battery", device.batteryPercent.toString())
                    put("network", device.network)
                    packageName?.let { put("package", it) }
                },
            )
            true
        } catch (error: Exception) {
            GuardRemoteLogger.logError(
                context,
                "trigger",
                "Alarm pipeline failed for ${source.label}: ${error.javaClass.simpleName}: ${error.message}",
                mapOf(
                    "source" to source.label,
                    "stack" to error.stackTraceToString().take(3000),
                ),
            )
            GuardEventLogger.logAsync(
                context,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Alarm pipeline failed for ${source.label}",
            )
            false
        }
    }

    suspend fun testSiren(context: Context): Boolean {
        val device = GuardSystemInfo.collect(context)
        val location = if (GuardLocationConsent.isGranted(context)) {
            GuardLocationHelper.getLastKnownLocation(context)
        } else {
            null
        }
        GuardEventLogger.log(
            context,
            GuardEventLogger.Types.TEST_SIREN,
            "Manual siren test on ${device.model}",
            actorRole = "owner",
            location = location,
        )
        GuardRemoteLogger.logInfo(
            context,
            "trigger",
            "Manual siren test requested",
            mapOf("device" to device.model),
        )
        GuardNotificationHelper.showAlarmNotification(context, GuardTriggerSource.MANUAL, null, location)
        GuardController.setAlarmActive(true)
        GuardController.setSirenActive(true)
        val started = GuardServiceController.startSiren(
            context,
            GuardTriggerSource.MANUAL,
            GuardConstants.TEST_SIREN_DURATION_MS,
        )
        if (!started) {
            GuardEventLogger.log(
                context,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Siren test failed because the siren service could not start",
                actorRole = "owner",
            )
            GuardRemoteLogger.logError(
                context,
                "trigger",
                "Siren test failed because the siren service could not start",
            )
            GuardController.resetAlarm()
            GuardNotificationHelper.cancelAlarmNotification(context)
        } else {
            GuardRemoteLogger.logInfo(context, "trigger", "Siren test started successfully")
        }
        return started
    }

    private fun triggerMetadata(
        source: String,
        armed: Boolean,
        matched: Boolean,
        keyword: String?,
        sender: String,
        preview: String,
    ): Map<String, String> = buildMap {
        put("source", source)
        put("armed", armed.toString())
        put("matched", matched.toString())
        keyword?.let { put("keyword", it) }
        put("sender", maskSender(sender))
        put("preview", preview)
    }

    private fun maskSender(sender: String?): String {
        val value = sender?.trim().orEmpty()
        if (value.isEmpty()) return ""
        if (GuardSmsSender.isValidPhone(value)) return value.takeLast(4)
        return value.take(40)
    }

    private suspend fun sendLateReplyIfAlarmActive(context: Context, sender: String) {
        if (!GuardSmsSender.isValidPhone(sender)) return
        val app = context.applicationContext as? GuardianApplication ?: return
        val store = GuardRuntimeStore(context)
        if (!store.isLockdownActive) return
        val settings = app.guardPreferencesRepository.snapshot()
        if (!settings.locationReplyEnabled) return
        if (settings.lastTriggerSender == sender) return
        val location = if (GuardLocationConsent.isGranted(context)) {
            GuardLocationHelper.getCurrentLocation(context)
        } else {
            null
        }
        val device = GuardSystemInfo.collect(context)
        GuardRemoteLogger.logDebug(
            context,
            "trigger",
            "Sending late location reply while alarm is active",
            mapOf("sender" to maskSender(sender), "has_location" to (location != null).toString()),
        )
        GuardEmergencyOrchestrator.respond(
            context = context,
            source = GuardTriggerSource.SMS,
            sender = sender,
            settings = settings,
            device = device,
            location = location,
        )
    }

    private fun acquireCooldown(): Boolean {
        val now = System.currentTimeMillis()
        while (true) {
            val last = lastTriggerAt.get()
            if (last > 0 && now - last < GuardConstants.TRIGGER_COOLDOWN_MS) return false
            if (lastTriggerAt.compareAndSet(last, now)) return true
        }
    }

    fun clearCooldown() {
        lastTriggerAt.set(0L)
    }
}
