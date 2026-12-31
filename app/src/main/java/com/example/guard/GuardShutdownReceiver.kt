package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.GuardianApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class GuardShutdownReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action.orEmpty().ifBlank { "shutdown" }
        val runtime = GuardRuntimeStore(context)
        val lockdownActive = runtime.isAlarmActive || runtime.isLockdownActive
        if (lockdownActive) {
            runCatching { runtime.markShutdownObserved(action) }
                .onFailure { Log.w(TAG, "Unable to persist shutdown bypass marker", it) }
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? GuardianApplication ?: return@launch
                if (lockdownActive) {
                    GuardEventLogger.log(
                        context,
                        GuardEventLogger.Types.POWER_SHIELD_BYPASSED,
                        "Shutdown broadcast ($action) observed during active lockdown; restore pending after boot",
                    )
                }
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
                    runCatching {
                        GuardTelemetryQueue(context).record(
                            eventType = "power_shutdown_observed",
                            severity = if (lockdownActive) "critical" else "warning",
                            source = "power",
                            note = "Device shutdown observed while Guard was armed",
                            incidentId = runtime.activeIncidentId,
                            latitude = location?.latitude,
                            longitude = location?.longitude,
                            metadata = mapOf(
                                "action" to action,
                                "lockdown_active" to lockdownActive.toString(),
                            ),
                        )
                        GuardTelemetryWorker.enqueue(context)
                    }.onFailure { Log.w(TAG, "Unable to queue shutdown telemetry", it) }
                    runCatching {
                        withTimeoutOrNull(SHUTDOWN_REPORT_TIMEOUT_MS) {
                            GuardShutdownAlertReporter.report(
                                context = context,
                                action = action,
                                lockdownActive = lockdownActive,
                                location = location,
                            )
                        }
                    }.onFailure { Log.w(TAG, "Unable to send fast shutdown alert", it) }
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
        private const val SHUTDOWN_REPORT_TIMEOUT_MS = 8_000L
    }
}
