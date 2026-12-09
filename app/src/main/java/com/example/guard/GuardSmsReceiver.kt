package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GuardSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val body = try {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            val sender = messages.firstOrNull()?.originatingAddress
            val text = messages.joinToString(separator = "") { it.messageBody ?: "" }
            if (sender.isNullOrBlank() || text.isBlank()) null else text to sender
        } catch (_: Exception) {
            null
        }
        if (body == null) return

        if (GuardController.value.protectionRunning &&
            GuardServiceController.dispatchSmsTrigger(context, body.second, body.first)
        ) {
            return
        }

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                GuardTriggerManager.onSmsReceived(context, body.first, body.second)
            } catch (e: Exception) {
                Log.e(TAG, "SMS guard trigger fallback failed", e)
                GuardRemoteLogger.logError(
                    context,
                    "sms",
                    "SMS guard trigger fallback failed: ${e.javaClass.simpleName}: ${e.message}",
                )
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "GuardSmsReceiver"
    }
}
