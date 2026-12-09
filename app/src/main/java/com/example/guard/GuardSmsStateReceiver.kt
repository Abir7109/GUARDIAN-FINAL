package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class GuardSmsStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action != "android.intent.action.SIM_STATE_CHANGED" &&
            action != "android.intent.action.SERVICE_STATE" &&
            action != Intent.ACTION_BOOT_COMPLETED
        ) {
            return
        }
        if (GuardSmsQueue(context).count() == 0) return
        GuardSmsRetryWorker.enqueue(context)
    }
}
