package com.example.guard

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class GuardDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        GuardEventLogger.logAsync(context, GuardEventLogger.Types.DEVICE_ADMIN, "Device admin enabled")
    }

    override fun onDisabled(context: Context, intent: Intent) {
        GuardEventLogger.logAsync(context, GuardEventLogger.Types.DEVICE_ADMIN, "Device admin disabled")
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Disabling device administration weakens Guardian protection while the device is armed."
    }
}
