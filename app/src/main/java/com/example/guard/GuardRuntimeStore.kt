package com.example.guard

import android.content.Context

class GuardRuntimeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class PinFailureResult(
        val attempts: Int,
        val lockedUntilMillis: Long,
    )

    val isAlarmActive: Boolean
        get() = prefs.getBoolean(KEY_ALARM_ACTIVE, false)

    val isLockdownActive: Boolean
        get() = prefs.getBoolean(KEY_LOCKDOWN_ACTIVE, false)

    val activeIncidentId: String?
        get() = prefs.getString(KEY_ACTIVE_INCIDENT, null)?.takeIf { it.isNotBlank() }

    val activeSource: String
        get() = prefs.getString(KEY_ACTIVE_SOURCE, "") ?: ""

    val activeSender: String
        get() = prefs.getString(KEY_ACTIVE_SENDER, "") ?: ""

    val lockdownStartedAtMillis: Long
        get() = prefs.getLong(KEY_LOCKDOWN_STARTED_AT, 0L)

    val pinLockedUntilMillis: Long
        get() = prefs.getLong(KEY_PIN_LOCKED_UNTIL, 0L)

    val failedPinAttempts: Int
        get() = prefs.getInt(KEY_PIN_ATTEMPTS, 0)

    val shutdownObservedAction: String?
        get() = prefs.getString(KEY_SHUTDOWN_OBSERVED_ACTION, null)?.takeIf { it.isNotBlank() }

    @Synchronized
    fun startAlarm(source: GuardTriggerSource, sender: String?) {
        val now = System.currentTimeMillis()
        prefs.edit()
            .putBoolean(KEY_ALARM_ACTIVE, true)
            .putBoolean(KEY_LOCKDOWN_ACTIVE, true)
            .putLong(KEY_LOCKDOWN_STARTED_AT, now)
            .putString(KEY_ACTIVE_SOURCE, source.name)
            .putString(KEY_ACTIVE_SENDER, sender.orEmpty())
            .remove(KEY_SHUTDOWN_OBSERVED_ACTION)
            .commit()
        GuardController.setAlarmActive(true)
        GuardController.setLockdownActive(true)
    }

    @Synchronized
    fun setActiveIncident(incidentId: String) {
        prefs.edit().putString(KEY_ACTIVE_INCIDENT, incidentId).commit()
    }

    @Synchronized
    fun rememberRecentIncident(incidentId: String) {
        prefs.edit()
            .putString(KEY_LAST_INCIDENT, incidentId)
            .putLong(KEY_LAST_INCIDENT_AT, System.currentTimeMillis())
            .commit()
    }

    fun recentIncidentId(nowMillis: Long = System.currentTimeMillis()): String? {
        val id = prefs.getString(KEY_LAST_INCIDENT, null)?.takeIf { it.isNotBlank() } ?: return null
        val at = prefs.getLong(KEY_LAST_INCIDENT_AT, 0L)
        if (at <= 0L || nowMillis - at > INCIDENT_DEDUPE_MS) return null
        return id
    }

    @Synchronized
    fun markContactsAlerted(incidentId: String) {
        prefs.edit().putString(KEY_CONTACTS_ALERTED_FOR, incidentId).apply()
    }

    fun contactsWereAlerted(incidentId: String): Boolean =
        prefs.getString(KEY_CONTACTS_ALERTED_FOR, "") == incidentId

    @Synchronized
    fun markShutdownObserved(action: String) {
        if (!isAlarmActive && !isLockdownActive) return
        prefs.edit()
            .putString(KEY_SHUTDOWN_OBSERVED_ACTION, action.ifBlank { "shutdown" })
            .commit()
    }

    @Synchronized
    fun clearShutdownObserved() {
        prefs.edit().remove(KEY_SHUTDOWN_OBSERVED_ACTION).commit()
    }

    @Synchronized
    fun clearAlarm() {
        prefs.edit()
            .putBoolean(KEY_ALARM_ACTIVE, false)
            .putBoolean(KEY_LOCKDOWN_ACTIVE, false)
            .remove(KEY_ACTIVE_INCIDENT)
            .remove(KEY_LOCKDOWN_STARTED_AT)
            .remove(KEY_SHUTDOWN_OBSERVED_ACTION)
            .commit()
        GuardController.resetAlarm()
    }

    @Synchronized
    fun clearTransientAfterBoot() {
        prefs.edit()
            .putBoolean(KEY_ALARM_ACTIVE, false)
            .putBoolean(KEY_LOCKDOWN_ACTIVE, false)
            .remove(KEY_ACTIVE_INCIDENT)
            .remove(KEY_LOCKDOWN_STARTED_AT)
            .remove(KEY_ACTIVE_SENDER)
            .remove(KEY_SHUTDOWN_OBSERVED_ACTION)
            .commit()
        GuardController.resetAlarm()
    }

    @Synchronized
    fun registerPinFailure(nowMillis: Long = System.currentTimeMillis()): PinFailureResult {
        val attempts = failedPinAttempts + 1
        return if (attempts >= GuardConstants.MAX_PIN_ATTEMPTS) {
            val lockedUntil = nowMillis + GuardConstants.PIN_LOCKOUT_MS
            prefs.edit()
                .putInt(KEY_PIN_ATTEMPTS, 0)
                .putLong(KEY_PIN_LOCKED_UNTIL, lockedUntil)
                .apply()
            PinFailureResult(attempts, lockedUntil)
        } else {
            prefs.edit().putInt(KEY_PIN_ATTEMPTS, attempts).apply()
            PinFailureResult(attempts, 0L)
        }
    }

    @Synchronized
    fun resetPinFailures() {
        prefs.edit()
            .putInt(KEY_PIN_ATTEMPTS, 0)
            .remove(KEY_PIN_LOCKED_UNTIL)
            .apply()
    }

    @Synchronized
    fun hydrateRuntimeState() {
        GuardController.setAlarmActive(isAlarmActive)
        GuardController.setLockdownActive(isLockdownActive)
    }

    companion object {
        private const val PREFS_NAME = "guard_runtime_state"
        private const val KEY_ALARM_ACTIVE = "alarm_active"
        private const val KEY_LOCKDOWN_ACTIVE = "lockdown_active"
        private const val KEY_LOCKDOWN_STARTED_AT = "lockdown_started_at"
        private const val KEY_ACTIVE_INCIDENT = "active_incident"
        private const val KEY_ACTIVE_SOURCE = "active_source"
        private const val KEY_ACTIVE_SENDER = "active_sender"
        private const val KEY_LAST_INCIDENT = "last_incident"
        private const val KEY_LAST_INCIDENT_AT = "last_incident_at"
        private const val KEY_CONTACTS_ALERTED_FOR = "contacts_alerted_for"
        private const val KEY_SHUTDOWN_OBSERVED_ACTION = "shutdown_observed_action"
        private const val KEY_PIN_ATTEMPTS = "pin_failed_attempts"
        private const val KEY_PIN_LOCKED_UNTIL = "pin_locked_until"
        const val INCIDENT_DEDUPE_MS = 10 * 60 * 1000L
    }
}
