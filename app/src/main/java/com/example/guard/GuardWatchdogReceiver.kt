package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GuardWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != GuardWatchdog.ACTION_WATCHDOG) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                GuardWatchdog.tick(context, "alarm")
            } catch (error: Exception) {
                Log.w(TAG, "Protection watchdog failed", error)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "GuardWatchdog"
    }
}
