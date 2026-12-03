package com.example.guard

import android.content.Context
import android.util.Log

object GuardLocationAlertController {
    private const val TAG = "GuardLocationAlert"
    private const val PREFS = "guard_location_alert_state"
    private const val KEY_LAST_POSTED_AT = "last_posted_at"
    private const val KEY_LAST_ISSUE = "last_issue"
    private const val REPOST_INTERVAL_MS = 15 * 60 * 1000L

    enum class Issue(val label: String) {
        NONE("none"),
        PERMISSION_MISSING("permission_missing"),
        LOCATION_OFF("location_off"),
    }

    @Synchronized
    fun evaluate(context: Context, armed: Boolean): Issue {
        val appContext = context.applicationContext
        if (!armed) {
            cancel(appContext)
            return Issue.NONE
        }

        val issue = when {
            !GuardLocationHelper.hasLocationPermission(appContext) -> Issue.PERMISSION_MISSING
            !GuardLocationHelper.isLocationEnabled(appContext) -> Issue.LOCATION_OFF
            else -> Issue.NONE
        }

        if (issue == Issue.NONE) {
            cancel(appContext)
            return Issue.NONE
        }

        notifyIfNeeded(appContext, issue)
        return issue
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        GuardNotificationHelper.cancelLocationWarning(appContext)
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.all.isNotEmpty()) {
            prefs.edit().clear().apply()
        }
    }

    private fun notifyIfNeeded(context: Context, issue: Issue) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastPostedAt = prefs.getLong(KEY_LAST_POSTED_AT, 0L)
        val lastIssue = prefs.getString(KEY_LAST_ISSUE, null)
        val shouldPost = lastIssue != issue.label || now - lastPostedAt >= REPOST_INTERVAL_MS
        if (!shouldPost) return

        val posted = GuardNotificationHelper.showLocationWarning(
            context,
            permissionMissing = issue == Issue.PERMISSION_MISSING,
        )
        if (!posted) {
            Log.w(TAG, "Location warning could not be posted for ${issue.label}")
            return
        }

        prefs.edit()
            .putLong(KEY_LAST_POSTED_AT, now)
            .putString(KEY_LAST_ISSUE, issue.label)
            .apply()
        GuardEventLogger.logAsync(
            context,
            GuardEventLogger.Types.LOCATION_DISABLED,
            "Guard armed while location protection was unavailable (${issue.label})",
        )
    }
}
