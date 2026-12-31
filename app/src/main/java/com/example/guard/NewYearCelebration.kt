package com.example.guard

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar
import java.util.TimeZone

object NewYearCelebration {
    const val YEAR = 2027
    const val ACTION_NEW_YEAR = "com.example.guard.action.NEW_YEAR_CELEBRATION"

    private const val PREFS = "guard_new_year_celebration"
    private const val KEY_DISMISSED = "dismissed_2027"
    private const val REQUEST_CODE = 2027
    private const val WINDOW_MS = 24L * 60L * 60L * 1000L

    fun targetMillis(
        year: Int = YEAR,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val calendar = Calendar.getInstance(timeZone)
        calendar.clear()
        calendar.set(year, Calendar.JANUARY, 1, 0, 0, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    fun windowEndMillis(
        year: Int = YEAR,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long = targetMillis(year, timeZone) + WINDOW_MS

    fun isCelebrationWindow(
        nowMillis: Long = System.currentTimeMillis(),
        year: Int = YEAR,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Boolean {
        val start = targetMillis(year, timeZone)
        return nowMillis >= start && nowMillis < (start + WINDOW_MS)
    }

    fun isDismissed(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DISMISSED, false)

    fun markDismissed(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DISMISSED, true)
            .apply()
    }

    fun clearDismissed(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DISMISSED)
            .apply()
    }

    fun schedule(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        val appContext = context.applicationContext
        val target = targetMillis()
        if (target <= nowMillis) return
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = alarmPendingIntent(appContext)
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
            }
        } catch (_: SecurityException) {
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target, pendingIntent)
            }
        }
    }

    fun cancel(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { alarmManager.cancel(alarmPendingIntent(appContext)) }
    }

    private fun alarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, NewYearAlarmReceiver::class.java).apply {
            action = ACTION_NEW_YEAR
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
