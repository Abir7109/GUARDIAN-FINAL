package com.example.guard

import android.Manifest
import android.app.NotificationManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

data class GuardPermissionState(
    val smsReceive: Boolean = false,
    val smsSend: Boolean = false,
    val readPhoneState: Boolean = false,
    val fineLocation: Boolean = false,
    val camera: Boolean = false,
    val deviceLocationEnabled: Boolean = false,
    val backgroundLocation: Boolean = false,
    val notificationsPermissionGranted: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val notifications: Boolean = false,
    val fullScreenIntent: Boolean = false,
    val overlay: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false,
    val notificationListener: Boolean = false,
    val accessibility: Boolean = false,
    val deviceAdmin: Boolean = false,
    val secureLock: Boolean = false,
) {
    val coreReady: Boolean
        get() = smsReceive && smsSend && readPhoneState && fineLocation && notifications

    /**
     * At least one of the two channels that can observe chat notifications.
     * The notification listener is preferred; accessibility is the fallback.
     */
    val messagingTriggerReady: Boolean
        get() = notificationListener || accessibility

    val accessibilityLockFallback: Boolean
        get() = accessibility && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

    val lockdownReady: Boolean
        get() = secureLock && accessibility
}

object GuardPermissions {
    fun snapshot(context: Context): GuardPermissionState {
        return GuardPermissionState(
            smsReceive = hasPermission(context, Manifest.permission.RECEIVE_SMS),
            smsSend = hasPermission(context, Manifest.permission.SEND_SMS),
            readPhoneState = hasPermission(context, Manifest.permission.READ_PHONE_STATE),
            fineLocation = hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION),
            camera = hasPermission(context, Manifest.permission.CAMERA),
            deviceLocationEnabled = GuardLocationHelper.isLocationEnabled(context),
            backgroundLocation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                hasPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
            } else {
                true
            },
            notificationsPermissionGranted = hasNotificationPermission(context),
            notificationsEnabled = areNotificationsEnabled(context),
            notifications = areNotificationsEnabled(context),
            fullScreenIntent = canUseFullScreenIntent(context),
            overlay = Settings.canDrawOverlays(context),
            batteryOptimizationIgnored = isBatteryOptimizationIgnored(context),
            notificationListener = isNotificationListenerEnabled(context),
            accessibility = isAccessibilityServiceEnabled(context),
            deviceAdmin = isDeviceAdminActive(context),
            secureLock = GuardDeviceAdmin.hasSecureLock(context),
        )
    }

    fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
    }

    fun areNotificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        val component = ComponentName(context, GuardNotificationListenerService::class.java)
        return enabled.contains(component.flattenToString()) ||
            enabled.contains(component.flattenToShortString()) ||
            (enabled.contains(context.packageName) && enabled.contains("GuardNotificationListenerService"))
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val component = ComponentName(context, GuardAccessibilityService::class.java)
        return enabled.contains(component.flattenToString()) ||
            enabled.contains(component.flattenToShortString()) ||
            (enabled.contains(context.packageName) && enabled.contains("GuardAccessibilityService"))
    }

    fun isDeviceAdminActive(context: Context): Boolean = GuardDeviceAdmin.isActive(context)

    fun isBatteryOptimizationIgnored(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
            nm.canUseFullScreenIntent()
        } catch (_: Exception) {
            false
        }
    }

    fun locationSettingsIntent(): Intent =
        Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)

    fun deviceSecuritySettingsIntent(): Intent =
        Intent(Settings.ACTION_SECURITY_SETTINGS)

    fun applicationDetailsSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )

    fun appNotificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun notificationListenerSettingsIntent(context: Context): Intent {
        val component = ComponentName(context, GuardNotificationListenerService::class.java)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    component.flattenToString(),
                )
        } else {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
    }

    fun notificationListenerListSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun accessibilitySettingsIntent(context: Context): Intent {
        val component = ComponentName(context, GuardAccessibilityService::class.java)
        return Intent(ACCESSIBILITY_DETAILS_ACTION)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, component)
    }

    fun accessibilityListSettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    private const val ACCESSIBILITY_DETAILS_ACTION = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"

    fun overlaySettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

    fun batteryOptimizationSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )

    fun fullScreenIntentSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))

    fun deviceAdminIntent(context: Context): Intent {
        val component = ComponentName(context, GuardDeviceAdminReceiver::class.java)
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Guardian uses device administration only to make accidental or unauthorized removal harder during an active theft response.",
            )
        }
    }
}
