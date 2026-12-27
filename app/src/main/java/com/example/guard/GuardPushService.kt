package com.example.guard

import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.GuardianApiService
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class GuardPushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        GuardPushTokenRegistrar.registerWithToken(applicationContext, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        when (data["type"]) {
            "admin_notification" -> {
                val notificationId = data["notification_id"]
                val hidden = !notificationId.isNullOrBlank() &&
                    notificationId in AdminNotificationDeleteStore(applicationContext).hiddenIds()
                if (
                    !hidden &&
                    GuardRemoteConfig.current(applicationContext).adminMessagesEnabled
                ) {
                    GuardNotificationHelper.showAdminNotification(
                        context = applicationContext,
                        title = data["title"]
                            ?: message.notification?.title
                            ?: "Guardian AI",
                        body = data["body"]
                            ?: message.notification?.body
                            ?: "You have a new message from the Guardian AI team.",
                        notificationId = notificationId,
                        batchId = data["batch_id"],
                    )
                    acknowledgeNotification(notificationId)
                }
            }
            "admin_notification_revoked" -> {
                val notificationId = data["notification_id"].orEmpty()
                if (notificationId.isNotBlank()) {
                    GuardNotificationHelper.cancelAdminNotification(applicationContext, notificationId)
                    AdminNotificationDeleteStore(applicationContext).markDeleted(notificationId)
                    AdminInboxSeenStore(applicationContext).forget(listOf(notificationId))
                }
                GuardTelemetryWorker.enqueue(applicationContext)
            }
            "guard_command" -> GuardTelemetryWorker.enqueue(applicationContext)
            "app_update" -> {
                val title = data["title"].orEmpty().ifBlank { "Guardian AI update available" }
                val body = data["body"].orEmpty().ifBlank {
                    "Tap to open Guardian AI and install the update."
                }
                GuardNotificationHelper.showUpdateAvailable(
                    context = applicationContext,
                    title = title,
                    body = body,
                )
                scope.launch {
                    runCatching { GuardUpdateManager.check(applicationContext) }
                        .onFailure {
                            GuardRemoteLogger.logWarn(
                                applicationContext,
                                "update",
                                "FCM update check failed: ${it.javaClass.simpleName}",
                            )
                        }
                }
            }
            else -> {
                val title = message.notification?.title ?: data["title"]
                val body = message.notification?.body ?: data["body"]
                val notificationId = data["notification_id"]
                val hidden = !notificationId.isNullOrBlank() &&
                    notificationId in AdminNotificationDeleteStore(applicationContext).hiddenIds()
                if (
                    !hidden &&
                    GuardRemoteConfig.current(applicationContext).adminMessagesEnabled &&
                    (!title.isNullOrBlank() || !body.isNullOrBlank())
                ) {
                    GuardNotificationHelper.showAdminNotification(
                        context = applicationContext,
                        title = title ?: "Guardian AI",
                        body = body ?: "New message from Guardian AI.",
                        notificationId = notificationId,
                        batchId = data["batch_id"],
                    )
                    acknowledgeNotification(notificationId)
                }
            }
        }
    }

    private fun acknowledgeNotification(notificationId: String?) {
        if (notificationId.isNullOrBlank()) return
        scope.launch {
            runCatching {
                val prefs = UserPreferencesRepository(applicationContext).prefsFlow.first()
                if (prefs.accessToken.isBlank()) return@launch
                GuardianApiService.create(applicationContext).markNotificationRead(
                    "Bearer ${prefs.accessToken}",
                    notificationId,
                )
            }.onFailure {
                GuardRemoteLogger.logWarn(
                    applicationContext,
                    "push",
                    "Unable to acknowledge admin notification: ${it.javaClass.simpleName}",
                )
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
