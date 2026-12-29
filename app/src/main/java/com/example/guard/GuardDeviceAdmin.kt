package com.example.guard

import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log

object GuardDeviceAdmin {
    private const val TAG = "GuardDeviceAdmin"

    fun component(context: Context): ComponentName =
        ComponentName(context, GuardDeviceAdminReceiver::class.java)

    fun isActive(context: Context): Boolean {
        val admin = component(context)
        return try {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
                ?: return false
            if (dpm.isAdminActive(admin)) return true
            @Suppress("DEPRECATION")
            val activeAdmins = dpm.activeAdmins
            val listed = activeAdmins?.contains(admin) == true
            if (listed) {
                Log.w(TAG, "isAdminActive=false but admin is listed as active; using compatibility fallback")
            }
            listed
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read device admin state", e)
            false
        }
    }

    fun isDeviceOwner(context: Context): Boolean {
        return try {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
                ?: return false
            dpm.isDeviceOwnerApp(context.packageName)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read device owner state", e)
            false
        }
    }

    fun prepareLockTaskIfOwner(context: Context): Boolean {
        if (!isDeviceOwner(context)) return false
        return try {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
                ?: return false
            val admin = component(context)
            dpm.setLockTaskPackages(admin, arrayOf(context.packageName))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_NONE)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to configure device-owner lock task", e)
            false
        }
    }

    fun hasSecureLock(context: Context): Boolean {
        return try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                km.isDeviceSecure
            } else {
                @Suppress("DEPRECATION")
                km.isKeyguardSecure
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to read secure lock state", e)
            false
        }
    }

    fun lockNow(context: Context): Boolean {
        if (!hasSecureLock(context) || !isActive(context)) return false
        return try {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
                ?: return false
            dpm.lockNow()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to lock device", e)
            false
        }
    }
}
