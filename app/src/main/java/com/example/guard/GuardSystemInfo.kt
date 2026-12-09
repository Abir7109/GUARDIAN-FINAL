package com.example.guard

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class GuardDeviceInfo(
    val model: String,
    val batteryPercent: Int,
    val charging: Boolean,
    val network: String,
    val time: String,
)

object GuardSystemInfo {
    fun collect(context: Context): GuardDeviceInfo {
        val batteryIntent = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Exception) {
            null
        }
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val battery = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        return GuardDeviceInfo(
            model = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            batteryPercent = battery,
            charging = charging,
            network = networkLabel(context),
            time = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date()),
        )
    }

    private fun networkLabel(context: Context): String {
        return try {
            val telephony = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            val smsReady = try {
                val simReady = telephony?.simState == TelephonyManager.SIM_STATE_READY
                val smsCapable = if (Build.VERSION.SDK_INT >= 35) {
                    telephony?.isDeviceSmsCapable == true
                } else {
                    @Suppress("DEPRECATION")
                    telephony?.isSmsCapable == true
                }
                simReady && smsCapable
            } catch (_: Exception) {
                false
            }
            val operator = telephony?.networkOperatorName?.takeIf { it.isNotBlank() }
                ?: telephony?.simOperatorName?.takeIf { it.isNotBlank() }
            val simReady = telephony?.simState == TelephonyManager.SIM_STATE_READY
            val airplaneMode = runCatching {
                Settings.Global.getInt(
                    context.contentResolver,
                    Settings.Global.AIRPLANE_MODE_ON,
                    0,
                ) == 1
            }.getOrDefault(false)
            val sms = when {
                simReady && airplaneMode -> "SMS radio off (airplane mode)"
                smsReady -> "SMS${operator?.let { " ($it)" }.orEmpty()}"
                simReady -> "SIM ready (SMS unverified)"
                else -> "No SIM"
            }

            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
            val data = when {
                caps == null -> "data off"
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "data no internet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                else -> "network"
            }
            "$data; $sms"
        } catch (_: Exception) {
            "Unknown"
        }
    }
}
