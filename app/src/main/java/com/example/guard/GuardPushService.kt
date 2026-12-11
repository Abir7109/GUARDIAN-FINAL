package com.example.guard

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class GuardPushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        GuardPushTokenRegistrar.registerWithToken(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        when (data["type"]) {
            "admin_notification" -> GuardNotificationHelper.showAdminNotification(
                context = applicationContext,
                title = data["title"]
                    ?: message.notification?.title
                    ?: "Guardian AI",
                body = data["body"]
                    ?: message.notification?.body
                    ?: "You have a new message from the Guardian AI team.",
                notificationId = data["notification_id"],
            )
            "guard_command" -> GuardTelemetryWorker.enqueue(applicationContext)
            else -> {
                val title = message.notification?.title ?: data["title"]
                val body = message.notification?.body ?: data["body"]
                if (!title.isNullOrBlank() || !body.isNullOrBlank()) {
                    GuardNotificationHelper.showAdminNotification(
                        context = applicationContext,
                        title = title ?: "Guardian AI",
                        body = body ?: "New message from Guardian AI.",
                        notificationId = data["notification_id"],
                    )
                }
            }
        }
    }
}
