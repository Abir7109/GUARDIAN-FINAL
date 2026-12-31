package com.example.guard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.GuardAlarmActivity
import com.example.MainActivity
import com.example.NewYearGiftActivity
import com.example.R

object GuardNotificationHelper {
    private const val ADMIN_DEDUPE_PREFS = "guard_admin_notification_dedupe"
    private const val KEY_SHOWN_IDS = "shown_ids"
    private const val MAX_SHOWN_IDS = 100

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val protection = NotificationChannel(
            GuardConstants.CHANNEL_PROTECTION,
            "Guard protection",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Ongoing status while Guardian is protecting this device"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val siren = NotificationChannel(
            GuardConstants.CHANNEL_SIREN,
            "Guard siren",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Ongoing siren status"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        val location = NotificationChannel(
            GuardConstants.CHANNEL_LOCATION,
            "Guard location sharing",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Ongoing location sharing status"
            setShowBadge(false)
        }

        val locationAlert = NotificationChannel(
            GuardConstants.CHANNEL_LOCATION_ALERT,
            "Guard location warning",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Warns when device location is disabled while Guard is armed"
            enableVibration(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val triggerAlert = NotificationChannel(
            GuardConstants.CHANNEL_TRIGGER_ALERT,
            "Guard trigger access warning",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Warns when Guard cannot read chat notifications"
            enableVibration(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val alarm = NotificationChannel(
            GuardConstants.CHANNEL_ALARM,
            "Guard alarm",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Full-screen alarm when unauthorized use is detected"
            enableVibration(true)
            setSound(null, null)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val admin = NotificationChannel(
            GuardConstants.CHANNEL_ADMIN,
            "Guardian messages",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Security notices and instructions from the Guardian AI team"
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val update = NotificationChannel(
            GuardConstants.CHANNEL_UPDATE,
            "App updates",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Required or recommended Guardian AI app updates"
            enableVibration(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        val celebration = NotificationChannel(
            GuardConstants.CHANNEL_CELEBRATION,
            "Guardian celebrations",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Festive moments and New Year surprises from Guardian AI"
            enableVibration(true)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
        }

        nm.createNotificationChannels(
            listOf(
                protection,
                siren,
                location,
                locationAlert,
                triggerAlert,
                alarm,
                admin,
                update,
                celebration,
            ),
        )
    }

    @JvmStatic
    fun adminNotificationId(notificationId: String): Int {
        return GuardConstants.NOTIFICATION_ID_ADMIN_BASE + notificationId.hashCode().and(0x0FFF)
    }

    fun showAdminNotification(
        context: Context,
        title: String,
        body: String,
        notificationId: String?,
        batchId: String? = null,
    ): Boolean {
        val dedupeKey = notificationId?.trim().orEmpty()
        if (dedupeKey.isNotEmpty() && wasAdminNotificationShown(context, dedupeKey)) {
            return false
        }
        val openGuard = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(GuardConstants.EXTRA_OPEN_ADMIN_INBOX, true)
            .putExtra(GuardConstants.EXTRA_ADMIN_NOTIFICATION_ID, dedupeKey)
            .putExtra(GuardConstants.EXTRA_ADMIN_BATCH_ID, batchId?.trim().orEmpty())
        val id = if (dedupeKey.isNotBlank()) {
            adminNotificationId(dedupeKey)
        } else {
            GuardConstants.NOTIFICATION_ID_ADMIN_BASE + (System.currentTimeMillis().and(0x0FF).toInt())
        }
        val pending = PendingIntent.getActivity(
            context,
            id,
            openGuard,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cleanBatch = batchId?.trim().orEmpty()
        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_ADMIN)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .apply {
                if (cleanBatch.isNotBlank()) {
                    setGroup("guard_admin_batch_$cleanBatch")
                    setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                }
            }
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            if (dedupeKey.isNotEmpty()) rememberAdminNotificationShown(context, dedupeKey)
            true
        } catch (e: SecurityException) {
            Log.w("GuardNotification", "Unable to post admin notification", e)
            false
        }
    }

    fun cancelAdminNotification(context: Context, notificationId: String) {
        val clean = notificationId.trim()
        if (clean.isEmpty()) return
        runCatching {
            NotificationManagerCompat.from(context).cancel(adminNotificationId(clean))
        }
        forgetAdminNotificationShown(context, clean)
    }

    fun reconcileAdminNotifications(context: Context, activeIds: Set<String>) {
        val shown = readShownAdminIds(context)
        if (shown.isEmpty()) return
        shown.filter { it !in activeIds }.forEach { stale ->
            runCatching {
                NotificationManagerCompat.from(context).cancel(adminNotificationId(stale))
            }
        }
        writeShownAdminIds(context, shown.filter { it in activeIds }.takeLast(MAX_SHOWN_IDS))
    }

    @Synchronized
    private fun forgetAdminNotificationShown(context: Context, notificationId: String) {
        writeShownAdminIds(context, readShownAdminIds(context).filter { it != notificationId })
    }

    @Synchronized
    private fun writeShownAdminIds(context: Context, ids: List<String>) {
        context.applicationContext
            .getSharedPreferences(ADMIN_DEDUPE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SHOWN_IDS, ids.joinToString("\n"))
            .apply()
    }

    @Synchronized
    fun wasAdminNotificationShown(context: Context, notificationId: String): Boolean {
        return readShownAdminIds(context).contains(notificationId)
    }

    @Synchronized
    private fun rememberAdminNotificationShown(context: Context, notificationId: String) {
        val ids = readShownAdminIds(context)
            .filter { it != notificationId }
            .plus(notificationId)
            .takeLast(MAX_SHOWN_IDS)
        context.applicationContext
            .getSharedPreferences(ADMIN_DEDUPE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SHOWN_IDS, ids.joinToString("\n"))
            .apply()
    }

    private fun readShownAdminIds(context: Context): List<String> {
        return context.applicationContext
            .getSharedPreferences(ADMIN_DEDUPE_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SHOWN_IDS, "")
            .orEmpty()
            .split('\n')
            .filter { it.isNotBlank() }
    }

    fun showBlockedNotification(context: Context, detail: String) {
        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_ADMIN)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle("Guardian AI account blocked")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(GuardConstants.NOTIFICATION_ID_BLOCKED, notification)
        } catch (e: SecurityException) {
            Log.w("GuardNotification", "Unable to post blocked notification", e)
        }
    }

    fun clearBlockedNotification(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(GuardConstants.NOTIFICATION_ID_BLOCKED)
        }
    }

    fun showUpdateAvailable(
        context: Context,
        title: String,
        body: String,
    ) {
        val openGuard = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_UPDATE,
            openGuard,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_UPDATE)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(GuardConstants.NOTIFICATION_ID_UPDATE, notification)
        } catch (e: SecurityException) {
            Log.w("GuardNotification", "Unable to post update-available notification", e)
        }
    }

    fun showUpdateReady(
        context: Context,
        versionName: String,
        installUri: android.net.Uri,
    ) {
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(installUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val pending = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_UPDATE,
            install,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_UPDATE)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle("Guardian AI $versionName ready to install")
            .setContentText("Tap to install the downloaded update.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(GuardConstants.NOTIFICATION_ID_UPDATE, notification)
        } catch (e: SecurityException) {
            Log.w("GuardNotification", "Unable to post update notification", e)
        }
    }

    fun showLocationWarning(context: Context, permissionMissing: Boolean): Boolean {
        val openGuard = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val openGuardPending = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_LOCATION_ALERT,
            openGuard,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val settingsIntent = if (permissionMissing) {
            GuardPermissions.applicationDetailsSettingsIntent(context)
        } else {
            GuardPermissions.locationSettingsIntent()
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val settingsPending = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_LOCATION_ALERT + 1,
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (permissionMissing) {
            "Location permission is off"
        } else {
            "Device location is off"
        }
        val detail = if (permissionMissing) {
            "Guard is armed but cannot access this device's location. Allow location access so an emergency can share where the device is."
        } else {
            "Guard is armed but device location is disabled. Turn location back on so an emergency can share where the device is."
        }
        val actionLabel = if (permissionMissing) "Allow location" else "Turn on location"

        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_LOCATION_ALERT)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openGuardPending)
            .addAction(0, actionLabel, settingsPending)
            .build()

        return try {
            NotificationManagerCompat.from(context)
                .notify(GuardConstants.NOTIFICATION_ID_LOCATION_ALERT, notification)
            true
        } catch (e: Exception) {
            Log.w("GuardNotification", "Unable to post location warning", e)
            false
        }
    }

