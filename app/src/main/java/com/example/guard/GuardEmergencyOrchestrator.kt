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
        val store = GuardRuntimeStore(context)
        val validSender = sender
            ?.takeIf { GuardSmsSender.isValidPhone(it) }
            ?.takeIf { !GuardSmsSender.isOwnNumber(context, it) }

        val incidentId = store.recentIncidentId() ?: run {
            try {
                val map = location?.let {
                    "https://maps.google.com/?q=${it.latitude},${it.longitude}"
                }.orEmpty()
                app?.repository?.createIncidentOfflineFirst(
                    category = "suspected_theft",
                    title = "Guard security trigger (${source.label})",
                    description = buildString {
                        appendLine("Guardian detected a possible unauthorized use.")
                        appendLine("Source: ${source.label}")
                        if (sender != null) appendLine("Sender: $sender")
                        appendLine("Device: ${device.model}")
                        if (map.isNotBlank()) appendLine(map)
                    }.trim(),
                    deviceBrand = Build.MANUFACTURER.orEmpty(),
                    deviceModel = Build.MODEL.orEmpty(),
                    rawImei = "",
                    locationLabel = if (location != null) "Guard trigger location" else "",
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    accuracy = location?.accuracy,
                    locationConsent = location != null,
                )
            } catch (e: Exception) {
                Log.w(TAG, "Unable to create guard incident", e)
                null
            }
        }

        if (!incidentId.isNullOrBlank()) {
            store.setActiveIncident(incidentId)
            store.rememberRecentIncident(incidentId)
            GuardEventLogger.log(
                context,
                GuardEventLogger.Types.INCIDENT_CREATED,
                "Guard incident linked to ${source.label}",
                actorRole = source.label,
                location = location,
            )
            GuardTelemetryQueue(context).record(
                eventType = "incident_created",
                severity = "warning",
                source = source.label,
                note = "Guard incident created or reused",
                incidentId = incidentId,
                latitude = location?.latitude,
                longitude = location?.longitude,
            )
        }

        val replyText = GuardContactAlerter.buildMessage(source, device, location, incidentId)
        val replyContext = notificationContext ?: GuardNotificationReplyStore.get()
        if (!incidentId.isNullOrBlank() && replyContext != null) {
            GuardNotificationReplyStore.rememberForIncident(incidentId, replyContext)
        }
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "Respond source=${source.label} senderValid=${validSender != null} " +
                    "location=${location != null} replyEnabled=${settings.locationReplyEnabled} " +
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
                    "Automatic notification reply sent to ${replyContext.sender}",
                    actorRole = source.label,
                    location = location,
                )
                GuardTelemetryQueue(context).record(
                    eventType = "auto_reply",
                    severity = "info",
                    source = "notification",
                    note = "Automatic reply sent through the triggering notification",
                    incidentId = incidentId,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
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
                "Triggering chat notification exposed no reply action; falling back to SMS",
                actorRole = source.label,
                location = location,
            )
        }

        var smsSent = false
        var smsAccepted = false
        val shouldSendSms = when (source) {
            GuardTriggerSource.SMS -> true
            GuardTriggerSource.NOTIFICATION -> !autoReplySent
            else -> true
        }
        if (shouldSendSms && validSender != null && settings.locationReplyEnabled) {
            val dispatch = GuardSmsDispatcher.send(context, validSender, replyText, incidentId)
            smsSent = dispatch.sent
            smsAccepted = dispatch.accepted
            if (smsAccepted) {
                GuardEventLogger.log(
                    context,
                    GuardEventLogger.Types.LOCATION_SENT,
                    if (smsSent) {
                        "Emergency reply sent to $validSender"
                    } else {
                        "Emergency reply queued for retry to $validSender"
                    },
                    actorRole = source.label,
                    location = location,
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
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    metadata = mapOf("accepted" to smsAccepted.toString(), "sent" to smsSent.toString()),
                )
            } else {
                Log.w(TAG, "Emergency reply SMS failed for ${validSender.takeLast(4)}")
                GuardEventLogger.log(
                    context,
                    GuardEventLogger.Types.PERMISSION_MISSING,
                    "Emergency reply could not be sent to $validSender",
                    location = location,
                )
            }
        }
        if (shouldSendSms && settings.locationReplyEnabled && validSender == null) {
            Log.w(TAG, "SMS reply skipped: sender is not a valid phone number")
        }

        if ((autoReplySent || smsAccepted) && validSender != null) {
            app?.guardPreferencesRepository?.setLastTriggerSender(validSender)
        }
        if (!incidentId.isNullOrBlank() && settings.photoCaptureEnabled &&
            (validSender != null || replyContext != null)
        ) {
            GuardServiceController.requestIntruderCapture(
                context,
                incidentId,
                validSender.orEmpty(),
            )
        }
        if (!incidentId.isNullOrBlank()) {
            GuardServiceController.startLocationSharing(
                context,
                validSender.orEmpty(),
                skipInitialSms = autoReplySent || smsAccepted,
            )
        }

        var contactsAlerted = 0
        if (!incidentId.isNullOrBlank() && !store.contactsWereAlerted(incidentId)) {
            contactsAlerted = try {
                GuardContactAlerter.alertConsentingContacts(
                    context,
                    incidentId,
                    source,
                    device,
                    location,
                    excludePhone = validSender,
                )
            } catch (e: Exception) {
                Log.w(TAG, "Trusted contact alerts failed", e)
                0
            }
            store.markContactsAlerted(incidentId)
            if (contactsAlerted > 0) {
                GuardEventLogger.log(
                    context,
                    GuardEventLogger.Types.CONTACTS_ALERTED,
                    "Alerted $contactsAlerted consenting trusted contact(s)",
                    actorRole = source.label,
                    location = location,
                )
                GuardTelemetryQueue(context).record(
                    eventType = "contacts_alerted",
                    severity = "info",
                    source = source.label,
                    note = "Alerted $contactsAlerted consenting trusted contact(s)",
                    incidentId = incidentId,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    metadata = mapOf("count" to contactsAlerted.toString()),
                )
                try {
                    app?.repository?.addTimelineObservation(
                        incidentId,
                        "Alerted $contactsAlerted consenting trusted contact(s)",
                        "contact_alert_sent",
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to add contact alert timeline entry", e)
                }
            }
        }

        if (!incidentId.isNullOrBlank()) {
            try {
                app?.repository?.addTimelineObservation(
                    incidentId,
                    buildString {
                        append("Emergency response: ")
                        append(if (autoReplySent) "app auto-reply, " else "")
                        append(
                            when {
                                smsSent -> "SMS reply, "
                                smsAccepted -> "SMS reply queued, "
                                else -> ""
                            },
                        )
                        append("$contactsAlerted contact alert(s)")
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
}
