package com.example.guard

import com.example.BuildConfig

object GuardConstants {
    const val ACTION_STOP_SIREN = "com.example.guard.action.STOP_SIREN"
    const val ACTION_ALARM_STOPPED = "com.example.guard.action.ALARM_STOPPED"

    const val CHANNEL_PROTECTION = "guard_protection_status"
    const val CHANNEL_SIREN = "guard_siren"
    const val CHANNEL_LOCATION = "guard_location"
    const val CHANNEL_LOCATION_ALERT = "guard_location_alert"
    const val CHANNEL_TRIGGER_ALERT = "guard_trigger_alert"
    const val CHANNEL_ALARM = "guard_alarm"

    const val NOTIFICATION_ID_PROTECTION = 7101
    const val NOTIFICATION_ID_SIREN = 7102
    const val NOTIFICATION_ID_LOCATION = 7103
    const val NOTIFICATION_ID_ALARM = 7104
    const val NOTIFICATION_ID_LOCATION_ALERT = 7105
    const val NOTIFICATION_ID_TRIGGER_ALERT = 7106
    const val NOTIFICATION_ID_POWER_SHIELD_ALERT = 7107

    const val TRIGGER_COOLDOWN_MS = 60_000L
    const val ROUTINE_LOCATION_INTERVAL_MS = 180_000L
    const val LOCATION_SHARING_INTERVAL_MS = 15_000L
    const val LOCATION_TIMEOUT_MS = 12_000L
    const val MAX_PIN_ATTEMPTS = 5
    const val PIN_LOCKOUT_MS = 30_000L
    const val TEST_SIREN_DURATION_MS = 10_000L

    const val EXTRA_TRIGGER_SOURCE = "guard_trigger_source"
    const val EXTRA_AUTO_STOP_MS = "guard_auto_stop_ms"
    const val EXTRA_LATITUDE = "guard_latitude"
    const val EXTRA_LONGITUDE = "guard_longitude"
    const val EXTRA_SENDER = "guard_sender"
    const val EXTRA_SKIP_INITIAL_SMS = "guard_skip_initial_sms"

    // SMS/MMS apps stay in the notification path so RCS and SMS notifications
    // still trigger. GuardSmsReceiver supplies the real originating number for
    // the location reply, and GuardTriggerManager sends a late reply when the
    // notification path wins the cooldown race.
    val NOTIFICATION_TRIGGER_PACKAGES: Set<String> = setOf(
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.android.mms",
        "com.coloros.mms",
        "com.oneplus.mms",
        "com.vivo.mms",
        "com.huawei.messaging",
        "com.miui.mms",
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
}
