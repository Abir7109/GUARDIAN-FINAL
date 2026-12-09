package com.example.guard

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.guard.service.GuardLocationSharingService
import com.example.guard.service.GuardProtectionService
import com.example.guard.service.GuardSirenService

object GuardServiceController {
    private const val TAG = "GuardServices"

    fun startProtection(context: Context): Boolean =
        startService(context, Intent(context, GuardProtectionService::class.java), "protection")

    fun dispatchSmsTrigger(context: Context, sender: String, body: String): Boolean {
        val intent = Intent(context, GuardProtectionService::class.java)
            .setAction(GuardConstants.ACTION_SMS_TRIGGER)
            .putExtra(GuardConstants.EXTRA_SENDER, sender)
            .putExtra(GuardConstants.EXTRA_SMS_BODY, body)
        return startService(context, intent, "SMS trigger")
    }

    fun requestIntruderCapture(context: Context, incidentId: String, sender: String): Boolean {
        if (!GuardController.value.protectionRunning) {
            Log.w(TAG, "Intruder capture skipped: protection service is not running")
            return false
        }
        val intent = Intent(context, GuardProtectionService::class.java)
            .setAction(GuardConstants.ACTION_CAPTURE_INTRUDER)
            .putExtra(GuardConstants.EXTRA_INCIDENT_ID, incidentId)
            .putExtra(GuardConstants.EXTRA_SENDER, sender)
        return startService(context, intent, "intruder capture")
    }

    fun stopProtection(context: Context) {
        try {
            context.stopService(Intent(context, GuardProtectionService::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "Unable to stop protection", e)
        } finally {
            GuardLocationAlertController.cancel(context)
        }
    }

    fun startSiren(context: Context, source: GuardTriggerSource, autoStopMs: Long = 0L): Boolean {
        val intent = Intent(context, GuardSirenService::class.java)
            .putExtra(GuardConstants.EXTRA_TRIGGER_SOURCE, source.name)
        if (autoStopMs > 0L) {
            intent.putExtra(GuardConstants.EXTRA_AUTO_STOP_MS, autoStopMs)
        }
        val started = startService(context, intent, "siren")
        if (started) {
            GuardController.setSirenActive(true)
        }
        return started
    }

    fun stopSiren(context: Context) {
        try {
            context.stopService(Intent(context, GuardSirenService::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "Unable to stop siren", e)
        } finally {
            GuardController.setSirenActive(false)
        }
    }

    fun startLocationSharing(context: Context, sender: String, skipInitialSms: Boolean = false) {
        if (!GuardLocationHelper.hasLocationPermission(context)) {
            Log.w(TAG, "Skipping location sharing because location permission is missing")
            GuardEventLogger.logAsync(
                context,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Location sharing skipped because location permission is missing",
            )
            return
        }
        val intent = Intent(context, GuardLocationSharingService::class.java)
            .putExtra(GuardConstants.EXTRA_SENDER, sender)
            .putExtra(GuardConstants.EXTRA_SKIP_INITIAL_SMS, skipInitialSms)
        startService(context, intent, "location sharing")
    }

    fun stopLocationSharing(context: Context) {
        try {
            context.stopService(Intent(context, GuardLocationSharingService::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "Unable to stop location sharing", e)
        }
    }

    fun stopEverything(context: Context) {
        stopSiren(context)
        stopLocationSharing(context)
        GuardNotificationHelper.cancelAlarmNotification(context)
        GuardController.resetAlarm()
    }

    private fun startService(context: Context, intent: Intent, name: String): Boolean {
        return try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start $name", e)
            false
        }
    }
}
