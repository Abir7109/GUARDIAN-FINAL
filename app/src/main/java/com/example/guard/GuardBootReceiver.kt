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
                val runtime = GuardRuntimeStore(context)
                val now = System.currentTimeMillis()
                val alarmAge = now - runtime.lockdownStartedAtMillis
                val restoreAlarm = (runtime.isAlarmActive || runtime.isLockdownActive) &&
                    runtime.lockdownStartedAtMillis > 0L &&
                    alarmAge in 0..ALARM_RESTORE_WINDOW_MS
                if (!restoreAlarm) {
                    runtime.clearTransientAfterBoot()
                }

                val settings = app.guardPreferencesRepository.snapshot()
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
                    GuardController.setArmed(true)
                    val started = GuardServiceController.startProtection(context)
                    GuardEventLogger.log(
                        context,
                        GuardEventLogger.Types.BOOT_RESTART,
                        "Protection restarted after boot",
                    )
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
                if (restoreAlarm) {
                    val source = GuardTriggerSource.values()
                        .firstOrNull { it.name == runtime.activeSource }
                        ?: GuardTriggerSource.MANUAL
                    val sender = runtime.activeSender.ifBlank { null }
                    GuardController.setAlarmActive(true)
                    GuardController.setLockdownActive(true)
                    GuardNotificationHelper.showAlarmNotification(context, source, sender, null)
                    GuardServiceController.startSiren(context, source)
                    GuardEmergencyLauncher.bringToFront(context)
                    GuardEventLogger.log(
                        context,
                        GuardEventLogger.Types.BOOT_RESTART,
                        "Alarm restored after boot",
                    )
                }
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
        private const val ALARM_RESTORE_WINDOW_MS = 60 * 60 * 1000L
    }
}
