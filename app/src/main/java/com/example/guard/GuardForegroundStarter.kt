package com.example.guard

import android.app.Notification
import android.app.Service
import android.util.Log
import androidx.core.app.ServiceCompat

object GuardForegroundStarter {
    private const val TAG = "GuardForeground"

    fun start(service: Service, id: Int, notification: Notification, types: List<Int>): Boolean =
        startWithType(service, id, notification, types) != null

    /**
     * Starts the service in the foreground and returns the type bitmask that
     * was accepted. `0` means the legacy (untyped) foreground start succeeded.
     */
    fun startWithType(
        service: Service,
        id: Int,
        notification: Notification,
        types: List<Int>,
    ): Int? {
        for (type in types.distinct()) {
            try {
                ServiceCompat.startForeground(service, id, notification, type)
                return type
            } catch (e: Exception) {
                Log.w(
                    TAG,
                    "Foreground type=$type failed for ${service.javaClass.simpleName}",
                    e,
                )
            }
        }
        return try {
            service.startForeground(id, notification)
            0
        } catch (e: Exception) {
            Log.e(TAG, "Foreground start failed for ${service.javaClass.simpleName}", e)
            null
        }
    }
}
