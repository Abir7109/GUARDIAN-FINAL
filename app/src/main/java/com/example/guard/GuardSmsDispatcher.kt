package com.example.guard

import android.content.Context

data class GuardSmsDispatchResult(
    val transport: GuardSmsResult,
    val queued: Boolean,
) {
    val sent: Boolean get() = transport.sent
    val accepted: Boolean get() = transport.sent || queued
}

object GuardSmsDispatcher {
    suspend fun send(
        context: Context,
        recipient: String,
        message: String,
        incidentId: String? = null,
    ): GuardSmsDispatchResult {
        val result = GuardSmsSender.send(context, recipient, message)
        if (!result.retryable) {
            return GuardSmsDispatchResult(transport = result, queued = false)
        }
        val queued = GuardSmsQueue(context).enqueue(recipient, message, incidentId)
        if (queued) GuardSmsRetryWorker.enqueue(context)
        return GuardSmsDispatchResult(transport = result, queued = queued)
    }

    fun flush(context: Context) {
        if (GuardSmsQueue(context).count() > 0) {
            GuardSmsRetryWorker.enqueue(context)
        }
    }
}
