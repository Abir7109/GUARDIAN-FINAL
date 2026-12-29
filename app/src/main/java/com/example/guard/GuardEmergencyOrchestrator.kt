package com.example.guard

import android.content.Context
import android.location.Location
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.example.GuardianApplication

object GuardEmergencyOrchestrator {
    private const val TAG = "GuardOrchestrator"

    data class ResponseResult(
        val incidentId: String,
        val autoReplySent: Boolean,
        val smsAcceptedToSender: Boolean,
        val contactsAlerted: Int,
    )

    suspend fun respond(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        settings: GuardSettings,
        device: GuardDeviceInfo,
        location: Location?,
        notificationContext: GuardNotificationContext? = null,
    ): ResponseResult {
        val app = context.applicationContext as? GuardianApplication
        val safeLocation = location.takeIf { GuardLocationConsent.isGranted(context) }
        val store = GuardRuntimeStore(context)
        val validSender = sender
            ?.takeIf { GuardSmsSender.isValidPhone(it) }
            ?.takeIf { !GuardSmsSender.isOwnNumber(context, it) }
        val replyContext = notificationReplyContext(source, notificationContext)
        val triggerPackage = replyContext?.packageName?.takeIf { it.isNotBlank() }
        val smsOrigin = GuardTriggerRouting.isSmsOrigin(source, triggerPackage)
        val allowSmsToTriggerSender =
            source != GuardTriggerSource.NOTIFICATION || smsOrigin
        val smsRecipient = validSender.takeIf { allowSmsToTriggerSender }
        val triggerSenderMasked = replyContext?.sender
            ?.takeIf { it.isNotBlank() }
            ?.let { GuardSmsSender.maskSender(it) }
            ?: sender?.takeIf { it.isNotBlank() }?.let { GuardSmsSender.maskSender(it) }
            ?: ""

        var triggerSavedAt = 0L
        val incidentId = store.recentIncidentId() ?: run {
            try {
                val map = safeLocation?.let {
                    "https://maps.google.com/?q=${it.latitude},${it.longitude}"
                }.orEmpty()
                app?.repository?.createIncidentOfflineFirst(
                    category = "suspected_theft",
                    title = "Guard security trigger (${source.label})",
                    description = buildString {
                        appendLine("Guardian detected a possible unauthorized use.")
                        appendLine("Source: ${source.label}")
                        if (triggerSenderMasked.isNotBlank()) appendLine("Sender: $triggerSenderMasked")
                        appendLine("Device: ${device.model}")
                        if (map.isNotBlank()) appendLine(map)
                    }.trim(),
                    deviceBrand = Build.MANUFACTURER.orEmpty(),
                    deviceModel = Build.MODEL.orEmpty(),
                    rawImei = "",
                    locationLabel = if (safeLocation != null) "Guard trigger location" else "",
                    latitude = safeLocation?.latitude,
                    longitude = safeLocation?.longitude,
                    accuracy = safeLocation?.accuracy,
                    locationConsent = safeLocation != null,
                    triggerChannel = source.label,
                    triggerSenderMasked = triggerSenderMasked,
                    triggerSenderPhone = validSender,
                    triggerPackage = replyContext?.packageName,
                )
            } catch (e: Exception) {
                Log.w(TAG, "Unable to create guard incident", e)
                null
            }
        }

        if (!incidentId.isNullOrBlank()) {
            store.setActiveIncident(incidentId)
            store.rememberRecentIncident(incidentId)
            val contextStore = GuardTriggerContextStore(context)
            val previousSavedAt = contextStore.get(incidentId)?.savedAtMillis ?: 0L
            triggerSavedAt = maxOf(System.currentTimeMillis(), previousSavedAt + 1L)
            contextStore.save(
                GuardTriggerContext(
                    incidentId = incidentId,
                    channel = source.label,
                    senderMasked = triggerSenderMasked,
                    senderPhone = validSender.orEmpty(),
                    packageName = replyContext?.packageName.orEmpty(),
                    notificationKey = replyContext?.notificationKey.orEmpty(),
                    hasReplyAction = replyContext?.replyAction != null,
                    savedAtMillis = triggerSavedAt,
                ),
            )
            GdIntakeLinkWorker.enqueue(context, incidentId, triggerSavedAt)
            GuardEventLogger.log(
                context,
                GuardEventLogger.Types.INCIDENT_CREATED,
                "Guard incident linked to ${source.label}",
                actorRole = source.label,
                location = safeLocation,
            )
            GuardTelemetryQueue(context).record(
                eventType = "incident_created",
                severity = "warning",
                source = source.label,
                note = "Guard incident created or reused",
                incidentId = incidentId,
                latitude = safeLocation?.latitude,
                longitude = safeLocation?.longitude,
            )
        }

        val replyText = GuardContactAlerter.buildMessage(source, device, safeLocation, incidentId)
        if (!incidentId.isNullOrBlank() && replyContext != null) {
            GuardNotificationReplyStore.rememberForIncident(incidentId, replyContext)
        }
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "Respond source=${source.label} senderValid=${validSender != null} " +
                    "location=${safeLocation != null} replyEnabled=${settings.locationReplyEnabled} " +
                    "notificationReply=${replyContext?.replyAction != null}",
            )
        }
        var autoReplySent = false
        val canChatReply = replyContext != null &&
            (replyContext.replyAction != null || replyContext.packageName.isNotBlank())
        if (
            source == GuardTriggerSource.NOTIFICATION &&
            settings.locationReplyEnabled &&
            canChatReply
        ) {
            autoReplySent = GuardNotificationReplier.sendReply(
                context,
                replyContext?.replyAction,
                replyText,
                replyContext?.packageName,
                replyContext?.sender,
                replyContext?.notificationKey,
            )
            if (autoReplySent) {
                GuardEventLogger.log(
                    context,
                    GuardEventLogger.Types.AUTO_REPLY,
                    "Automatic notification reply sent to ${GuardSmsSender.maskSender(replyContext.sender)}",
                    actorRole = source.label,
                    location = safeLocation,
                )
                GuardTelemetryQueue(context).record(
                    eventType = "auto_reply",
                    severity = "info",
                    source = "notification",
                    note = "Automatic reply sent through the triggering notification",
                    incidentId = incidentId,
                    latitude = safeLocation?.latitude,
                    longitude = safeLocation?.longitude,
                )
            }
        }

        if (
            source == GuardTriggerSource.NOTIFICATION &&
            settings.locationReplyEnabled &&
            !autoReplySent &&
            !canChatReply
        ) {
            GuardEventLogger.log(
                context,
                GuardEventLogger.Types.CHAT_REPLY_FAILED,
                "Triggering chat notification exposed no reply action; SMS fallback suppressed",
                actorRole = source.label,
                location = safeLocation,
            )
        }
        if (
            source == GuardTriggerSource.NOTIFICATION &&
            settings.locationReplyEnabled &&
            !autoReplySent
        ) {
            GuardTelemetryQueue(context).record(
                eventType = "chat_reply_failed",
                severity = "warning",
                source = "notification",
                note = if (canChatReply) {
                    "Automatic reply to the triggering chat failed; SMS fallback suppressed"
                } else {
                    "Triggering chat notification exposed no reply action; SMS fallback suppressed"
                },
                incidentId = incidentId,
                latitude = safeLocation?.latitude,
                longitude = safeLocation?.longitude,
                metadata = mapOf(
                    "package" to triggerPackage.orEmpty(),
                    "sms_fallback" to "suppressed",
                ),
            )
        }

        var smsSent = false
        var smsAccepted = false
        val shouldSendSms = when (source) {
            GuardTriggerSource.SMS -> true
            GuardTriggerSource.NOTIFICATION -> smsOrigin && !autoReplySent
            else -> true
        }
        if (shouldSendSms && smsRecipient != null && settings.locationReplyEnabled) {
            val dispatch = GuardSmsDispatcher.send(context, smsRecipient, replyText, incidentId)
            smsSent = dispatch.sent
            smsAccepted = dispatch.accepted
            if (smsAccepted) {
                GuardEventLogger.log(
                    context,
                    GuardEventLogger.Types.LOCATION_SENT,
                    if (smsSent) {
                        "Emergency reply sent to ${GuardSmsSender.maskSender(smsRecipient)}"
                    } else {
                        "Emergency reply queued for retry to ${GuardSmsSender.maskSender(smsRecipient)}"
                    },
                    actorRole = source.label,
                    location = safeLocation,
                )
                GuardTelemetryQueue(context).record(
                    eventType = "sms_reply",
                    severity = "info",
                    source = source.label,
                    note = if (smsSent) {
                        "Emergency reply SMS sent to triggering sender"
                    } else {
                        "Emergency reply SMS queued for retry to triggering sender"
                    },
                    incidentId = incidentId,
                    latitude = safeLocation?.latitude,
                    longitude = safeLocation?.longitude,
                    metadata = mapOf("accepted" to smsAccepted.toString(), "sent" to smsSent.toString()),
                )
            } else {
                Log.w(TAG, "Emergency reply SMS failed for ${smsRecipient.takeLast(4)}")
                GuardEventLogger.log(
                    context,
                    GuardEventLogger.Types.PERMISSION_MISSING,
                    "Emergency reply could not be sent to ${GuardSmsSender.maskSender(smsRecipient)}",
                    location = safeLocation,
                )
            }
        }
        if (shouldSendSms && settings.locationReplyEnabled && smsRecipient == null) {
            Log.w(TAG, "SMS reply skipped: sender is not a valid phone number")
        }

        if ((autoReplySent || smsAccepted) && smsRecipient != null) {
            app?.guardPreferencesRepository?.setLastTriggerSender(smsRecipient)
        }
        if (!incidentId.isNullOrBlank() && triggerSavedAt > 0L) {
            val contextStore = GuardTriggerContextStore(context)
            contextStore.markAlertAttempted(incidentId, triggerSavedAt)
            GdIntakeLinkWorker.enqueue(context, incidentId, triggerSavedAt)
        }
        if (!incidentId.isNullOrBlank()) {
            val captureRequested = settings.photoCaptureEnabled &&
                (validSender != null || replyContext != null) &&
                GuardServiceController.requestIntruderCapture(
                    context,
                    incidentId,
                    smsRecipient.orEmpty(),
                )
            if (!captureRequested) {
                val contextStore = GuardTriggerContextStore(context)
                val savedAt = contextStore.markPhotoLinkSettledForCurrentTrigger(incidentId)
                if (savedAt > 0L) {
                    GdIntakeLinkWorker.enqueue(context, incidentId, savedAt)
                    GuardTelemetryQueue(context).record(
                        eventType = "intruder_capture",
                        severity = "info",
                        source = "capture",
                        note = "Intruder photo capture skipped",
                        incidentId = incidentId,
                    )
                }
            }
        }
        if (!incidentId.isNullOrBlank()) {
            GuardServiceController.startLocationSharing(
                context,
                smsRecipient.orEmpty(),
                skipInitialSms = smsRecipient == null ||
                    ((autoReplySent || smsAccepted) && safeLocation != null),
            )
        }

        // Emergency-contact SMS is owned by the backend autopilot (TextBee via
        // the paired gateway phone). The triggered device must never message
        // the emergency contact directly.
        val contactsAlerted = 0

        if (!incidentId.isNullOrBlank()) {
            try {
                app?.repository?.addTimelineObservation(
                    incidentId,
                    buildString {
                        append("Emergency response: ")
                        append(if (autoReplySent) "app auto-reply" else "")
                        append(
                            when {
                                smsSent -> if (autoReplySent) ", SMS reply" else "SMS reply"
                                smsAccepted ->
                                    if (autoReplySent) ", SMS reply queued" else "SMS reply queued"
                                autoReplySent -> ""
                                else -> "no reply sent"
                            },
                        )
                    },
                    "guard_response",
                )
            } catch (e: Exception) {
                Log.w(TAG, "Unable to add response timeline entry", e)
            }
        }

        if (!incidentId.isNullOrBlank()) {
            try {
                app?.repository?.generateGuardCaseFile(incidentId, source.label)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to generate on-device case file", e)
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "Response autoReplySent=$autoReplySent smsSent=$smsSent " +
                    "smsAccepted=$smsAccepted contacts=$contactsAlerted",
            )
        }
        GuardTelemetryWorker.enqueue(context)
        return ResponseResult(
            incidentId = incidentId.orEmpty(),
            autoReplySent = autoReplySent,
            smsAcceptedToSender = smsAccepted,
            contactsAlerted = contactsAlerted,
        )
    }

    internal fun notificationReplyContext(
        source: GuardTriggerSource,
        explicit: GuardNotificationContext?,
    ): GuardNotificationContext? {
        if (source != GuardTriggerSource.NOTIFICATION) return null
        return explicit ?: GuardNotificationReplyStore.get()
    }
}
