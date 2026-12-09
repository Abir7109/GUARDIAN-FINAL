package com.example.guard

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log

data class GuardReplyAction(
    val pendingIntent: PendingIntent,
    val remoteInputs: Array<RemoteInput>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GuardReplyAction) return false
        return pendingIntent == other.pendingIntent
    }

    override fun hashCode(): Int = pendingIntent.hashCode()
}

object GuardNotificationReplier {
    private const val TAG = "GuardReply"

    fun extractReplyAction(notification: Notification): GuardReplyAction? {
        val actions = notification.actions ?: return null
        for (action in actions) {
            val inputs = action.remoteInputs
            val pendingIntent = action.actionIntent
            if (!inputs.isNullOrEmpty() && pendingIntent != null) {
                return GuardReplyAction(pendingIntent, inputs)
            }
        }
        return null
    }

    fun sendReply(
        context: Context,
        action: GuardReplyAction?,
        text: String,
        packageName: String? = null,
        senderHint: String? = null,
        notificationKey: String? = null,
    ): Boolean {
        var failure: Exception? = null
        if (action != null) {
            failure = trySend(context, action, text)
            if (failure == null) return true
        }

        val liveAction = if (!packageName.isNullOrBlank()) {
            GuardNotificationListenerService.findLiveReplyAction(
                packageName = packageName,
                senderHint = senderHint,
                notificationKey = notificationKey,
            )
        } else {
            null
        }
        if (liveAction != null && (action == null || liveAction.pendingIntent != action.pendingIntent)) {
            failure = trySend(context, liveAction, text) ?: return true
        }

        val error = failure ?: IllegalStateException("No chat reply action available")
        val detail = error.message?.take(160) ?: error.javaClass.simpleName
        Log.w(TAG, "Unable to send notification reply to ${packageName.orEmpty()}", error)
        GuardEventLogger.logAsync(
            context,
            GuardEventLogger.Types.CHAT_REPLY_FAILED,
            "Automatic chat reply failed (${packageName.orEmpty().ifBlank { "notification" }}): $detail",
        )
        return false
    }

    private fun trySend(context: Context, action: GuardReplyAction, text: String): Exception? {
        return try {
            val input = action.remoteInputs.firstOrNull()
                ?: return IllegalStateException("Reply action has no RemoteInput")
            val intent = Intent()
            val results = Bundle().apply { putCharSequence(input.resultKey, text) }
            RemoteInput.addResultsToIntent(action.remoteInputs, intent, results)
            action.pendingIntent.send(context, 0, intent)
            null
        } catch (e: Exception) {
            e
        }
    }
}
