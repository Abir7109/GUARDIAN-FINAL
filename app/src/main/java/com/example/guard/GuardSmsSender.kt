package com.example.guard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.BuildConfig

object GuardSmsSender {
    private const val TAG = "GuardSmsSender"

    fun isValidPhone(number: String): Boolean = number.matches(Regex("^\\+?[0-9]{7,15}$"))

    fun sameNumber(first: String, second: String): Boolean {
        val left = comparableDigits(first)
        val right = comparableDigits(second)
        return left.isNotBlank() && left == right
    }

    fun isOwnNumber(context: Context, phone: String): Boolean {
        if (!isValidPhone(phone)) return false
        val telephony = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val line1 = runCatching { telephony?.line1Number.orEmpty() }.getOrDefault("")
        if (sameNumber(line1, phone)) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            val subscriptions =
                context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val numbers = runCatching {
                subscriptions?.activeSubscriptionInfoList.orEmpty().mapNotNull { info ->
                    runCatching { info.number }.getOrNull()
                }
            }.getOrDefault(emptyList())
            if (numbers.any { sameNumber(it.orEmpty(), phone) }) return true
        }
        return false
    }

    private fun comparableDigits(number: String): String {
        val digits = number.filter(Char::isDigit)
        return if (digits.length > 10) digits.takeLast(10) else digits
    }

    fun send(context: Context, phoneNumber: String, message: String): Boolean {
        if (!isValidPhone(phoneNumber)) return false
        if (isOwnNumber(context, phoneNumber)) {
            Log.w(TAG, "Refusing to send SMS to this device's own number")
            return false
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "SEND_SMS permission missing")
            return false
        }
        return try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            val parts = smsManager.divideMessage(message)
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Sending SMS to ...${phoneNumber.takeLast(4)} parts=${parts.size}")
            }
            smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to send SMS", e)
            false
        }
    }
}
