package com.example.guard

object GuardRemoteCommandPolicy {
    enum class Action { CHECKIN, LOCATION_PING, REJECT }

    data class Decision(val action: Action, val reason: String? = null)

    fun evaluate(
        command: String,
        armed: Boolean,
        hasLocationPermission: Boolean,
        locationEnabled: Boolean,
    ): Decision = when (command) {
        "request_checkin" -> Decision(Action.CHECKIN)
        "request_location_ping" -> when {
            !armed -> Decision(Action.REJECT, "Guard is not armed; location ping rejected")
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
        else -> Decision(
            Action.REJECT,
            "Privileged remote actions require local Guard PIN authorization",
        )
    }
}
