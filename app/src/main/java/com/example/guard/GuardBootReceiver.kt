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
        runCatching { NewYearCelebration.schedule(context) }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? GuardianApplication ?: return@launch
                val runtime = GuardRuntimeStore(context)
                val restoreAlarm = runtime.isAlarmActive || runtime.isLockdownActive
                if (!restoreAlarm) {
                    runtime.clearTransientAfterBoot()
                }

                val settings = app.guardPreferencesRepository.snapshot()
                if (restoreAlarm) {
                    val source = GuardTriggerSource.values()
                        .firstOrNull { it.name == runtime.activeSource }
                        ?: GuardTriggerSource.MANUAL
                    val sender = runtime.activeSender.ifBlank { null }
                    val powerShieldBypassed =
                        action == Intent.ACTION_BOOT_COMPLETED ||
                            action == "android.intent.action.QUICKBOOT_POWERON"
                    runCatching {
                        GuardLockdownController.restoreAfterBoot(
                            context,
                            source,
                            sender,
                            powerShieldBypassed,
                        )
                    }.onFailure { error ->
                        Log.e(TAG, "Immediate alarm restore after boot failed", error)
                        GuardRemoteLogger.logError(
                            context,
                            "boot",
                            "Immediate alarm restore failed: ${error.javaClass.simpleName}: ${error.message}",
                        )
                    }
                }
                GuardRemoteLogger.logInfo(
                    context,
                    "boot",
                    "Boot/package-replace handling started",
                    mapOf(
                        "action" to action,
                        "armed" to settings.armed.toString(),
                        "auto_start" to settings.autoStart.toString(),
                        "restore_alarm" to restoreAlarm.toString(),
                    ),
                )
                if (settings.armed && settings.autoStart) {
                    val started = GuardAutoRestore.restoreIfArmed(context, "boot_receiver", settings)
                    GuardRemoteLogger.logInfo(
                        context,
                        "boot",
                        if (started) {
                            "Protection restarted after boot"
                        } else {
                            "Protection restart after boot did not start the service"
                        },
                    )
                }
                GuardNotificationRecovery.recover(context, "boot_receiver:$action")
                GuardUpdateRecovery.recover(context, "boot_receiver:$action")
            } catch (e: Exception) {
                Log.e(TAG, "Guard boot restart failed", e)
                GuardRemoteLogger.logError(
                    context,
                    "boot",
                    "Guard boot restart failed: ${e.javaClass.simpleName}: ${e.message}",
                )
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "GuardBootReceiver"
    }
}
