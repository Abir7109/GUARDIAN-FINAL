package com.example.guard

import android.location.Location

object GuardSafeZone {
    fun isInside(settings: GuardSettings, location: Location?): Boolean {
        if (!settings.safeZoneEnabled || location == null) return false
        if (settings.safeZoneLat == 0.0 && settings.safeZoneLng == 0.0) return false
        val results = FloatArray(1)
        Location.distanceBetween(
            location.latitude,
            location.longitude,
            settings.safeZoneLat,
            settings.safeZoneLng,
            results,
        )
        return results[0] <= settings.safeZoneRadiusMeters
    }
}
