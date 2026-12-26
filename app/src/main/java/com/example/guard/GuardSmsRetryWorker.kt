package com.example.guard

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class GuardSmsRetryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val queue = GuardSmsQueue(applicationContext)
        if (!GuardLocationConsent.isGranted(applicationContext)) {
            queue.purgeLocation()
        }
        val pending = queue.pending()
        if (pending.isEmpty()) return Result.success()

        var retry = false
        for (item in pending) {
            val result = GuardSmsSender.send(applicationContext, item.recipient, item.message)
            when (result.status) {
                GuardSmsStatus.SENT -> {
                    queue.remove(item.id)
                    GuardEventLogger.logAsync(
                        applicationContext,
                        GuardEventLogger.Types.LOCATION_SENT,
                        "Queued emergency SMS sent after retry",
                    )
                }
                GuardSmsStatus.RETRY -> {
                    queue.markRetry(item.id, result.reason)
                    retry = true
                }
                GuardSmsStatus.FAILED -> {
                    queue.remove(item.id)
                    Log.w(TAG, "Dropping undeliverable queued SMS: ${result.reason}")
                    GuardEventLogger.logAsync(
                        applicationContext,
                        GuardEventLogger.Types.PERMISSION_MISSING,
                        "Queued emergency SMS could not be sent: ${result.reason.orEmpty()}",
                    )
                }
            }
        }
        return if (retry) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "GuardSmsRetry"
        private const val WORK_NAME = "guard_sms_retry"

        fun enqueue(context: Context) {
            runCatching {
                val request = OneTimeWorkRequestBuilder<GuardSmsRetryWorker>()
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL,
                        GuardConstants.SMS_RETRY_BACKOFF_SECONDS,
                        TimeUnit.SECONDS,
                    )
                    .build()
                WorkManager.getInstance(context)
                    .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            }
        }
    }
}
