package com.example.guard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.BuildConfig

object GuardSmsSender {
    private const val TAG = "GuardSmsSender"

    fun isValidPhone(number: String): Boolean = number.matches(Regex("^\\+?[0-9]{7,15}$"))

    fun send(context: Context, phoneNumber: String, message: String): Boolean {
        if (!isValidPhone(phoneNumber)) return false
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
