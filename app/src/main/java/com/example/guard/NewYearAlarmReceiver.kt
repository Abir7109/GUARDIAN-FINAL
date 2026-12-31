package com.example.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.NewYearGiftActivity

class NewYearAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != NewYearCelebration.ACTION_NEW_YEAR) return
        if (!NewYearCelebration.isCelebrationWindow()) return
        GuardNotificationHelper.showNewYearNotification(context)
        if (Settings.canDrawOverlays(context)) {
            runCatching { context.startActivity(NewYearGiftActivity.intent(context)) }
        }
    }
}
