package com.example.guard

import android.content.Context
import android.content.Intent
import android.location.Location
import android.util.Log
import com.example.GuardAlarmActivity

object GuardEmergencyLauncher {
    private const val TAG = "GuardLauncher"

    fun launch(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        location: Location?,
    ) {
        val intent = alarmIntent(context, source, sender, location)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Direct alarm launch blocked; full-screen notification remains primary", e)
        }
    }

    fun bringToFront(context: Context) {
        val intent = Intent(context, GuardAlarmActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to reassert alarm activity", e)
        }
    }

    fun alarmIntent(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        location: Location?,
    ): Intent {
        return Intent(context, GuardAlarmActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
            putExtra(GuardConstants.EXTRA_TRIGGER_SOURCE, source.name)
            putExtra(GuardConstants.EXTRA_SENDER, sender)
            if (location != null) {
                putExtra(GuardConstants.EXTRA_LATITUDE, location.latitude)
                putExtra(GuardConstants.EXTRA_LONGITUDE, location.longitude)
            }
        }
    }
}
