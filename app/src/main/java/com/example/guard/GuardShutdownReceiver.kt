package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.GuardianApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GuardShutdownReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? GuardianApplication ?: return@launch
                val settings = app.guardPreferencesRepository.snapshot()
                if (settings.armed) {
                    val location = if (GuardLocationConsent.isGranted(context)) {
                        GuardLocationHelper.getLastKnownLocation(context)
                    } else {
                        null
                    }
                    GuardEventLogger.log(
                        context,
                        GuardEventLogger.Types.SHUTDOWN,
                        "Device shutting down while Guard was armed",
                        location = location,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Guard shutdown logging failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "GuardShutdownReceiver"
    }
}
