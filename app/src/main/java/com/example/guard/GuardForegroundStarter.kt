package com.example.guard

import android.app.Notification
import android.app.Service
import android.util.Log
import androidx.core.app.ServiceCompat

object GuardForegroundStarter {
    private const val TAG = "GuardForeground"

    fun start(service: Service, id: Int, notification: Notification, types: List<Int>): Boolean {
        for (type in types.distinct()) {
            try {
                ServiceCompat.startForeground(service, id, notification, type)
                return true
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
            true
        } catch (e: Exception) {
            Log.e(TAG, "Foreground start failed for ${service.javaClass.simpleName}", e)
            false
        }
    }
}
