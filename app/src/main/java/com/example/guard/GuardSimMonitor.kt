package com.example.guard

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

object GuardSimMonitor {
    private const val PREFS = "guard_sim_runtime"
    private const val KEY_BASELINE_SET = "baseline_set"
    private const val KEY_PRESENT = "sim_present"
    private const val KEY_FINGERPRINT = "sim_fingerprint"

    data class Snapshot(
        val present: Boolean?,
        val fingerprint: String,
    )

    fun rememberBaseline(context: Context, force: Boolean = false) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!force && prefs.getBoolean(KEY_BASELINE_SET, false)) return
        val snapshot = snapshot(context)
        if (snapshot.present == null) return
        prefs.edit()
            .putBoolean(KEY_BASELINE_SET, true)
            .putBoolean(KEY_PRESENT, snapshot.present == true)
            .putString(KEY_FINGERPRINT, snapshot.fingerprint)
            .apply()
    }

    fun detectTamper(context: Context, settings: GuardSettings): Boolean {
        if (!settings.armed || !settings.sensorSim) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_BASELINE_SET, false)) {
            rememberBaseline(context)
            return false
        }
        val snapshot = snapshot(context)
        val present = snapshot.present ?: return false
        val wasPresent = prefs.getBoolean(KEY_PRESENT, true)
        val storedFingerprint = prefs.getString(KEY_FINGERPRINT, "") ?: ""
        val removed = wasPresent && !present
        val changed = present &&
            storedFingerprint.isNotBlank() &&
            snapshot.fingerprint.isNotBlank() &&
            !storedFingerprint.equals(snapshot.fingerprint, ignoreCase = true)
        prefs.edit()
            .putBoolean(KEY_PRESENT, present)
            .putString(KEY_FINGERPRINT, snapshot.fingerprint)
            .apply()
        return removed || changed
    }

    private fun snapshot(context: Context): Snapshot {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                ?: return Snapshot(null, "")
            val state = tm.simState
            val present = when (state) {
                TelephonyManager.SIM_STATE_ABSENT -> false
                TelephonyManager.SIM_STATE_UNKNOWN -> null
                else -> true
            }
            val serialAvailable = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE,
            ) == PackageManager.PERMISSION_GRANTED
            @Suppress("DEPRECATION")
            val serial = if (serialAvailable) tm.simSerialNumber?.takeIf { it.isNotBlank() } else null
            val fingerprint = serial ?: buildList {
                tm.simOperator?.takeIf { it.isNotBlank() }?.let(::add)
                tm.simCountryIso?.takeIf { it.isNotBlank() }?.let(::add)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tm.simCarrierId.takeIf { it != TelephonyManager.UNKNOWN_CARRIER_ID }
                        ?.let { add(it.toString()) }
                }
            }.joinToString("|")
            Snapshot(present, fingerprint)
        } catch (_: Exception) {
            Snapshot(null, "")
        }
    }
}
