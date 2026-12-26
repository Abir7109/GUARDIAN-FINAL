package com.example.guard

object GuardRemoteCommandPolicy {
    enum class Action {
        CHECKIN,
        LOCATION_PING,
        SYNC_NOW,
        ENGAGE_LOCKDOWN,
        END_LOCKDOWN,
        STOP_SIREN,
        REJECT,
    }

    data class Decision(val action: Action, val reason: String? = null)

    fun evaluate(
        command: String,
        armed: Boolean,
        hasLocationConsent: Boolean,
        hasLocationPermission: Boolean,
        locationEnabled: Boolean,
    ): Decision = when (command) {
        "request_checkin" -> Decision(Action.CHECKIN)
        "request_location_ping" -> when {
            !armed -> Decision(Action.REJECT, "Guard is not armed; location ping rejected")
            !hasLocationConsent -> Decision(
                Action.REJECT,
                "Location sharing consent is missing; location ping rejected",
            )
            !hasLocationPermission -> Decision(
                Action.REJECT,
                "Location permission is missing; location ping rejected",
            )
            !locationEnabled -> Decision(
                Action.REJECT,
                "Android location services are off; location ping rejected",
            )
            else -> Decision(Action.LOCATION_PING)
        }
        // Admin console actions are authorized server-side by an admin account and
        // audited with a required reason. They intentionally do not need the local
        // Guard PIN so an admin can unlock a device or silence the siren remotely.
        "sync_now" -> Decision(Action.SYNC_NOW)
        "engage_lockdown" -> Decision(Action.ENGAGE_LOCKDOWN)
        "end_lockdown" -> Decision(Action.END_LOCKDOWN)
        "stop_siren" -> Decision(Action.STOP_SIREN)
        else -> Decision(
            Action.REJECT,
            "Unknown remote command rejected",
        )
    }
}
