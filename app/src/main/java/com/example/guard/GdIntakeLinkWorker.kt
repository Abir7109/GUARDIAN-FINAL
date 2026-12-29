package com.example.guard

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.local.GuardianDatabase
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GdIntakeDeliveryReq
import com.example.data.remote.GdIntakeLinkReq
import com.example.data.remote.GuardianApiService
import com.example.data.sync.IncidentSyncWorker
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class GdIntakeLinkWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val incidentId = inputData.getString(KEY_INCIDENT_ID).orEmpty()
        if (incidentId.isBlank()) return Result.failure()

        val store = GuardTriggerContextStore(applicationContext)
        val trigger = store.get(incidentId) ?: return Result.success()
        val requestedSavedAt = inputData.getLong(KEY_TRIGGER_SAVED_AT, 0L)
        if (requestedSavedAt > 0L && trigger.savedAtMillis != requestedSavedAt) {
            return Result.success()
        }
        val triggerSavedAt = trigger.savedAtMillis
        if (store.wasGdRequested(incidentId, triggerSavedAt)) return Result.success()
        waitForAlertAndPhotoGate(store, incidentId, triggerSavedAt)
        if (store.get(incidentId)?.savedAtMillis != triggerSavedAt) return Result.success()

        val db = GuardianDatabase.getInstance(applicationContext)
        val incident = db.incidentDao().getIncidentById(incidentId) ?: return Result.success()
        val serverIncidentId = incident.serverId.orEmpty()
        if (serverIncidentId.isBlank()) {
            IncidentSyncWorker.enqueue(applicationContext)
            return retryOrGiveUp()
        }

        val prefs = UserPreferencesRepository(applicationContext).prefsFlow.first()
        if (prefs.accessToken.isBlank()) return Result.success()
        if (store.get(incidentId)?.savedAtMillis != triggerSavedAt) return Result.success()

        val api = GuardianApiService.create(applicationContext)
        val bearer = "Bearer ${prefs.accessToken}"
        val smsOrigin = GuardTriggerRouting.isSmsOrigin(trigger.channel, trigger.packageName)
        val chatAvailable = trigger.channel.equals("notification", ignoreCase = true) &&
            (trigger.hasReplyAction || trigger.packageName.isNotBlank())
        val response = runCatching {
            api.createGdIntakeLink(
                bearer,
                GdIntakeLinkReq(
                    incidentId = serverIncidentId,
                    triggerChannel = trigger.channel,
                    triggerSenderMasked = trigger.senderMasked,
                    triggerSenderPhone = trigger.senderPhone.takeIf { smsOrigin }.orEmpty(),
                    triggerPackage = trigger.packageName,
                    chatAvailable = chatAvailable,
                ),
            )
        }.getOrElse { error ->
            Log.w(TAG, "Unable to request GD intake link", error)
            return retryOrGiveUp()
        }

        if (!response.isSuccessful) {
            if (response.code() == 404 && runAttemptCount < 4) {
                IncidentSyncWorker.enqueue(applicationContext)
                return Result.retry()
            }
            if (response.code() in 400..499) {
                Log.w(TAG, "GD intake link rejected (HTTP ${response.code()})")
                return Result.success()
            }
            return retryOrGiveUp()
        }

        val body = response.body() ?: return Result.success()
        if (store.get(incidentId)?.savedAtMillis != triggerSavedAt) return Result.success()
        val token = body.token.orEmpty()
        val intakeUrl = body.intakeUrl.orEmpty()
        if (token.isBlank() || intakeUrl.isBlank()) return Result.success()

        val chatLinkPending = body.link.status in setOf("created", "awaiting_chat")
        var chatDelivered = false
        if (chatAvailable && chatLinkPending) {
            val sent = GuardNotificationReplier.sendReply(
                context = applicationContext,
                action = null,
                text = chatMessage(intakeUrl),
                packageName = trigger.packageName,
                senderHint = trigger.senderMasked,
                notificationKey = trigger.notificationKey,
            )
            chatDelivered = sent
            val delivery = runCatching {
                api.reportGdIntakeDelivery(
                    bearer,
                    body.link.id,
                    GdIntakeDeliveryReq(
                        success = sent,
                        error = if (sent) null else "Chat reply unavailable on device",
                    ),
                )
            }.getOrNull()
            val deliveryAccepted = delivery?.isSuccessful == true
            if (!sent && !deliveryAccepted) return retryOrGiveUp()
            GuardEventLogger.log(
                applicationContext,
                GuardEventLogger.Types.AUTO_REPLY,
                when {
                    sent -> "GD intake link sent through the triggering chat"
                    smsOrigin -> "GD intake link chat delivery failed; SMS fallback requested"
                    else -> "GD intake link chat delivery failed; SMS fallback suppressed for chat trigger"
                },
            )
        }

        store.markGdRequested(incidentId, triggerSavedAt)
        GuardTelemetryQueue(applicationContext).record(
            eventType = "gd_intake_link",
            severity = "info",
            source = trigger.channel.ifBlank { "guard" },
            note = when {
                chatDelivered -> "GD intake link delivered via chat"
                chatAvailable -> if (smsOrigin) {
                    "GD intake link chat delivery failed; SMS fallback requested"
                } else {
                    "GD intake link chat delivery failed; SMS fallback suppressed"
                }
                smsOrigin -> "GD intake link delivered via SMS"
                else -> "GD intake link created for trusted-contact fallback"
            },
        )
        return Result.success()
    }

    private suspend fun waitForAlertAndPhotoGate(
        store: GuardTriggerContextStore,
        incidentId: String,
        triggerSavedAt: Long,
    ) {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        while (!store.isGdGateOpen(incidentId, triggerSavedAt)) {
            if (store.get(incidentId)?.savedAtMillis != triggerSavedAt) return
            if (android.os.SystemClock.elapsedRealtime() - startedAt >= GATE_MAX_WAIT_MS) return
            kotlinx.coroutines.delay(GATE_POLL_MS)
        }
    }

    private fun retryOrGiveUp(): Result =
        if (runAttemptCount < 5) Result.retry() else Result.success()

    private fun chatMessage(intakeUrl: String): String = buildString {
        appendLine("Guardian AI — ফোন উদ্ধারে সহায়তার জন্য আপনার তথ্য প্রয়োজন।")
        appendLine()
        appendLine("এই নিরাপদ ফর্মে প্রয়োজনীয় GD তথ্য দিন:")
        append(intakeUrl)
        appendLine()
        appendLine()
        append("এটি পুলিশি জিডি নয়; আপনার তথ্য দিয়ে জিডি খসড়া তৈরি হবে।")
    }

    companion object {
        private const val TAG = "GdIntakeLinkWorker"
        private const val KEY_INCIDENT_ID = "incident_id"
        private const val KEY_TRIGGER_SAVED_AT = "trigger_saved_at"
        private const val WORK_PREFIX = "gd_intake_link_"
        private const val GATE_POLL_MS = 500L
        private const val GATE_MAX_WAIT_MS = 35_000L

        fun enqueue(context: Context, incidentId: String, triggerSavedAtMillis: Long? = null) {
            if (incidentId.isBlank()) return
            runCatching {
                val savedAt = triggerSavedAtMillis
                    ?: GuardTriggerContextStore(context).get(incidentId)?.savedAtMillis
                    ?: 0L
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = OneTimeWorkRequestBuilder<GdIntakeLinkWorker>()
                    .setConstraints(constraints)
                    .setBackoffCriteria(
                        androidx.work.BackoffPolicy.EXPONENTIAL,
                        30,
                        TimeUnit.SECONDS,
                    )
                    .setInputData(
                        workDataOf(
                            KEY_INCIDENT_ID to incidentId,
                            KEY_TRIGGER_SAVED_AT to savedAt,
                        ),
                    )
                    .build()
                val uniqueName = if (savedAt > 0L) {
                    "$WORK_PREFIX${incidentId}_$savedAt"
                } else {
                    "$WORK_PREFIX$incidentId"
                }
                WorkManager.getInstance(context)
                    .enqueueUniqueWork(
                        uniqueName,
                        ExistingWorkPolicy.REPLACE,
                        request,
                    )
            }
        }
    }
}
