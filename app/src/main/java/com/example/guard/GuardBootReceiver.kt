package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.GuardianApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GuardBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? GuardianApplication ?: return@launch
                GuardRuntimeStore(context).clearTransientAfterBoot()
                val settings = app.guardPreferencesRepository.snapshot()
                if (settings.armed && settings.autoStart) {
                    GuardController.setArmed(true)
                    GuardServiceController.startProtection(context)
                    GuardEventLogger.log(
                        context,
                        GuardEventLogger.Types.BOOT_RESTART,
                        "Protection restarted after boot",
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Guard boot restart failed", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "GuardBootReceiver"
    }
}
