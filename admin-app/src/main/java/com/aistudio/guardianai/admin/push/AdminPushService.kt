package com.aistudio.guardianai.admin.push

import com.aistudio.guardianai.admin.AdminApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class AdminPushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        (application as? AdminApplication)?.container?.onFcmTokenChanged(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val container = (application as? AdminApplication)?.container ?: return
        container.notificationHelper.ensureChannels()
        container.notificationHelper.postAlertNotification(
            data = message.data,
            fallbackTitle = message.notification?.title,
            fallbackBody = message.notification?.body,
        )
    }
}
