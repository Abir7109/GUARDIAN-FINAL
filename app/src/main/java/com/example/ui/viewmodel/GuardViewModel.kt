package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GuardianApplication
import com.example.data.local.GuardEventEntity
import com.example.data.local.TrustedContactEntity
import com.example.data.repository.EmergencyContactSaveResult
import com.example.guard.GuardConstants
import com.example.guard.GuardController
import com.example.guard.GuardEventLogger
import com.example.guard.GuardLocationConsent
import com.example.guard.GuardLocationHelper
import com.example.guard.GuardNotificationHelper
import com.example.guard.GuardLockdownController
import com.example.guard.GuardLogUploader
import com.example.guard.GuardPermissionState
import com.example.guard.GuardPermissions
import com.example.guard.GuardRemoteLogger
import com.example.guard.GuardRuntimeStore
import com.example.guard.GuardServiceController
import com.example.guard.GuardSettings
import com.example.guard.GuardSimMonitor
import com.example.guard.GuardTelemetryWorker
import com.example.guard.GuardTriggerManager
import com.example.guard.GuardUsbMonitor
import com.example.guard.GuardWatchdog
import com.example.security.KeystoreCryptoManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class GuardArmResult {
    ARMED,
    NEEDS_SETUP,
    NEEDS_PERMISSIONS,
    NEEDS_LOCATION_SERVICES,
    NEEDS_SECURE_LOCK,
    NEEDS_CONSENT,
    SERVICE_FAILED,
}

class GuardViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as GuardianApplication
    private val repository = app.guardPreferencesRepository
    private val appRepository = app.repository
    private val runtimeStore = GuardRuntimeStore(app)
    private val eventDao = app.database.guardEventDao()

    val primaryEmergencyContact: StateFlow<TrustedContactEntity?> =
        appRepository.primaryEmergencyContactFlow.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            null,
        )

    val settings: StateFlow<GuardSettings> = repository.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        GuardSettings(),
    )

    val locationConsent: StateFlow<Boolean> = appRepository.prefsFlow
        .map { it.hasGuardLocationConsent }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val events: StateFlow<List<GuardEventEntity>> = eventDao.observeRecent(100).stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    val runtime: StateFlow<GuardController.RuntimeState> = GuardController.state

    private val _permissions = MutableStateFlow(GuardPermissions.snapshot(application))
    val permissions: StateFlow<GuardPermissionState> = _permissions.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _pinLockedUntil = MutableStateFlow(runtimeStore.pinLockedUntilMillis)
    val pinLockedUntil: StateFlow<Long> = _pinLockedUntil.asStateFlow()

    private val _diagnosticsStatus = MutableStateFlow(GuardRemoteLogger.lastUploadSummary(app))
    val diagnosticsStatus: StateFlow<String> = _diagnosticsStatus.asStateFlow()

    fun refreshPermissions() {
        _permissions.value = GuardPermissions.snapshot(getApplication())
        refreshDiagnosticsStatus()
    }

    fun refreshDiagnosticsStatus() {
        _diagnosticsStatus.value = GuardRemoteLogger.lastUploadSummary(app)
    }

    fun setTesterName(name: String) {
        viewModelScope.launch {
            repository.setTesterName(name)
            GuardRemoteLogger.setTesterName(app, name)
            _message.value = if (name.isBlank()) {
                "Tester name cleared"
            } else {
                "Tester name saved: ${name.trim()}"
            }
            GuardRemoteLogger.logInfo(
                app,
                "diagnostics",
                "Tester name updated",
                mapOf("tester" to name.trim()),
            )
        }
    }

    fun sendDiagnosticsNow() {
        viewModelScope.launch {
            GuardRemoteLogger.logInfo(app, "diagnostics", "Manual log upload requested")
            val uploaded = try {
                GuardLogUploader.flush(app)
            } catch (error: Exception) {
                GuardRemoteLogger.logError(
                    app,
                    "diagnostics",
                    "Manual log upload failed: ${error.javaClass.simpleName}",
                )
                false
            }
            refreshDiagnosticsStatus()
            _message.value = if (uploaded) {
                "Logs sent to the Guardian team"
            } else {
                "No logs were uploaded. Check the connection and try again."
            }
        }
    }

    fun dismissMessage() {
        _message.value = null
    }

    fun clearPinLockoutMessage() {
        runtimeStore.resetPinFailures()
        _pinLockedUntil.value = 0L
    }

    fun savePin(pin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val saved = repository.savePin(pin)
            if (saved) {
                _message.value = "Guard PIN saved"
                GuardEventLogger.log(app, GuardEventLogger.Types.ARMED, "Guard PIN configured", actorRole = "owner")
            } else {
                _message.value = "PIN must be exactly 4 digits"
            }
            onResult(saved)
        }
    }

    fun saveEmergencyContact(
        name: String,
        relation: String,
        phone: String,
        preferredLanguage: String,
        consent: Boolean,
        onResult: (EmergencyContactSaveResult) -> Unit,
    ) {
        viewModelScope.launch {
            val result = appRepository.savePrimaryEmergencyContact(
                name = name,
                relation = relation,
                rawPhone = phone,
                preferredLanguage = preferredLanguage,
                consent = consent,
                existing = primaryEmergencyContact.value,
            )
            _message.value = result.message
            onResult(result)
        }
    }

    fun decryptContactPhone(encrypted: String): String = KeystoreCryptoManager.decrypt(encrypted)

    fun setLocationConsent(granted: Boolean, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = GuardLocationConsent.setGranted(app, granted)
            _message.value = when {
                ok && granted -> "Location-sharing consent saved"
                ok -> "Location-sharing consent withdrawn"
                !granted -> "Disarm Guard before withdrawing location-sharing consent"
                else -> "Sign in to manage location-sharing consent"
            }
            onResult(ok)
        }
    }

    fun completeSetup(onDone: () -> Unit) {
        viewModelScope.launch {
            val current = repository.snapshot()
            val perms = GuardPermissions.snapshot(app)
            val contact = appRepository.getPrimaryEmergencyContact()
            val consent = GuardLocationConsent.isGranted(app)
            _permissions.value = perms
            when {
                !current.hasPin -> {
                    _message.value = "Set a 4-digit Guard PIN before finishing setup"
                }
                contact == null || !contact.emergencyConsent -> {
                    _message.value = "Add a consented emergency contact before finishing setup"
                }
                !consent -> {
                    _message.value = "Confirm location-sharing consent before finishing setup"
                }
                !perms.coreReady -> {
                    _message.value = "Grant all access before finishing setup. If Android denies SMS, allow restricted settings in App info."
                }
                !perms.accessibility -> {
                    _message.value = "Enable Guardian accessibility so the power button and power menu can be blocked before finishing setup."
                }
                !perms.messagingTriggerReady -> {
                    _message.value = "Enable Message notifications (or the accessibility fallback) so chat keywords can trigger Guard."
                }
                !perms.deviceLocationEnabled -> {
                    _message.value = "Turn on device location before finishing setup"
                }
                !perms.secureLock -> {
                    _message.value = "Set a secure screen lock before finishing setup"
                }
                else -> {
                    if (current.triggerKeyword.isBlank()) repository.setTriggerKeyword("where are you")
                    repository.setSetupComplete(true)
                    onDone()
                }
            }
        }
    }

    fun setTriggerKeyword(keyword: String) {
        viewModelScope.launch {
            repository.setTriggerKeyword(keyword)
            _message.value = "Trigger keyword updated"
        }
    }

    fun arm(onResult: (GuardArmResult) -> Unit = {}) {
        viewModelScope.launch {
            val current = repository.snapshot()
            val perms = GuardPermissions.snapshot(app)
            _permissions.value = perms
            if (!current.setupComplete || !current.hasPin) {
                _message.value = "Complete Guard setup before turning it on"
                onResult(GuardArmResult.NEEDS_SETUP)
                return@launch
            }
            if (!GuardLocationConsent.isGranted(app)) {
                _message.value = "Confirm location-sharing consent in Guard setup before arming"
                onResult(GuardArmResult.NEEDS_CONSENT)
                return@launch
            }
            if (!perms.coreReady) {
                _message.value = "Grant all access first. If Android denies SMS, allow restricted settings in App info."
                GuardEventLogger.log(
                    app,
                    GuardEventLogger.Types.PERMISSION_MISSING,
                    "Arming blocked because core permissions are missing",
                    actorRole = "owner",
                )
                onResult(GuardArmResult.NEEDS_PERMISSIONS)
                return@launch
            }
            if (!perms.accessibility) {
                _message.value = "Enable Guardian accessibility before turning on Guard - it provides the best-effort power-off shield"
                GuardEventLogger.log(
                    app,
                    GuardEventLogger.Types.PERMISSION_MISSING,
                    "Arming blocked because the accessibility power shield is missing",
                    actorRole = "owner",
                )
                GuardRemoteLogger.logWarn(
                    app,
                    "power",
                    "Arming blocked: accessibility power shield is not enabled",
                )
                onResult(GuardArmResult.NEEDS_PERMISSIONS)
                return@launch
            }
            if (!perms.messagingTriggerReady) {
                _message.value = "Enable Message notifications (or accessibility) before turning on Guard"
                GuardEventLogger.log(
                    app,
                    GuardEventLogger.Types.PERMISSION_MISSING,
                    "Arming blocked because chat trigger access is missing",
                    actorRole = "owner",
                )
                GuardRemoteLogger.logWarn(
                    app,
                    "trigger",
                    "Arming blocked: neither notification listener nor accessibility is enabled",
                )
                onResult(GuardArmResult.NEEDS_PERMISSIONS)
                return@launch
            }
            if (!perms.deviceLocationEnabled) {
                _message.value = "Turn on device location before turning on Guard"
                GuardEventLogger.log(
                    app,
                    GuardEventLogger.Types.PERMISSION_MISSING,
                    "Arming blocked because device location is off",
                    actorRole = "owner",
                )
                onResult(GuardArmResult.NEEDS_LOCATION_SERVICES)
                return@launch
            }
            if (!perms.secureLock) {
                _message.value = "Set a secure screen lock before turning on Guard"
                GuardEventLogger.log(
                    app,
                    GuardEventLogger.Types.PERMISSION_MISSING,
                    "Arming blocked because no secure system lock is configured",
                    actorRole = "owner",
                )
                onResult(GuardArmResult.NEEDS_SECURE_LOCK)
                return@launch
            }
            GuardNotificationHelper.createChannels(app)
            GuardSimMonitor.rememberBaseline(app, force = true)
            repository.setArmed(true)
            GuardController.setArmed(true)
            val started = GuardServiceController.startProtection(app)
            if (!started) {
                repository.setArmed(false)
                GuardController.setArmed(false)
                GuardUsbMonitor.restorePolicy(app)
                GuardWatchdog.cancel(app)
                GuardEventLogger.log(
                    app,
                    GuardEventLogger.Types.PERMISSION_MISSING,
                    "Arming failed because the protection service could not start",
                    actorRole = "owner",
                )
                _message.value = "Could not start protection. Check notification and battery settings."
                onResult(GuardArmResult.SERVICE_FAILED)
                return@launch
            }
            GuardEventLogger.log(app, GuardEventLogger.Types.ARMED, "Guard armed", actorRole = "owner")
            GuardWatchdog.schedule(app)
            GuardTelemetryWorker.enqueue(app)
            _message.value = "Guardian Guard armed"
            onResult(GuardArmResult.ARMED)
        }
    }

    fun disarm(pin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = verifyPin(pin)
            if (ok) {
                repository.setArmed(false)
                GuardController.setArmed(false)
                GuardWatchdog.cancel(app)
                GuardServiceController.stopProtection(app)
                GuardUsbMonitor.restorePolicy(app)
                GuardLockdownController.release(app)
                GuardTriggerManager.clearCooldown()
                GuardEventLogger.log(app, GuardEventLogger.Types.DISARMED, "Guard disarmed", actorRole = "owner")
                GuardTelemetryWorker.enqueue(app)
                _message.value = "Guardian Guard disarmed"
            }
            onResult(ok)
        }
    }

    fun stopAlarm(pin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = verifyPin(pin)
            if (ok) {
                GuardLockdownController.release(app)
                GuardEventLogger.log(app, GuardEventLogger.Types.SIREN_STOPPED, "Alarm stopped with PIN", actorRole = "owner")
                _message.value = "Alarm stopped"
            }
            onResult(ok)
        }
    }

    private suspend fun verifyPin(pin: String): Boolean {
        val now = System.currentTimeMillis()
        val lockedUntil = maxOf(_pinLockedUntil.value, runtimeStore.pinLockedUntilMillis)
        if (lockedUntil > now) {
            _pinLockedUntil.value = lockedUntil
            val seconds = ((lockedUntil - now) / 1000L).coerceAtLeast(1L)
            _message.value = "Too many attempts. Try again in ${seconds}s."
            return false
        }
        val ok = repository.verifyPin(pin)
        if (ok) {
            runtimeStore.resetPinFailures()
            _pinLockedUntil.value = 0L
            GuardEventLogger.log(app, GuardEventLogger.Types.PIN_SUCCESS, "Guard PIN accepted", actorRole = "owner")
        } else {
            val failure = runtimeStore.registerPinFailure(now)
            GuardEventLogger.log(
                app,
                GuardEventLogger.Types.PIN_FAILED,
                "Guard PIN rejected (attempt ${failure.attempts}/${GuardConstants.MAX_PIN_ATTEMPTS})",
            )
            if (failure.lockedUntilMillis > 0L) {
                _pinLockedUntil.value = failure.lockedUntilMillis
                GuardEventLogger.log(app, GuardEventLogger.Types.PIN_LOCKOUT, "Guard PIN temporarily locked")
                _message.value = "Too many attempts. Locked for 30 seconds."
            } else {
                _message.value = "Incorrect PIN"
            }
        }
        return ok
    }

    fun setAutoStart(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAutoStart(enabled)
            val current = repository.snapshot()
            if (current.armed && current.autoStart) {
                GuardWatchdog.schedule(app)
            } else {
                GuardWatchdog.cancel(app)
            }
        }
    }

    fun setLocationReplyEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setLocationReplyEnabled(enabled) }
    }

    fun setPhotoCaptureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setPhotoCaptureEnabled(enabled)
            _message.value = if (enabled) {
                "Intruder photos will be captured on the next alert"
            } else {
                "Intruder photos disabled"
            }
        }
    }

    fun setSafeZoneEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = repository.snapshot()
            if (!enabled) {
                repository.setSafeZone(false, current.safeZoneLat, current.safeZoneLng, current.safeZoneRadiusMeters)
                _message.value = "Safe zone disabled"
                return@launch
            }
            if (current.safeZoneLat != 0.0 || current.safeZoneLng != 0.0) {
                repository.setSafeZone(true, current.safeZoneLat, current.safeZoneLng, current.safeZoneRadiusMeters)
                _message.value = "Safe zone enabled"
                return@launch
            }
            val location = GuardLocationHelper.getCurrentLocation(app)
            if (location == null) {
                _message.value = "Could not get a location fix. Move outdoors and try again."
            } else {
                repository.setSafeZone(true, location.latitude, location.longitude, current.safeZoneRadiusMeters)
                _message.value = "Safe zone saved at your current location"
            }
        }
    }

    fun setSafeZoneRadius(radiusMeters: Float) {
        viewModelScope.launch {
            val current = repository.snapshot()
            repository.setSafeZone(
                current.safeZoneEnabled,
                current.safeZoneLat,
                current.safeZoneLng,
                radiusMeters,
            )
        }
    }

    fun updateSafeZoneToCurrentLocation() {
        viewModelScope.launch {
            val current = repository.snapshot()
            val location = GuardLocationHelper.getCurrentLocation(app)
            if (location == null) {
                _message.value = "Could not get a location fix. Move outdoors and try again."
            } else {
                repository.setSafeZone(
                    true,
                    location.latitude,
                    location.longitude,
                    current.safeZoneRadiusMeters,
                )
                _message.value = "Safe zone centered on your current location"
            }
        }
    }

    fun testSiren() {
        viewModelScope.launch {
            val started = GuardTriggerManager.testSiren(app)
            _message.value = if (started) {
                "Testing siren for 10 seconds"
            } else {
                "Could not start siren. Check notification and battery settings."
            }
        }
    }

    fun restartProtection() {
        viewModelScope.launch {
            val current = repository.snapshot()
            if (!current.armed) {
                _message.value = "Turn on Guard first"
                return@launch
            }
            val started = GuardServiceController.startProtection(app)
            _message.value = if (started) {
                "Restarting protection service"
            } else {
                "Could not start protection. Check notification and battery settings."
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            eventDao.clear()
            _message.value = "Guard history cleared"
        }
    }
}
