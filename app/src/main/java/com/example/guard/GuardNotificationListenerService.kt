package com.example.guard

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class GuardNotificationListenerService : NotificationListenerService() {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + GuardCoroutines.logHandler(TAG),
    )
    private val recentlyHandled = ConcurrentHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            handleNotificationPosted(sbn)
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring notification that could not be parsed", e)
        }
    }

    private fun handleNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        if (sbn.packageName !in GuardConstants.NOTIFICATION_TRIGGER_PACKAGES) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) {
            if (BuildConfig.DEBUG) {
                Log.d("GuardNotif", "Skipping group summary from ${sbn.packageName}")
            }
            return
        }
        val text = extractText(notification)
        if (text.isBlank()) return
        val sender = extractSender(notification)
        if (BuildConfig.DEBUG) {
            Log.d("GuardNotif", "Notification from ${sbn.packageName}: sender=${sender.takeLast(4)} text=$text")
        }

        val dedupKey = "${sbn.key}:${sbn.postTime}:${text.hashCode()}"
        val now = System.currentTimeMillis()
        prune(now)
        if (recentlyHandled.putIfAbsent(dedupKey, now) != null) return

        val replyAction = GuardNotificationReplier.extractReplyAction(notification)
        val context = GuardNotificationContext(
            packageName = sbn.packageName,
            sender = sender,
            replyAction = replyAction,
        )
        if (BuildConfig.DEBUG) {
            Log.d(
                "GuardNotif",
                "Actions=${notification.actions?.size ?: 0} replyAction=${replyAction != null}",
            )
        }
        GuardNotificationReplyStore.remember(context)
        scope.launch {
            val triggered = try {
                GuardTriggerManager.onNotificationKeyword(
                    context = this@GuardNotificationListenerService,
                    text = text,
                    sender = sender,
                    notificationContext = context,
                )
            } catch (_: Exception) {
                false
            }
            if (!triggered && GuardNotificationReplyStore.get() == context) {
                GuardNotificationReplyStore.clear()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun extractText(notification: Notification): String {
        val builder = StringBuilder()
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        if (style != null) {
            style.messages.takeLast(3).forEach { message ->
                message.text?.let { builder.append(it).append(' ') }
            }
        }
        val extras = notification.extras
        listOf(
            Notification.EXTRA_TITLE,
            Notification.EXTRA_TEXT,
            Notification.EXTRA_BIG_TEXT,
            Notification.EXTRA_SUB_TEXT,
            Notification.EXTRA_SUMMARY_TEXT,
            Notification.EXTRA_CONVERSATION_TITLE,
        ).forEach { key ->
            extras.getCharSequence(key)?.let { builder.append(it).append(' ') }
        }
        notification.tickerText?.let { builder.append(it).append(' ') }
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach {
            builder.append(it).append(' ')
        }
        return builder.toString().trim()
    }

    @Suppress("DEPRECATION")
    private fun extractSender(notification: Notification): String {
        val candidates = mutableListOf<String>()
        listOf(
            Notification.EXTRA_TITLE,
            Notification.EXTRA_TITLE_BIG,
            Notification.EXTRA_SUB_TEXT,
            Notification.EXTRA_CONVERSATION_TITLE,
        ).forEach { key ->
            notification.extras.getCharSequence(key)
                ?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let(candidates::add)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            addPeopleCandidates(notification, candidates)
        }
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        style?.messages?.lastOrNull()?.person?.let { person ->
            addPhoneCandidate(person.uri, candidates)
            person.name?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(candidates::add)
        }
        val phone = candidates.firstOrNull { GuardSmsSender.isValidPhone(normalizePhone(it)) }
        return phone?.let(::normalizePhone) ?: candidates.firstOrNull().orEmpty()
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @Suppress("DEPRECATION")
    private fun addPeopleCandidates(notification: Notification, candidates: MutableList<String>) {
        notification.extras.getParcelableArray(Notification.EXTRA_PEOPLE_LIST)?.forEach { raw ->
            if (raw is android.app.Person) {
                addPhoneCandidate(raw.uri, candidates)
                raw.name?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(candidates::add)
            }
        }
    }

    private fun addPhoneCandidate(uri: String?, candidates: MutableList<String>) {
        val value = uri?.trim().orEmpty()
        if (value.isEmpty()) return
        if (value.startsWith("tel:", ignoreCase = true)) {
            candidates.add(value.substringAfter(':'))
        } else if (GuardSmsSender.isValidPhone(normalizePhone(value))) {
            candidates.add(value)
        }
    }

    private fun normalizePhone(value: String): String = value.replace(Regex("[^+0-9]"), "")

    private fun prune(now: Long) {
        if (recentlyHandled.size < 50) return
        val cutoff = now - 30_000L
        recentlyHandled.entries.removeAll { it.value < cutoff }
    }

    companion object {
        private const val TAG = "GuardNotif"
    }
}