    fun cancelLocationWarning(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(GuardConstants.NOTIFICATION_ID_LOCATION_ALERT)
        } catch (e: Exception) {
            Log.w("GuardNotification", "Unable to cancel location warning", e)
        }
    }

    fun showTriggerWarning(context: Context): Boolean {
        val openGuard = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val openGuardPending = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_TRIGGER_ALERT,
            openGuard,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val settingsIntent = GuardPermissions.notificationListenerSettingsIntent(context)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val settingsPending = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_TRIGGER_ALERT + 1,
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val detail = "Guard is armed but cannot read WhatsApp or Telegram messages, " +
            "so the keyword will not trigger the alarm. Enable Message notifications or the accessibility fallback."
        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_TRIGGER_ALERT)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle("Chat keyword access is off")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openGuardPending)
            .addAction(0, "Fix access", settingsPending)
            .build()
        return try {
            NotificationManagerCompat.from(context)
                .notify(GuardConstants.NOTIFICATION_ID_TRIGGER_ALERT, notification)
            true
        } catch (e: Exception) {
            Log.w("GuardNotification", "Unable to post trigger access warning", e)
            false
        }
    }

    fun cancelTriggerWarning(context: Context) {
        try {
            NotificationManagerCompat.from(context)
                .cancel(GuardConstants.NOTIFICATION_ID_TRIGGER_ALERT)
        } catch (e: Exception) {
            Log.w("GuardNotification", "Unable to cancel trigger access warning", e)
        }
    }

    fun showPowerShieldWarning(context: Context): Boolean {
        val openGuard = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val openGuardPending = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_POWER_SHIELD_ALERT,
            openGuard,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val settingsIntent = GuardPermissions.accessibilitySettingsIntent(context)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val settingsPending = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_POWER_SHIELD_ALERT + 1,
            settingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val detail = "Guard is armed but accessibility is off, so the power button and power menu " +
            "cannot be blocked. Enable Guardian accessibility to restore power-off protection."
        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_TRIGGER_ALERT)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle("Power-off protection is off")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openGuardPending)
            .addAction(0, "Enable protection", settingsPending)
            .build()
        return try {
            NotificationManagerCompat.from(context)
                .notify(GuardConstants.NOTIFICATION_ID_POWER_SHIELD_ALERT, notification)
            true
        } catch (e: Exception) {
            Log.w("GuardNotification", "Unable to post power shield warning", e)
            false
        }
    }

    fun cancelPowerShieldWarning(context: Context) {
        try {
            NotificationManagerCompat.from(context)
                .cancel(GuardConstants.NOTIFICATION_ID_POWER_SHIELD_ALERT)
        } catch (e: Exception) {
            Log.w("GuardNotification", "Unable to cancel power shield warning", e)
        }
    }

    fun showAlarmNotification(
        context: Context,
        source: GuardTriggerSource,
        sender: String?,
        location: Location?,
    ) {
        val intent = Intent(context, GuardAlarmActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
            putExtra(GuardConstants.EXTRA_TRIGGER_SOURCE, source.name)
            putExtra(GuardConstants.EXTRA_SENDER, sender)
            if (location != null) {
                putExtra(GuardConstants.EXTRA_LATITUDE, location.latitude)
                putExtra(GuardConstants.EXTRA_LONGITUDE, location.longitude)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val detail = buildString {
            append("Possible unauthorized use detected")
            if (sender != null) append(" from $sender")
            append(".")
        }

        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle("Guardian alarm: ${source.name.lowercase()}")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(pendingIntent, true)
            .setContentIntent(pendingIntent)
            .addAction(0, "Open Guard", pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(GuardConstants.NOTIFICATION_ID_ALARM, notification)
        } catch (e: SecurityException) {
            Log.w("GuardNotification", "Unable to post alarm notification", e)
        }
    }

    fun cancelAlarmNotification(context: Context) {
        try {
            NotificationManagerCompat.from(context).cancel(GuardConstants.NOTIFICATION_ID_ALARM)
        } catch (_: SecurityException) {
        }
    }

    fun showNewYearNotification(context: Context) {
        createChannels(context)
        val pendingIntent = PendingIntent.getActivity(
            context,
            GuardConstants.NOTIFICATION_ID_CELEBRATION,
            NewYearGiftActivity.intent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = "Happy New Year 2027 from Guardian AI"
        val body = "A little gift is waiting for you. Tap to unwrap your New Year surprise."
        val notification = NotificationCompat.Builder(context, GuardConstants.CHANNEL_CELEBRATION)
            .setSmallIcon(R.drawable.ic_guard_shield)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setTimeoutAfter(12L * 60L * 60L * 1000L)
            .setFullScreenIntent(pendingIntent, true)
            .setContentIntent(pendingIntent)
            .addAction(0, "Unwrap gift", pendingIntent)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(GuardConstants.NOTIFICATION_ID_CELEBRATION, notification)
        } catch (e: SecurityException) {
            Log.w("GuardNotification", "Unable to post New Year notification", e)
        }
    }

    fun cancelNewYearNotification(context: Context) {
        try {
            NotificationManagerCompat.from(context)
                .cancel(GuardConstants.NOTIFICATION_ID_CELEBRATION)
        } catch (_: SecurityException) {
        }
    }
}
