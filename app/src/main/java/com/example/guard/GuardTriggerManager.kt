package com.example.guard

import android.content.Context
import android.util.Log
import com.example.BuildConfig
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
        val matched = keyword.isNotEmpty() &&
            normalize(body).contains(normalize(keyword), ignoreCase = true)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "SMS received armed=${settings.armed} match=$matched sender=${sender.takeLast(4)} body=$body")
        }
        if (!settings.armed) return false
        if (keyword.isEmpty()) return false
        if (!matched) return false
        val triggered = trigger(context, GuardTriggerSource.SMS, sender, bypassCooldown = false)
        if (!triggered) {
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
        val matched = keyword.isNotEmpty() &&
            normalize(text).contains(normalize(keyword), ignoreCase = true)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Notification received armed=${settings.armed} match=$matched sender=${sender.takeLast(4)} text=$text")
        }
        if (!settings.armed) return false
        if (keyword.isEmpty()) return false
        if (!matched) return false
        return trigger(
            context = context,
            source = source,
            sender = sender,
            bypassCooldown = false,
            notificationContext = notificationContext,
        )
    }

    suspend fun triggerFromSensor(context: Context, source: GuardTriggerSource): Boolean {
        val app = context.applicationContext as? GuardianApplication ?: return false
        val settings = app.guardPreferencesRepository.snapshot()
        if (!settings.armed) return false

        val location = GuardLocationHelper.getCurrentLocation(context)
        if (GuardSafeZone.isInside(settings, location)) {
            GuardEventLogger.log(
                context,
                GuardEventLogger.Types.TRIGGER,
                "${source.label} detected inside configured safe zone; siren suppressed",
                location = location,
            )
            return false
        }

        return trigger(context, source, settings.lastTriggerSender.ifBlank { null }, bypassCooldown = false)
    }

    suspend fun trigger(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        bypassCooldown: Boolean = false,
        notificationContext: GuardNotificationContext? = null,
    ): Boolean {
        if (BuildConfig.DEBUG && debugDryRun) {
            Log.d(TAG, "Dry run: trigger matched for ${source.label}${sender?.let { " from $it" } ?: ""}")
            return false
        }
        if (!bypassCooldown && !acquireCooldown()) {
            Log.d(TAG, "Trigger suppressed by cooldown")
            return false
        }

        val app = context.applicationContext as? GuardianApplication ?: return false
        val settings = app.guardPreferencesRepository.snapshot()

        GuardLockdownController.engage(context, source, sender, null)
        GuardEventLogger.log(
            context,
            GuardEventLogger.Types.TRIGGER,
            "Triggered by ${source.label}${sender?.let { " from $it" } ?: ""}",
            actorRole = source.label,
        )

        val location = GuardLocationHelper.getCurrentLocation(context)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Trigger ${source.label} location=${location?.latitude},${location?.longitude}")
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
        return true
    }

    suspend fun testSiren(context: Context): Boolean {
        val device = GuardSystemInfo.collect(context)
        val location = GuardLocationHelper.getLastKnownLocation(context)
        GuardEventLogger.log(
            context,
            GuardEventLogger.Types.TEST_SIREN,
            "Manual siren test on ${device.model}",
            actorRole = "owner",
            location = location,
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
            GuardController.resetAlarm()
            GuardNotificationHelper.cancelAlarmNotification(context)
        }
        return started
    }

    private fun normalize(text: String): String =
        text.lowercase()
            .replace(Regex("\\bu\\b"), "you")
            .replace(Regex("\\br\\b"), "are")
            .replace(Regex("\\s+"), " ")
            .trim()

    private suspend fun sendLateReplyIfAlarmActive(context: Context, sender: String) {
        if (!GuardSmsSender.isValidPhone(sender)) return
        val app = context.applicationContext as? GuardianApplication ?: return
        val store = GuardRuntimeStore(context)
        if (!store.isLockdownActive) return
        val settings = app.guardPreferencesRepository.snapshot()
        if (!settings.locationReplyEnabled) return
        if (settings.lastTriggerSender == sender) return
        val location = GuardLocationHelper.getCurrentLocation(context)
        val device = GuardSystemInfo.collect(context)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Late location reply sender=${sender.takeLast(4)} location=${location != null}")
        }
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
