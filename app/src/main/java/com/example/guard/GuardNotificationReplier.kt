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

    fun sendReply(context: Context, action: GuardReplyAction, text: String): Boolean {
        return try {
            val input = action.remoteInputs.firstOrNull() ?: return false
            val intent = Intent()
            val results = Bundle().apply { putCharSequence(input.resultKey, text) }
            RemoteInput.addResultsToIntent(action.remoteInputs, intent, results)
            action.pendingIntent.send(context, 0, intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to send notification reply", e)
            false
        }
    }
}
