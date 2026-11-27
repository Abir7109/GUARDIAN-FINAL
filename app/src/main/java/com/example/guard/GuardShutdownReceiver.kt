package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
                    GuardEventLogger.log(
                        context,
                        GuardEventLogger.Types.SHUTDOWN,
                        "Device shutting down while Guard was armed",
                        location = GuardLocationHelper.getLastKnownLocation(context),
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }
}
