package com.example.guard

import android.content.Context
import android.util.Log
import com.example.GuardianApplication

object GuardAutoRestore {
    private const val TAG = "GuardAutoRestore"

    suspend fun restoreIfArmed(
        context: Context,
        source: String,
        settings: GuardSettings? = null,
    ): Boolean {
        val app = context.applicationContext as? GuardianApplication ?: return false
        val resolved = settings ?: app.guardPreferencesRepository.snapshot()
        if (!resolved.armed || !resolved.autoStart) return false
        GuardController.setArmed(true)
        GuardNotificationRecovery.recover(context, "auto_restore:$source")
        if (GuardController.value.protectionRunning) {
            GuardWatchdog.schedule(context)
            return true
        }

        val started = GuardServiceController.startProtection(context)
        if (started) {
            GuardWatchdog.schedule(context)
            GuardEventLogger.logAsync(
                context,
                GuardEventLogger.Types.BOOT_RESTART,
                "Protection auto-restored on $source",
            )
            GuardRemoteLogger.logInfo(
                context,
                "service",
                "Protection auto-restored",
                mapOf("source" to source),
            )
        } else {
            Log.w(TAG, "Unable to auto-restore protection from $source")
            GuardRemoteLogger.logWarn(
                context,
                "service",
                "Protection auto-restore failed",
                mapOf("source" to source),
            )
        }
        return started
    }
}
