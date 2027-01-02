package com.aistudio.guardianai.admin.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aistudio.guardianai.admin.MainActivity
import com.aistudio.guardianai.admin.R

class AdminNotificationHelper(private val context: Context) {
    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val emergency = NotificationChannel(
            CHANNEL_EMERGENCY,
            context.getString(R.string.channel_emergency_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_emergency_description)
            enableVibration(true)
            enableLights(true)
        }
        val device = NotificationChannel(
            CHANNEL_DEVICE,
            context.getString(R.string.channel_device_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_device_description)
        }
        val users = NotificationChannel(
            CHANNEL_USERS,
            context.getString(R.string.channel_users_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.channel_users_description)
        }
        val general = NotificationChannel(
            CHANNEL_GENERAL,
            context.getString(R.string.channel_general_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.channel_general_description)
        }
        manager.createNotificationChannels(listOf(emergency, device, users, general))
    }

    fun notificationsEnabled(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun emergencyChannelHigh(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = manager.getNotificationChannel(CHANNEL_EMERGENCY) ?: return false
        return channel.importance >= NotificationManager.IMPORTANCE_HIGH
    }

    fun postAlertNotification(
        data: Map<String, String>,
        fallbackTitle: String?,
        fallbackBody: String?,
    ) {
        ensureChannels()
        val category = data["category"].orEmpty()
        val severity = data["severity"].orEmpty().lowercase()
        val alertId = data["alert_id"].orEmpty()
        val title = fallbackTitle?.takeIf { it.isNotBlank() } ?: titleFor(severity)
        val body = fallbackBody?.takeIf { it.isNotBlank() } ?: bodyFor(severity)
        val channelId = channelFor(category, severity)
        val critical = severity == "critical" || severity == "error"
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_admin_notification)
            .setColor(ContextCompat.getColor(context, R.color.butter_yellow))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (critical) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
            .setCategory(
                if (channelId == CHANNEL_EMERGENCY) {
                    NotificationCompat.CATEGORY_ALARM
                } else {
                    NotificationCompat.CATEGORY_STATUS
                },
            )
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(!critical)
            .setOngoing(critical)
            .setContentIntent(contentIntent(alertId))
        if (critical) {
            builder.setVibrate(longArrayOf(0, 250, 150, 250))
        }
        if (!notificationsEnabled()) return
        val notificationId = if (alertId.isNotBlank()) {
            alertId.hashCode()
        } else {
            (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    fun postTestNotification(): Boolean {
        ensureChannels()
        if (!notificationsEnabled()) return false
        val builder = NotificationCompat.Builder(context, CHANNEL_GENERAL)
            .setSmallIcon(R.drawable.ic_admin_notification)
            .setColor(ContextCompat.getColor(context, R.color.butter_yellow))
            .setContentTitle("Guardian Admin test notification")
            .setContentText("Notifications are working on this device.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(""))
        return runCatching {
            NotificationManagerCompat.from(context).notify(TEST_NOTIFICATION_ID, builder.build())
            true
        }.getOrDefault(false)
    }

    private fun contentIntent(alertId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_FROM_NOTIFICATION, true)
            if (alertId.isNotBlank()) {
                putExtra(MainActivity.EXTRA_ALERT_ID, alertId)
            }
        }
        return PendingIntent.getActivity(
            context,
            alertId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun channelFor(category: String, severity: String): String {
        if (severity == "critical" || severity == "error") return CHANNEL_EMERGENCY
        return when (category.lowercase()) {
            "lockdown", "guard", "gd", "sms" -> CHANNEL_EMERGENCY
            "device", "push", "sync" -> CHANNEL_DEVICE
            "user" -> CHANNEL_USERS
            else -> CHANNEL_GENERAL
        }
    }

    private fun titleFor(severity: String): String = when (severity) {
        "critical", "error" -> "Guardian Admin emergency alert"
        "warning" -> "Guardian Admin warning"
        else -> "Guardian Admin update"
    }

    private fun bodyFor(severity: String): String = when (severity) {
        "critical", "error" -> "A critical alert needs review. Unlock Guardian Admin Control for details."
        "warning" -> "A warning needs review. Unlock Guardian Admin Control for details."
        else -> "New Guardian Admin activity is available. Unlock to review."
    }

    companion object {
        const val CHANNEL_EMERGENCY = "admin_emergency"
        const val CHANNEL_DEVICE = "admin_device"
        const val CHANNEL_USERS = "admin_users"
        const val CHANNEL_GENERAL = "admin_general"
        private const val TEST_NOTIFICATION_ID = 8801
    }
}
