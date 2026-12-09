package com.example.guard

data class GuardSettings(
    val setupComplete: Boolean = false,
    val armed: Boolean = false,
    val triggerKeyword: String = "where are you",
    val pinHash: String = "",
    val pinSalt: String = "",
    val sensorSim: Boolean = true,
    val safeZoneEnabled: Boolean = false,
    val safeZoneLat: Double = 0.0,
    val safeZoneLng: Double = 0.0,
    val safeZoneRadiusMeters: Float = 100f,
    val autoStart: Boolean = true,
    val locationReplyEnabled: Boolean = true,
    val photoCaptureEnabled: Boolean = false,
    val lastTriggerSender: String = "",
    val lastArmedAtMillis: Long = 0L,
    val testerName: String = "",
) {
    val hasPin: Boolean
        get() = pinHash.isNotBlank() && pinSalt.isNotBlank()
}
