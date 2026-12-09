package com.example.guard

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.guardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "guardian_guard_prefs",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class GuardPreferencesRepository(private val context: Context) {
    private object Keys {
        val SETUP_COMPLETE = booleanPreferencesKey("guard_setup_complete")
        val ARMED = booleanPreferencesKey("guard_armed")
        val TRIGGER_KEYWORD = stringPreferencesKey("guard_trigger_keyword")
        val PIN_HASH = stringPreferencesKey("guard_pin_hash")
        val PIN_SALT = stringPreferencesKey("guard_pin_salt")
        val SENSOR_SIM = booleanPreferencesKey("guard_sensor_sim")
        val SAFE_ZONE_ENABLED = booleanPreferencesKey("guard_safe_zone_enabled")
        val SAFE_ZONE_LAT = doublePreferencesKey("guard_safe_zone_lat")
        val SAFE_ZONE_LNG = doublePreferencesKey("guard_safe_zone_lng")
        val SAFE_ZONE_RADIUS = floatPreferencesKey("guard_safe_zone_radius")
        val AUTO_START = booleanPreferencesKey("guard_auto_start")
        val LOCATION_REPLY = booleanPreferencesKey("guard_location_reply")
        val PHOTO_CAPTURE = booleanPreferencesKey("guard_photo_capture")
        val LAST_TRIGGER_SENDER = stringPreferencesKey("guard_last_trigger_sender")
        val LAST_ARMED_AT = longPreferencesKey("guard_last_armed_at")
        val TESTER_NAME = stringPreferencesKey("guard_tester_name")
    }

    val settingsFlow: Flow<GuardSettings> = context.guardDataStore.data.map { p ->
        GuardSettings(
            setupComplete = p[Keys.SETUP_COMPLETE] ?: false,
            armed = p[Keys.ARMED] ?: false,
            triggerKeyword = p[Keys.TRIGGER_KEYWORD] ?: "where are you",
            pinHash = p[Keys.PIN_HASH] ?: "",
            pinSalt = p[Keys.PIN_SALT] ?: "",
            sensorSim = p[Keys.SENSOR_SIM] ?: true,
            safeZoneEnabled = p[Keys.SAFE_ZONE_ENABLED] ?: false,
            safeZoneLat = p[Keys.SAFE_ZONE_LAT] ?: 0.0,
            safeZoneLng = p[Keys.SAFE_ZONE_LNG] ?: 0.0,
            safeZoneRadiusMeters = p[Keys.SAFE_ZONE_RADIUS] ?: 100f,
            autoStart = p[Keys.AUTO_START] ?: true,
            locationReplyEnabled = p[Keys.LOCATION_REPLY] ?: true,
            photoCaptureEnabled = p[Keys.PHOTO_CAPTURE] ?: false,
            lastTriggerSender = p[Keys.LAST_TRIGGER_SENDER] ?: "",
            lastArmedAtMillis = p[Keys.LAST_ARMED_AT] ?: 0L,
            testerName = p[Keys.TESTER_NAME] ?: "",
        )
    }.catch { error ->
        Log.w("GuardPreferences", "Unable to read guard settings; using defaults", error)
        emit(GuardSettings())
    }

    suspend fun snapshot(): GuardSettings = settingsFlow.first()

    suspend fun setSetupComplete(complete: Boolean) {
        context.guardDataStore.edit { it[Keys.SETUP_COMPLETE] = complete }
    }

    suspend fun setArmed(armed: Boolean) {
        context.guardDataStore.edit {
            it[Keys.ARMED] = armed
            if (armed) it[Keys.LAST_ARMED_AT] = System.currentTimeMillis()
        }
    }

    suspend fun setTriggerKeyword(keyword: String) {
        context.guardDataStore.edit {
            it[Keys.TRIGGER_KEYWORD] = keyword.trim().ifBlank { "where are you" }
        }
    }

    suspend fun savePin(pin: String): Boolean {
        if (!GuardPinManager.isValidPin(pin)) return false
        val hash = GuardPinManager.createHash(pin)
        context.guardDataStore.edit {
            it[Keys.PIN_HASH] = hash.hash
            it[Keys.PIN_SALT] = hash.salt
        }
        return true
    }

    suspend fun verifyPin(pin: String): Boolean {
        val settings = snapshot()
        return GuardPinManager.verify(pin, settings.pinSalt, settings.pinHash)
    }

    suspend fun clearPin() {
        context.guardDataStore.edit {
            it.remove(Keys.PIN_HASH)
            it.remove(Keys.PIN_SALT)
        }
    }

    suspend fun setSensorSim(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.SENSOR_SIM] = enabled }
    }

    suspend fun setSafeZone(enabled: Boolean, latitude: Double, longitude: Double, radiusMeters: Float) {
        context.guardDataStore.edit {
            it[Keys.SAFE_ZONE_ENABLED] = enabled
            it[Keys.SAFE_ZONE_LAT] = latitude
            it[Keys.SAFE_ZONE_LNG] = longitude
            it[Keys.SAFE_ZONE_RADIUS] = radiusMeters
        }
    }

    suspend fun setAutoStart(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.AUTO_START] = enabled }
    }

    suspend fun setLocationReplyEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.LOCATION_REPLY] = enabled }
    }

    suspend fun setPhotoCaptureEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.PHOTO_CAPTURE] = enabled }
    }

    suspend fun setLastTriggerSender(sender: String) {
        context.guardDataStore.edit { it[Keys.LAST_TRIGGER_SENDER] = sender }
    }

    suspend fun setTesterName(name: String) {
        context.guardDataStore.edit { it[Keys.TESTER_NAME] = name.trim().take(60) }
    }
}
