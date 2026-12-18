package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GuardUpdateRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != GuardUpdateRecovery.ACTION_RECOVERY) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                GuardUpdateRecovery.recover(context, "update_alarm")
            } catch (error: Exception) {
                Log.w(TAG, "Post-update recovery failed", error)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "GuardUpdateRecovery"
    }
}
