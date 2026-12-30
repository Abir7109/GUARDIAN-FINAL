package com.example.guard

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.os.Build
import android.os.UserManager
import android.util.Log

object GuardUsbMonitor {
    const val ACTION_USB_STATE = "android.hardware.usb.action.USB_STATE"
    private const val TAG = "GuardUsbMonitor"
    private const val PREFS = "guard_usb_runtime"
    private const val KEY_SIGNALING_DISABLED = "signaling_disabled_by_guard"
    private const val KEY_FILE_TRANSFER_RESTRICTED = "file_transfer_restricted_by_guard"
    private val functionKeys = listOf(
        "mtp",
        "ptp",
        "rndis",
        "midi",
        "accessory",
        "audio_source",
        "adb",
        "ncm",
        "uvc",
        "usb_audio",
    )

    data class UsbState(
        val connected: Boolean,
        val configured: Boolean,
        val hostConnected: Boolean,
        val functions: List<String>,
        val deviceCount: Int,
        val batteryPlugged: Int?,
    ) {
        val plugged: Boolean
            get() = connected || hostConnected || deviceCount > 0

        val dataCapable: Boolean
            get() = configured || functions.isNotEmpty() || hostConnected || deviceCount > 0
    }

    enum class Action {
        IGNORE,
        BLOCKED,
        CONNECTED,
    }

    data class PolicyResult(
        val deviceOwner: Boolean,
        val signalingDisabled: Boolean,
        val fileTransferRestricted: Boolean,
    )

    fun parseState(
        intent: Intent?,
        deviceCount: Int = 0,
        batteryPlugged: Int? = null,
    ): UsbState {
        val extras = intent?.extras
        val connected = extras?.getBoolean("connected", false) == true ||
            extras?.getBoolean("USB_CONNECTED", false) == true
        val configured = extras?.getBoolean("configured", false) == true ||
            extras?.getBoolean("USB_CONFIGURED", false) == true
        val hostConnected = extras?.getBoolean("host_connected", false) == true ||
            extras?.getBoolean("USB_HOST_CONNECTED", false) == true
        val functions = functionKeys.filter { key ->
            extras?.getBoolean(key, false) == true ||
                extras?.getBoolean("USB_FUNCTION_${key.uppercase()}", false) == true
        }
        return UsbState(
            connected = connected,
            configured = configured,
            hostConnected = hostConnected,
            functions = functions,
            deviceCount = deviceCount,
            batteryPlugged = batteryPlugged,
        )
    }

    fun stateFromIntent(context: Context, intent: Intent?): UsbState {
        return parseState(
            intent = intent,
            deviceCount = usbDeviceCount(context),
            batteryPlugged = batteryPlugged(context),
        )
    }

    fun currentState(context: Context): UsbState {
        val sticky = runCatching {
            context.registerReceiver(null, IntentFilter(ACTION_USB_STATE))
        }.getOrNull()
        return stateFromIntent(context, sticky)
    }

    fun classify(state: UsbState, signalingBlocked: Boolean): Action {
        if (!state.plugged) return Action.IGNORE
        if (state.dataCapable) return Action.CONNECTED
        if (!signalingBlocked) return Action.IGNORE
        if (isExternalPowerOnly(state.batteryPlugged)) return Action.IGNORE
        return Action.BLOCKED
    }

    fun isSignalingBlocked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SIGNALING_DISABLED, false)

    fun applyArmedPolicy(context: Context): PolicyResult {
        val appContext = context.applicationContext
        if (!GuardDeviceAdmin.isDeviceOwner(appContext)) {
            return PolicyResult(
                deviceOwner = false,
                signalingDisabled = false,
                fileTransferRestricted = false,
            )
        }
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return PolicyResult(true, false, false)
        val admin = GuardDeviceAdmin.component(appContext)
        val prefs = prefs(appContext)
        var signalingDisabled = prefs.getBoolean(KEY_SIGNALING_DISABLED, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                dpm.setUsbDataSignalingEnabled(false)
                signalingDisabled = true
                prefs.edit().putBoolean(KEY_SIGNALING_DISABLED, true).apply()
            }.onFailure {
                Log.w(TAG, "Unable to disable USB data signaling while armed", it)
            }
        }
        var restricted = prefs.getBoolean(KEY_FILE_TRANSFER_RESTRICTED, false)
        if (!signalingDisabled && !restricted) {
            runCatching {
                dpm.addUserRestriction(admin, UserManager.DISALLOW_USB_FILE_TRANSFER)
                restricted = true
                prefs.edit().putBoolean(KEY_FILE_TRANSFER_RESTRICTED, true).apply()
            }.onFailure {
                Log.w(TAG, "Unable to restrict USB file transfer while armed", it)
            }
        }
        return PolicyResult(
            deviceOwner = true,
            signalingDisabled = signalingDisabled,
            fileTransferRestricted = restricted,
        )
    }

    fun restorePolicy(context: Context) {
        val appContext = context.applicationContext
        val prefs = prefs(appContext)
        val signalingDisabled = prefs.getBoolean(KEY_SIGNALING_DISABLED, false)
        val fileTransferRestricted = prefs.getBoolean(KEY_FILE_TRANSFER_RESTRICTED, false)
        if (!signalingDisabled && !fileTransferRestricted) return
        if (!GuardDeviceAdmin.isDeviceOwner(appContext)) {
            prefs.edit().clear().apply()
            return
        }
        val dpm = appContext.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return
        val admin = GuardDeviceAdmin.component(appContext)
        if (signalingDisabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    dpm.setUsbDataSignalingEnabled(true)
                    prefs.edit().putBoolean(KEY_SIGNALING_DISABLED, false).apply()
                }.onFailure {
                    Log.w(TAG, "Unable to restore USB data signaling", it)
                }
            } else {
                prefs.edit().putBoolean(KEY_SIGNALING_DISABLED, false).apply()
            }
        }
        if (fileTransferRestricted) {
            runCatching {
                dpm.clearUserRestriction(admin, UserManager.DISALLOW_USB_FILE_TRANSFER)
                prefs.edit().putBoolean(KEY_FILE_TRANSFER_RESTRICTED, false).apply()
            }.onFailure {
                Log.w(TAG, "Unable to clear USB file transfer restriction", it)
            }
        }
    }

    private fun isExternalPowerOnly(plugged: Int?): Boolean {
        if (plugged == null) return false
        if (plugged == BatteryManager.BATTERY_PLUGGED_AC ||
            plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS
        ) {
            return true
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            plugged == BatteryManager.BATTERY_PLUGGED_DOCK
    }

    private fun usbDeviceCount(context: Context): Int = runCatching {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
        usbManager?.deviceList?.size ?: 0
    }.getOrDefault(0)

    private fun batteryPlugged(context: Context): Int? = runCatching {
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)?.takeIf { it != 0 }
    }.getOrNull()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
