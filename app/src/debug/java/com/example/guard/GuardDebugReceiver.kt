package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.GuardAlarmActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GuardDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_SET_DRY_RUN -> {
                GuardTriggerManager.debugDryRun = intent.getBooleanExtra(EXTRA_ENABLED, false)
                Log.d(TAG, "debugDryRun=${GuardTriggerManager.debugDryRun}")
            }
            ACTION_SMS -> {
                val body = intent.getStringExtra(EXTRA_BODY).orEmpty()
                val sender = intent.getStringExtra(EXTRA_SENDER) ?: "debug"
                val pending = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        GuardTriggerManager.onSmsReceived(context, body, sender)
                    } finally {
                        pending.finish()
                    }
                }
            }
            ACTION_SHOW_ALARM -> {
                context.startActivity(
                    Intent(context, GuardAlarmActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(GuardAlarmActivity.EXTRA_PREVIEW, true),
                )
            }
        }
    }

    companion object {
        private const val TAG = "GuardDebug"
        const val ACTION_SET_DRY_RUN = "com.example.guard.DEBUG_SET_DRY_RUN"
        const val ACTION_SMS = "com.example.guard.DEBUG_SMS"
        const val ACTION_SHOW_ALARM = "com.example.guard.DEBUG_SHOW_ALARM"
        const val EXTRA_ENABLED = "enabled"
        const val EXTRA_BODY = "body"
        const val EXTRA_SENDER = "sender"
    }
}
