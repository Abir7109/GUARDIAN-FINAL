package com.example.guard

import android.content.Context
import android.location.Location
import android.util.Log
import com.example.GuardianApplication
import com.example.data.local.GuardEventEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object GuardEventLogger {
    private const val TAG = "GuardEventLogger"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    object Types {
        const val ARMED = "guard_armed"
        const val DISARMED = "guard_disarmed"
        const val TRIGGER = "guard_trigger"
        const val SIREN_STARTED = "guard_siren_started"
        const val SIREN_STOPPED = "guard_siren_stopped"
        const val PIN_SUCCESS = "guard_pin_success"
        const val PIN_FAILED = "guard_pin_failed"
        const val PIN_LOCKOUT = "guard_pin_lockout"
        const val LOCATION_SENT = "guard_location_sent"
        const val LOCATION_DISABLED = "guard_location_disabled"
        const val AUTO_REPLY = "guard_auto_reply"
        const val CHAT_REPLY_FAILED = "guard_chat_reply_failed"
        const val CONTACTS_ALERTED = "guard_contacts_alerted"
        const val INTRUDER_PHOTOS = "guard_intruder_photos"
        const val LOCKDOWN_ENGAGED = "guard_lockdown_engaged"
        const val LOCKDOWN_DEGRADED = "guard_lockdown_degraded"
        const val INCIDENT_CREATED = "guard_incident_created"
        const val BOOT_RESTART = "guard_boot_restart"
        const val SHUTDOWN = "guard_shutdown"
        const val PERMISSION_MISSING = "guard_permission_missing"
        const val DEVICE_ADMIN = "guard_device_admin"
        const val TEST_SIREN = "guard_test_siren"
        const val POWER_MENU_DISMISSED = "guard_power_menu_dismissed"
        const val POWER_SHIELD_BYPASSED = "guard_power_shield_bypassed"
        const val HARDWARE_BUTTON_BLOCKED = "guard_hardware_button_blocked"
        const val VOLUME_BLOCKED = "guard_volume_key_blocked"
        const val SIM_REMOVED = "guard_sim_removed"
        const val SIM_CHANGED = "guard_sim_changed"
        const val USB_CONNECTED = "guard_usb_connected"
        const val USB_BLOCKED = "guard_usb_blocked"
    }

    fun logAsync(
        context: Context,
        eventType: String,
        note: String,
        actorRole: String = "system",
        location: Location? = null,
    ) {
        val appContext = context.applicationContext
        scope.launch { log(appContext, eventType, note, actorRole, location) }
    }

    suspend fun log(
        context: Context,
        eventType: String,
        note: String,
        actorRole: String = "system",
        location: Location? = null,
    ) {
        try {
            val app = context.applicationContext as? GuardianApplication ?: return
            val sharedLocation = location?.takeIf { GuardLocationConsent.isGranted(app) }
            app.database.guardEventDao().insert(
                GuardEventEntity(
                    eventType = eventType,
                    note = note,
                    actorRole = actorRole,
                    latitude = sharedLocation?.latitude,
                    longitude = sharedLocation?.longitude,
                ),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Unable to persist guard event $eventType", e)
        }
    }
}
