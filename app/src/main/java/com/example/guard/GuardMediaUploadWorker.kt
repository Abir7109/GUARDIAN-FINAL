package com.example.guard

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.GuardianApplication
import com.example.data.local.GuardMediaQueueDao
import com.example.data.local.GuardMediaQueueEntity
import com.example.data.remote.GuardianApiService
import com.example.data.sync.IncidentSyncWorker
import kotlinx.coroutines.flow.first
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class GuardMediaUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? GuardianApplication ?: return Result.success()
        val dao = app.database.guardMediaQueueDao()
        dao.pruneCompleted(System.currentTimeMillis() - RETENTION_MS)
        val due = dao.getDue(MAX_ITEMS)
        if (due.isEmpty()) return Result.success()

        val session = runCatching { app.preferencesRepository.prefsFlow.first() }.getOrNull()
        val accessToken = session?.accessToken.orEmpty()
        var retry = false

        for (item in due) {
            if (System.currentTimeMillis() - item.capturedAtMillis > MAX_AGE_MS) {
                dao.markFailed(item.id, "Expired before upload")
                settleGate(item)
                continue
            }
            if (!item.viewUrl.isNullOrBlank()) {
                when (sendLink(item)) {
                    LinkResult.SENT -> {
                        dao.markLinkSent(item.id)
                        settleGate(item)
                    }
                    LinkResult.RETRY -> {
                        if (noteFailure(dao, item, "Link SMS was not accepted")) {
                            retry = true
                        } else {
                            settleGate(item)
                        }
                    }
                    LinkResult.DROP -> {
                        dao.markFailed(item.id, "Link SMS could not be delivered")
                        settleGate(item)
                    }
                }
                continue
            }
            if (accessToken.isBlank()) {
                if (item.attempts == 0) {
                    GuardEventLogger.logAsync(
                        applicationContext,
                        GuardEventLogger.Types.PERMISSION_MISSING,
                        "Intruder photos are waiting for a sign-in; open Guardian and log in to upload them",
                    )
                }
                retry = true
                continue
            }

            val rear = existingFile(item.rearPath)
            val front = existingFile(item.frontPath)
            if (rear == null && front == null) {
                dao.markFailed(item.id, "Captured files are missing")
                settleGate(item)
                continue
            }

            val serverIncidentId = runCatching {
                app.database.incidentDao().getIncidentById(item.incidentId)?.serverId
            }.getOrNull().orEmpty()
            if (serverIncidentId.isBlank()) {
                IncidentSyncWorker.enqueue(applicationContext)
                retry = true
                continue
            }

            val response = runCatching {
                GuardianApiService.create(applicationContext).uploadGuardCapture(
                    bearer = "Bearer $accessToken",
                    incidentId = serverIncidentId.toRequestBody(TEXT_PLAIN),
                    deviceFingerprint = GuardTelemetryQueue(applicationContext)
                        .deviceFingerprint()
                        .toRequestBody(TEXT_PLAIN),
                    capturedAt = isoUtc(item.capturedAtMillis).toRequestBody(TEXT_PLAIN),
                    rear = rear?.let { filePart("rear", it) },
                    front = front?.let { filePart("front", it) },
                )
            }.getOrElse { error ->
                Log.w(TAG, "Intruder photo upload failed", error)
                if (noteFailure(dao, item, error.javaClass.simpleName)) {
                    retry = true
                } else {
                    settleGate(item)
                }
                continue
            }

            if (!response.isSuccessful) {
                if (noteFailure(dao, item, "HTTP ${response.code()}")) {
                    retry = true
                } else {
                    settleGate(item)
                }
                continue
            }
            val viewUrl = response.body()?.viewUrl
            if (viewUrl.isNullOrBlank()) {
                if (noteFailure(dao, item, "Upload returned no view link")) {
                    retry = true
                } else {
                    settleGate(item)
                }
                continue
            }

            dao.markUploaded(item.id, viewUrl)
            val updated = item.copy(viewUrl = viewUrl)
            when (sendLink(updated)) {
                LinkResult.SENT -> {
                    dao.markLinkSent(item.id)
                    settleGate(item)
                }
                LinkResult.RETRY -> {
                    if (noteFailure(dao, updated, "Link SMS was not accepted")) {
                        retry = true
                    } else {
                        settleGate(item)
                    }
                }
                LinkResult.DROP -> {
                    dao.markFailed(item.id, "Link SMS could not be delivered")
                    settleGate(item)
                }
            }
        }

        return if (retry) Result.retry() else Result.success()
    }

    private fun settleGate(item: GuardMediaQueueEntity) {
        GuardPhotoDelivery.settlePhotoGate(applicationContext, item.incidentId)
    }

    private suspend fun noteFailure(
        dao: GuardMediaQueueDao,
        item: GuardMediaQueueEntity,
        error: String,
    ): Boolean {
        val nextAttempts = item.attempts + 1
        return if (nextAttempts >= MAX_ATTEMPTS) {
            dao.markFailed(item.id, error)
            GuardEventLogger.logAsync(
                applicationContext,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Intruder photos could not be delivered: $error",
            )
            false
        } else {
            dao.markAttempt(item.id, error)
            true
        }
    }

    private suspend fun sendLink(item: GuardMediaQueueEntity): LinkResult {
        val viewUrl = item.viewUrl?.takeIf { it.isNotBlank() } ?: return LinkResult.DROP
        val message = "Guardian captured intruder photos during the alert. View them within 24 hours: $viewUrl"
        val replyContext = GuardNotificationReplyStore.getForIncident(item.incidentId)
        if (replyContext != null &&
            (replyContext.replyAction != null || replyContext.packageName.isNotBlank())
        ) {
            val replied = GuardNotificationReplier.sendReply(
                applicationContext,
                replyContext.replyAction,
                message,
                replyContext.packageName,
                replyContext.sender,
                replyContext.notificationKey,
            )
            GuardNotificationReplyStore.clearForIncident(item.incidentId)
            if (replied) {
                GuardEventLogger.logAsync(
                    applicationContext,
                    GuardEventLogger.Types.AUTO_REPLY,
                    "Intruder photo link sent through ${replyContext.packageName}",
                )
                GuardTelemetryQueue(applicationContext).record(
                    eventType = "photo_link_sent",
                    severity = "info",
                    source = "notification",
                    note = "Intruder photo link sent through ${replyContext.packageName}",
                    incidentId = item.incidentId,
                    metadata = mapOf("package" to replyContext.packageName),
                )
                return LinkResult.SENT
            }
            Log.w(TAG, "Notification reply for photo link failed; falling back")
        }
        val trigger = GuardTriggerContextStore(applicationContext).get(item.incidentId)
        val chatTrigger = when {
            trigger != null && trigger.channel.equals("notification", ignoreCase = true) ->
                !GuardTriggerRouting.isSmsOrigin(trigger.channel, trigger.packageName)
            trigger == null && replyContext != null && replyContext.packageName.isNotBlank() ->
                !GuardTriggerRouting.isSmsOrigin("notification", replyContext.packageName)
            else -> false
        }
        val triggerPackage = trigger?.packageName?.takeIf { it.isNotBlank() }
            ?: replyContext?.packageName?.takeIf { it.isNotBlank() }
            ?: ""
        if (chatTrigger) {
            GuardEventLogger.logAsync(
                applicationContext,
                GuardEventLogger.Types.CHAT_REPLY_FAILED,
                "Intruder photo link chat delivery failed; SMS to trigger sender suppressed",
            )
            GuardTelemetryQueue(applicationContext).record(
                eventType = "photo_link_failed",
                severity = "warning",
                source = "notification",
                note = "Intruder photo link chat delivery failed; SMS to trigger sender suppressed",
                incidentId = item.incidentId,
                metadata = mapOf("package" to triggerPackage),
            )
            GuardTelemetryWorker.enqueue(applicationContext)
            return LinkResult.DROP
        }
        val recipient = item.recipient
        if (!GuardSmsSender.isValidPhone(recipient)) return LinkResult.DROP
        val dispatch = GuardSmsDispatcher.send(
            applicationContext,
            recipient,
            message,
            item.incidentId,
        )
        return if (dispatch.accepted) LinkResult.SENT else LinkResult.RETRY
    }

    private fun existingFile(path: String?): File? =
        path?.let(::File)?.takeIf { it.exists() && it.length() > 0L }

    private fun filePart(name: String, file: File): MultipartBody.Part =
        MultipartBody.Part.createFormData(
            name,
            file.name,
            file.asRequestBody("image/jpeg".toMediaTypeOrNull()),
        )

    private fun isoUtc(millis: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(millis))
    }

    private enum class LinkResult { SENT, RETRY, DROP }

    companion object {
        private const val TAG = "GuardMediaUpload"
        private const val WORK_NAME = "guard_media_upload"
        private const val MAX_ATTEMPTS = 6
        private const val MAX_ITEMS = 5
        private const val MAX_AGE_MS = 24 * 60 * 60 * 1000L
        private const val RETENTION_MS = 3 * 24 * 60 * 60 * 1000L
        private val TEXT_PLAIN = "text/plain".toMediaTypeOrNull()

        fun enqueue(context: Context) {
            runCatching {
                val request = OneTimeWorkRequestBuilder<GuardMediaUploadWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build(),
                    )
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL,
                        30,
                        TimeUnit.SECONDS,
                    )
                    .build()
                WorkManager.getInstance(context)
                    .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
            }
        }
    }
}
