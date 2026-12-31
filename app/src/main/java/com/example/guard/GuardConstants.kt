package com.example.guard

import com.example.BuildConfig

object GuardConstants {
    const val ACTION_STOP_SIREN = "com.example.guard.action.STOP_SIREN"
    const val ACTION_ALARM_STOPPED = "com.example.guard.action.ALARM_STOPPED"
    const val ACTION_LOCKDOWN_RELEASED = "com.example.guard.action.LOCKDOWN_RELEASED"
    const val ACTION_SMS_TRIGGER = "com.example.guard.action.SMS_TRIGGER"
    const val ACTION_SMS_SENT = "com.example.guard.action.SMS_SENT"
    const val ACTION_CAPTURE_INTRUDER = "com.example.guard.action.CAPTURE_INTRUDER"

    const val CHANNEL_PROTECTION = "guard_protection_status"
    const val CHANNEL_SIREN = "guard_siren"
    const val CHANNEL_LOCATION = "guard_location"
    const val CHANNEL_LOCATION_ALERT = "guard_location_alert"
    const val CHANNEL_TRIGGER_ALERT = "guard_trigger_alert"
    const val CHANNEL_ALARM = "guard_alarm"
    const val CHANNEL_ADMIN = "guard_admin"
    const val CHANNEL_UPDATE = "guard_update"
    const val CHANNEL_CELEBRATION = "guard_celebration"

    const val NOTIFICATION_ID_PROTECTION = 7101
    const val NOTIFICATION_ID_SIREN = 7102
    const val NOTIFICATION_ID_LOCATION = 7103
    const val NOTIFICATION_ID_ALARM = 7104
    const val NOTIFICATION_ID_LOCATION_ALERT = 7105
    const val NOTIFICATION_ID_TRIGGER_ALERT = 7106
    const val NOTIFICATION_ID_POWER_SHIELD_ALERT = 7107
    const val NOTIFICATION_ID_ADMIN_BASE = 7200
    const val NOTIFICATION_ID_BLOCKED = 7201
    const val NOTIFICATION_ID_UPDATE = 7202
    const val NOTIFICATION_ID_CELEBRATION = 7203

    const val TRIGGER_COOLDOWN_MS = 60_000L
    const val ROUTINE_LOCATION_INTERVAL_MS = 180_000L
    const val LOCATION_SHARING_INTERVAL_MS = 15_000L
    const val LOCATION_TIMEOUT_MS = 12_000L
    const val SMS_SEND_TIMEOUT_MS = 20_000L
    const val SMS_RETRY_MAX_ATTEMPTS = 12
    const val SMS_RETRY_MAX_AGE_MS = 24 * 60 * 60 * 1000L
    const val SMS_QUEUE_MAX_ENTRIES = 30
    const val SMS_RETRY_BACKOFF_SECONDS = 20L
    const val SMS_DEDUPE_WINDOW_MS = 10 * 60 * 1000L
    const val MAX_PIN_ATTEMPTS = 5
    const val PIN_LOCKOUT_MS = 30_000L
    const val TEST_SIREN_DURATION_MS = 10_000L

    const val EXTRA_TRIGGER_SOURCE = "guard_trigger_source"
    const val EXTRA_AUTO_STOP_MS = "guard_auto_stop_ms"
    const val EXTRA_LATITUDE = "guard_latitude"
    const val EXTRA_LONGITUDE = "guard_longitude"
    const val EXTRA_SENDER = "guard_sender"
    const val EXTRA_SMS_BODY = "guard_sms_body"
    const val EXTRA_SMS_SEND_ID = "guard_sms_send_id"
    const val EXTRA_SKIP_INITIAL_SMS = "guard_skip_initial_sms"
    const val EXTRA_INCIDENT_ID = "guard_incident_id"
    const val EXTRA_OPEN_ADMIN_INBOX = "guard_open_admin_inbox"
    const val EXTRA_ADMIN_NOTIFICATION_ID = "guard_admin_notification_id"
    const val EXTRA_ADMIN_BATCH_ID = "guard_admin_batch_id"

    // SMS/MMS apps stay in the notification path so RCS and SMS notifications
    // still trigger. GuardSmsReceiver supplies the real originating number for
    // the location reply, and GuardTriggerManager sends a late reply when the
    // notification path wins the cooldown race.
    val SMS_TRIGGER_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.messaging",
        "com.android.mms",
        "com.coloros.mms",
        "com.oneplus.mms",
        "com.vivo.mms",
        "com.huawei.messaging",
        "com.miui.mms",
        "com.sonyericsson.conversations",
        "com.motorola.messaging",
        "com.textra",
    )

    val NOTIFICATION_TRIGGER_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.messaging",
        "com.android.mms",
        "com.coloros.mms",
        "com.oneplus.mms",
        "com.vivo.mms",
        "com.huawei.messaging",
        "com.miui.mms",
        "com.sonyericsson.conversations",
        "com.motorola.messaging",
        "com.textra",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "com.facebook.orca",
        "com.facebook.mlite",
        "org.telegram.messenger",
        "org.telegram.messenger.beta",
        "org.telegram.plus",
        "org.thunderdog.challegram",
        "org.thoughtcrime.securesms",
        "com.viber.voip",
        "jp.naver.line.android",
        "com.discord",
        "com.slack",
        "com.microsoft.teams",
        "com.tencent.mm",
        "com.kakao.talk",
        "com.snapchat.android",
        "com.instagram.android",
        "com.facebook.katana",
    ) + if (BuildConfig.DEBUG) setOf("com.android.shell") else emptySet()
}

enum class GuardTriggerSource(val label: String) {
    SMS("sms"),
    NOTIFICATION("notification"),
    POCKET("pocket"),
    CHARGER("charger"),
    SIM("sim"),
    USB("usb"),
    POWER("power"),
    MANUAL("manual"),
    REMOTE("remote"),
}

object GuardTriggerRouting {
    fun isSmsNotificationPackage(packageName: String?): Boolean {
        val normalized = packageName?.trim()?.lowercase().orEmpty()
        return normalized in GuardConstants.SMS_TRIGGER_PACKAGES
    }

    fun isSmsOrigin(source: GuardTriggerSource, packageName: String?): Boolean = when (source) {
        GuardTriggerSource.SMS -> true
        GuardTriggerSource.NOTIFICATION -> isSmsNotificationPackage(packageName)
        else -> false
    }

    fun isSmsOrigin(channel: String?, packageName: String?): Boolean {
        val normalized = channel?.trim()?.lowercase().orEmpty()
        return when (normalized) {
            GuardTriggerSource.SMS.label -> true
            GuardTriggerSource.NOTIFICATION.label -> isSmsNotificationPackage(packageName)
            else -> false
        }
    }
}
