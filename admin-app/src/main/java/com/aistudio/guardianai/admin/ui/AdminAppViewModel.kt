package com.aistudio.guardianai.admin.ui

import android.app.Application
import android.os.SystemClock
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aistudio.guardianai.admin.AdminApplication
import com.aistudio.guardianai.admin.BuildConfig
import com.aistudio.guardianai.admin.data.AdminApiException
import com.aistudio.guardianai.admin.data.AdminSession
import com.aistudio.guardianai.admin.data.DeviceAlreadyEnrolledException
import com.aistudio.guardianai.admin.data.EnrollmentStart
import com.aistudio.guardianai.admin.data.LoginOutcome
import com.aistudio.guardianai.admin.data.PreparedGuardCommand
import com.aistudio.guardianai.admin.data.SessionExpiredException
import com.aistudio.guardianai.admin.data.StepUpRequiredException
import com.aistudio.guardianai.admin.data.remote.AdminAlertDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandCreateRequestDto
import com.aistudio.guardianai.admin.data.remote.MfaSetupResponse
import com.aistudio.guardianai.admin.data.remote.StepUpChallengeDto
import com.aistudio.guardianai.admin.data.remote.UserActionResponseDto
import com.aistudio.guardianai.admin.push.PushSyncResult
import com.aistudio.guardianai.admin.security.AdminKeyException
import com.aistudio.guardianai.admin.security.KeySummary
import com.aistudio.guardianai.admin.ui.components.roleLabel
import com.aistudio.guardianai.admin.ui.components.typedConfirmationPhrase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.security.SecureRandom
import java.security.Signature

sealed interface AuthStage {
    data object Loading : AuthStage
    data object Login : AuthStage
    data class MfaCode(val email: String, val mfaToken: String) : AuthStage
    data class MfaSetup(
        val email: String,
        val mfaToken: String,
        val info: MfaSetupResponse,
    ) : AuthStage

    data class RecoveryCodes(val email: String, val codes: List<String>) : AuthStage
    data class Enrollment(val email: String) : AuthStage
    data object Locked : AuthStage
    data object Unlocked : AuthStage
}

enum class BiometricPurpose {
    ENROLLMENT,
    UNLOCK,
    COMMAND_STEP_UP,
}

private data class PendingCommandStepUp(
    val prepared: PreparedGuardCommand,
    val challenge: StepUpChallengeDto,
    val deviceId: String,
)

class BiometricRequest(
    val id: Long,
    val purpose: BiometricPurpose,
    val title: String,
    val subtitle: String,
    val data: ByteArray,
    val signature: Signature,
)

data class AdminUiState(
    val stage: AuthStage = AuthStage.Loading,
    val session: AdminSession? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val keySummary: KeySummary? = null,
    val alerts: List<AdminAlertDto> = emptyList(),
    val unreadAlerts: Int = 0,
    val alertsLoading: Boolean = false,
    val alertsError: String? = null,
    val pushStatus: String = "Not registered",
    val pushBusy: Boolean = false,
    val testNotificationStatus: String? = null,
    val alertOpenRequests: Int = 0,
    val pendingAlertId: String? = null,
    val operations: OperationsUiState = OperationsUiState(),
)

class AdminAppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application
    private val container = (application as AdminApplication).container
    private val sessionStore = container.sessionStore
    private val keyStore = container.keyStore
    private val repository = container.repository
    private val operationsRepository = container.operations
    private val pushManager = container.pushManager
    private val notificationHelper = container.notificationHelper

    private val _state = MutableStateFlow(AdminUiState())
    val state: StateFlow<AdminUiState> = _state.asStateFlow()

    private val biometricChannel = Channel<BiometricRequest>(Channel.BUFFERED)
    val biometricRequests = biometricChannel.receiveAsFlow()

    private var nextBiometricId = 1L
    private var pendingBiometric: BiometricRequest? = null
    private var pendingUnlockChallengeData: String? = null
    private var pendingCommandStepUp: PendingCommandStepUp? = null
    private var enrollmentStart: EnrollmentStart? = null
    private var pendingOpenAlerts = false
    private var backgroundedAtMillis: Long? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val keySummary = runCatching { keyStore.existingSummary() }.getOrNull()
            val session = runCatching {
                sessionStore.getOrCreateDeviceId()
                sessionStore.readSession()
            }.getOrNull()
            val stage = when {
                session == null -> AuthStage.Login
                session.deviceRecordId == null || !session.deviceEnrolled ->
                    AuthStage.Enrollment(session.email)
                else -> AuthStage.Locked
            }
            _state.value = AdminUiState(
                stage = stage,
                session = session,
                keySummary = keySummary,
            )
        }
    }

    fun login(email: String, password: String) {
        if (_state.value.busy) return
        if (email.isBlank() || password.isBlank()) {
            _state.update { it.copy(error = "Enter your admin email and password.") }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        launchAction {
            when (val outcome = repository.login(email, password)) {
                is LoginOutcome.MfaRequired -> {
                    if (outcome.setupRequired) {
                        val info = repository.setupMfa(outcome.mfaToken)
                        _state.update {
                            it.copy(
                                busy = false,
                                stage = AuthStage.MfaSetup(outcome.email, outcome.mfaToken, info),
                            )
                        }
                    } else {
                        _state.update {
                            it.copy(
                                busy = false,
                                stage = AuthStage.MfaCode(outcome.email, outcome.mfaToken),
                            )
                        }
                    }
                }

                is LoginOutcome.Authenticated -> {
                    afterIssuedSession(outcome.session, outcome.recoveryCodes)
                }
            }
        }
    }

    fun verifyTotp(email: String, mfaToken: String, code: String) {
        if (_state.value.busy) return
        if (code.isBlank()) {
            _state.update { it.copy(error = "Enter the 6-digit authenticator code.") }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        launchAction {
            val issued = repository.verifyMfa(mfaToken = mfaToken, totpCode = code)
            afterIssuedSession(issued.session, issued.recoveryCodes)
        }
    }

    fun verifyRecoveryCode(email: String, mfaToken: String, code: String) {
        if (_state.value.busy) return
        if (code.isBlank()) {
            _state.update { it.copy(error = "Enter one of your recovery codes.") }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        launchAction {
            val issued = repository.verifyMfa(mfaToken = mfaToken, recoveryCode = code)
            afterIssuedSession(issued.session, issued.recoveryCodes)
        }
    }

    fun continueAfterRecoveryCodes() {
        val session = _state.value.session ?: return
        _state.update { it.copy(error = null) }
        launchAction {
            routeAfterSession(session)
        }
    }

    fun backToLogin() {
        if (_state.value.busy) return
        pendingBiometric = null
        enrollmentStart = null
        pendingUnlockChallengeData = null
        _state.update {
            it.copy(
                stage = AuthStage.Login,
                session = null,
                busy = false,
                error = null,
                keySummary = runCatching { keyStore.existingSummary() }.getOrNull(),
            )
        }
    }

    private suspend fun afterIssuedSession(
        session: AdminSession,
        recoveryCodes: List<String>?,
    ) {
        _state.update {
            it.copy(
                session = session,
                busy = false,
                error = null,
                keySummary = runCatching { keyStore.existingSummary() }.getOrNull(),
            )
        }
        if (!recoveryCodes.isNullOrEmpty()) {
            _state.update {
                it.copy(stage = AuthStage.RecoveryCodes(session.email, recoveryCodes))
            }
            return
        }
        routeAfterSession(session)
    }

    private suspend fun routeAfterSession(session: AdminSession) {
        val keyAvailable = runCatching { keyStore.existingSummary() }.getOrNull() != null
        val recordId = session.deviceRecordId
        if (session.deviceEnrolled && recordId != null && !keyAvailable) {
            val revoked = runCatching { repository.revokeDevice(recordId) }
            runCatching { repository.clearLocalSession() }
            pendingBiometric = null
            pendingUnlockChallengeData = null
            enrollmentStart = null
            _state.value = AdminUiState(
                stage = AuthStage.Login,
                session = null,
                error = if (revoked.isSuccess) {
                    "This device's biometric key changed. Sign in again to enroll the replacement key."
                } else {
                    "This device's biometric key changed. Reconnect and sign in again to re-enroll."
                },
                keySummary = null,
            )
            return
        }
        if (!session.deviceEnrolled || recordId == null) {
            _state.update {
                it.copy(
                    stage = AuthStage.Enrollment(session.email),
                    busy = false,
                    error = null,
                )
            }
        } else {
            markUnlocked(session)
        }
    }

    private suspend fun markUnlocked(session: AdminSession) {
        val shouldOpenAlerts = pendingOpenAlerts
        pendingOpenAlerts = false
        _state.update {
            it.copy(
                stage = AuthStage.Unlocked,
                session = session,
                busy = false,
                error = null,
                alertsError = null,
                alertOpenRequests = it.alertOpenRequests + if (shouldOpenAlerts) 1 else 0,
            )
        }
        loadAlertsInternal()
        refreshDashboard()
        viewModelScope.launch(Dispatchers.IO) {
            syncPushInternal()
        }
    }

    fun beginEnrollment() {
        if (_state.value.busy) return
        val biometricStatus = BiometricManager.from(app)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (biometricStatus != BiometricManager.BIOMETRIC_SUCCESS) {
            _state.update { it.copy(error = biometricMessage(biometricStatus)) }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        launchAction {
            val summary = try {
                keyStore.ensureSigningKey()
            } catch (error: AdminKeyException) {
                _state.update { it.copy(busy = false, error = error.message) }
                return@launchAction
            }
            _state.update { it.copy(keySummary = summary) }
            val start = try {
                repository.startEnrollment(summary)
            } catch (error: DeviceAlreadyEnrolledException) {
                val updated = sessionStore.readSession()
                _state.update { it.copy(busy = false) }
                if (updated != null && updated.deviceEnrolled) {
                    markUnlocked(updated)
                }
                return@launchAction
            }
            val signature = try {
                keyStore.createSignature()
            } catch (error: AdminKeyException) {
                _state.update { it.copy(busy = false, error = error.message) }
                return@launchAction
            }
            enrollmentStart = start
            val request = BiometricRequest(
                id = nextBiometricId++,
                purpose = BiometricPurpose.ENROLLMENT,
                title = "Enroll this admin device",
                subtitle = "Confirm your identity to sign the device enrollment challenge.",
                data = start.canonical.toByteArray(Charsets.UTF_8),
                signature = signature,
            )
            pendingBiometric = request
            biometricChannel.send(request)
        }
    }

    fun beginUnlock() {
        if (_state.value.busy) return
        if (_state.value.session == null) {
            _state.update { it.copy(stage = AuthStage.Login) }
            return
        }
        val biometricStatus = BiometricManager.from(app)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (biometricStatus != BiometricManager.BIOMETRIC_SUCCESS) {
            _state.update { it.copy(error = biometricMessage(biometricStatus)) }
            return
        }
        val summary = runCatching { keyStore.existingSummary() }.getOrNull()
        if (summary == null) {
            _state.update {
                it.copy(
                    error = "This device's biometric key is missing. Sign out and sign in again to enroll.",
                )
            }
            return
        }
        _state.update { it.copy(busy = true, error = null, keySummary = summary) }
        launchAction {
            val challengeData = buildUnlockChallenge()
            val signature = try {
                keyStore.createSignature()
            } catch (error: AdminKeyException) {
                _state.update { it.copy(busy = false, error = error.message) }
                return@launchAction
            }
            pendingUnlockChallengeData = challengeData
            val request = BiometricRequest(
                id = nextBiometricId++,
                purpose = BiometricPurpose.UNLOCK,
                title = "Unlock Guardian Admin Control",
                subtitle = "Verify your identity to resume this admin session.",
                data = challengeData.toByteArray(Charsets.UTF_8),
                signature = signature,
            )
            pendingBiometric = request
            biometricChannel.send(request)
        }
    }

    fun onBiometricSigned(id: Long, signatureBytes: ByteArray) {
        val request = pendingBiometric
        if (request == null || request.id != id) return
        pendingBiometric = null
        when (request.purpose) {
            BiometricPurpose.ENROLLMENT -> completeEnrollment(signatureBytes)
            BiometricPurpose.UNLOCK -> completeUnlock(request, signatureBytes)
            BiometricPurpose.COMMAND_STEP_UP -> completeCommandStepUp(signatureBytes)
        }
    }

    fun onBiometricFailure(id: Long, message: String?) {
        val request = pendingBiometric
        if (request == null || request.id != id) return
        pendingBiometric = null
        val failureMessage = message?.takeIf { text -> text.isNotBlank() }
            ?: "Biometric authentication is required to continue."
        if (request.purpose == BiometricPurpose.COMMAND_STEP_UP) {
            pendingCommandStepUp = null
            _state.update {
                it.copy(
                    operations = it.operations.copy(
                        commandSubmitting = false,
                        commandError = failureMessage,
                    ),
                )
            }
            return
        }
        if (request.purpose == BiometricPurpose.ENROLLMENT) enrollmentStart = null
        if (request.purpose == BiometricPurpose.UNLOCK) pendingUnlockChallengeData = null
        _state.update {
            it.copy(
                busy = false,
                error = failureMessage,
            )
        }
    }

    private fun completeEnrollment(signatureBytes: ByteArray) {
        val start = enrollmentStart
        if (start == null) {
            _state.update {
                it.copy(busy = false, error = "Enrollment challenge expired. Try again.")
            }
            return
        }
        launchAction {
            val summary = keyStore.existingSummary()
            if (summary == null) {
                _state.update {
                    it.copy(
                        busy = false,
                        error = "The device signing key is missing. Try enrolling again.",
                    )
                }
                return@launchAction
            }
            val publicKey = try {
                keyStore.publicKeyPem()
            } catch (error: AdminKeyException) {
                _state.update { it.copy(busy = false, error = error.message) }
                return@launchAction
            }
            val attestation = mapOf(
                "provider" to "android_key_store",
                "security_level" to summary.securityLevelLabel,
                "hardware_backed" to summary.hardwareBacked,
                "strongbox" to summary.strongbox,
                "biometric_bound" to true,
                "app_version" to BuildConfig.VERSION_NAME,
            )
            val encodedSignature = Base64.encodeToString(signatureBytes, Base64.NO_WRAP)
            val updated = repository.completeEnrollment(
                start = start,
                publicKeyPem = publicKey,
                signatureBase64 = encodedSignature,
                attestationSummary = attestation,
            )
            enrollmentStart = null
            _state.update {
                it.copy(
                    busy = false,
                    error = null,
                    session = updated,
                    keySummary = summary,
                )
            }
            markUnlocked(updated)
        }
    }

    private fun completeUnlock(request: BiometricRequest, signatureBytes: ByteArray) {
        val challengeData = pendingUnlockChallengeData
        pendingUnlockChallengeData = null
        if (challengeData == null ||
            !keyStore.verifySignature(challengeData.toByteArray(Charsets.UTF_8), signatureBytes)
        ) {
            _state.update {
                it.copy(
                    busy = false,
                    error = "Biometric signature could not be verified. Try again.",
                )
            }
            return
        }
        launchAction {
            val snapshot = repository.fetchMeAndSyncSession()
            _state.update { it.copy(session = snapshot.session, busy = false) }
            markUnlocked(snapshot.session)
        }
    }

    fun refreshAlerts() {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.alertsLoading) return
        launchAction {
            loadAlertsInternal()
        }
    }

    private suspend fun loadAlertsInternal() {
        if (_state.value.stage != AuthStage.Unlocked) return
        _state.update { it.copy(alertsLoading = true, alertsError = null) }
        try {
            val response = repository.listAlerts()
            if (_state.value.stage != AuthStage.Unlocked) return
            _state.update {
                it.copy(
                    alertsLoading = false,
                    alerts = response.items,
                    unreadAlerts = response.unread,
                    alertsError = null,
                )
            }
        } catch (error: SessionExpiredException) {
            _state.update { it.copy(alertsLoading = false) }
            throw error
        } catch (error: AdminApiException) {
            _state.update {
                it.copy(
                    alertsLoading = false,
                    alertsError = error.message,
                )
            }
        }
    }

    fun markAlertRead(alertId: String) {
        if (_state.value.stage != AuthStage.Unlocked) return
        val existing = _state.value.alerts.firstOrNull { it.id == alertId }
        if (existing?.isRead == true) return
        launchAction {
            val updated = repository.markAlertRead(alertId)
            if (_state.value.stage != AuthStage.Unlocked) return@launchAction
            _state.update { current ->
                val wasUnread = current.alerts.firstOrNull { it.id == alertId }?.isRead == false
                current.copy(
                    alerts = current.alerts.map { if (it.id == updated.id) updated else it },
                    unreadAlerts = if (wasUnread) {
                        (current.unreadAlerts - 1).coerceAtLeast(0)
                    } else {
                        current.unreadAlerts
                    },
                    alertsError = null,
                )
            }
        }
    }

    fun markAllAlertsRead() {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.unreadAlerts == 0) return
        launchAction {
            val response = repository.markAllAlertsRead()
            if (_state.value.stage != AuthStage.Unlocked) return@launchAction
            _state.update {
                it.copy(
                    alerts = response.items,
                    unreadAlerts = response.unread,
                    alertsError = null,
                )
            }
        }
    }

    fun refreshDashboard() {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.dashboardLoading) return
        updateOperations { it.copy(dashboardLoading = true, dashboardError = null) }
        launchOperations(
            onError = { message ->
                updateOperations { it.copy(dashboardLoading = false, dashboardError = message) }
            },
        ) {
            val dashboard = operationsRepository.fetchDashboard()
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    dashboard = dashboard,
                    dashboardLoading = false,
                    dashboardError = null,
                )
            }
        }
    }

    fun ensureGuardLoaded() {
        val ops = _state.value.operations
        if (_state.value.stage != AuthStage.Unlocked || ops.guardLoaded || ops.guardLoading) return
        refreshGuardDevices()
    }

    fun refreshGuardDevices() {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.guardLoading) return
        updateOperations { it.copy(guardLoading = true, guardError = null) }
        launchOperations(
            onError = { message ->
                updateOperations { it.copy(guardLoading = false, guardError = message) }
            },
        ) {
            val devices = operationsRepository.fetchGuardDevices()
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    guardDevices = devices,
                    guardLoading = false,
                    guardLoaded = true,
                    guardError = null,
                )
            }
        }
    }

    fun loadDeviceDetail(deviceId: String) {
        loadDeviceDetailInternal(deviceId, reset = true)
    }

    fun refreshDeviceDetail(deviceId: String) {
        loadDeviceDetailInternal(deviceId, reset = false)
    }

    private fun loadDeviceDetailInternal(deviceId: String, reset: Boolean) {
        val current = _state.value
        if (current.stage != AuthStage.Unlocked || current.operations.deviceDetailLoading) return
        val sameDevice = current.operations.deviceDetailDeviceId == deviceId
        updateOperations {
            it.copy(
                deviceDetailDeviceId = deviceId,
                deviceDetailLoading = true,
                deviceDetailError = null,
                deviceEvents = if (reset || !sameDevice) emptyList() else it.deviceEvents,
                deviceCommands = if (reset || !sameDevice) emptyList() else it.deviceCommands,
                commandError = if (reset) null else it.commandError,
                commandReceipt = if (reset) null else it.commandReceipt,
                commandReceiptDeviceLabel = if (reset) null else it.commandReceiptDeviceLabel,
            )
        }
        launchOperations(
            onError = { message ->
                updateOperations {
                    it.copy(deviceDetailLoading = false, deviceDetailError = message)
                }
            },
        ) {
            val devices = operationsRepository.fetchGuardDevices()
            val events = operationsRepository.fetchGuardEvents(deviceId = deviceId, limit = 100)
            val commands = operationsRepository.fetchGuardCommands(deviceId = deviceId, limit = 100)
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    guardDevices = devices,
                    guardLoaded = true,
                    guardError = null,
                    deviceEvents = events,
                    deviceCommands = commands,
                    deviceDetailDeviceId = deviceId,
                    deviceDetailLoading = false,
                    deviceDetailError = null,
                )
            }
        }
    }

    fun submitGuardCommand(
        deviceId: String,
        command: String,
        reason: String,
        confirmationPhrase: String?,
        expiresInMinutes: Int,
    ) {
        val current = _state.value
        if (current.stage != AuthStage.Unlocked || current.operations.commandSubmitting) return
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) {
            updateOperations {
                it.copy(commandError = "Enter a reason of at least 3 characters.")
            }
            return
        }
        val requiredPhrase = typedConfirmationPhrase(command)
        val cleanPhrase = confirmationPhrase?.trim()?.takeIf { it.isNotEmpty() }
        if (requiredPhrase != null && cleanPhrase != requiredPhrase) {
            updateOperations {
                it.copy(commandError = "Type $requiredPhrase exactly to confirm this command.")
            }
            return
        }
        val prepared = operationsRepository.prepareGuardCommand(
            GuardCommandCreateRequestDto(
                deviceId = deviceId,
                command = command,
                reason = cleanReason,
                confirmationPhrase = if (requiredPhrase != null) cleanPhrase else null,
                expiresInMinutes = expiresInMinutes,
            ),
        )
        updateOperations {
            it.copy(
                commandSubmitting = true,
                commandError = null,
                commandReceipt = null,
                commandReceiptDeviceLabel = null,
            )
        }
        launchOperations(
            onError = { message ->
                pendingCommandStepUp = null
                updateOperations {
                    it.copy(commandSubmitting = false, commandError = message)
                }
            },
        ) {
            try {
                val receipt = operationsRepository.submitGuardCommand(prepared)
                onCommandSuccess(prepared.deviceId, receipt)
            } catch (error: StepUpRequiredException) {
                startCommandStepUp(prepared, error)
            }
        }
    }

    private suspend fun startCommandStepUp(
        prepared: PreparedGuardCommand,
        error: StepUpRequiredException,
    ) {
        val biometricStatus = BiometricManager.from(app)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (biometricStatus != BiometricManager.BIOMETRIC_SUCCESS) {
            pendingCommandStepUp = null
            updateOperations {
                it.copy(
                    commandSubmitting = false,
                    commandError = biometricMessage(biometricStatus),
                )
            }
            return
        }
        val signature = try {
            keyStore.createSignature()
        } catch (keyError: AdminKeyException) {
            pendingCommandStepUp = null
            updateOperations {
                it.copy(
                    commandSubmitting = false,
                    commandError = keyError.message ?: "Biometric signing key is unavailable.",
                )
            }
            return
        }
        pendingCommandStepUp = PendingCommandStepUp(
            prepared = prepared,
            challenge = error.challenge,
            deviceId = prepared.deviceId,
        )
        val request = BiometricRequest(
            id = nextBiometricId++,
            purpose = BiometricPurpose.COMMAND_STEP_UP,
            title = "Confirm Guardian command",
            subtitle = "Verify your identity to approve this command on the Guard device.",
            data = error.challenge.canonical.toByteArray(Charsets.UTF_8),
            signature = signature,
        )
        pendingBiometric = request
        if (_state.value.stage == AuthStage.Unlocked) {
            biometricChannel.send(request)
        } else {
            pendingBiometric = null
            pendingCommandStepUp = null
        }
    }

    private fun completeCommandStepUp(signatureBytes: ByteArray) {
        val pending = pendingCommandStepUp
        if (pending == null) {
            updateOperations {
                it.copy(
                    commandSubmitting = false,
                    commandError = "The command confirmation expired. Try again.",
                )
            }
            return
        }
        val encoded = Base64.encodeToString(signatureBytes, Base64.NO_WRAP)
        launchOperations(
            onError = { message ->
                pendingCommandStepUp = null
                updateOperations {
                    it.copy(commandSubmitting = false, commandError = message)
                }
            },
        ) {
            try {
                val receipt = operationsRepository.submitGuardCommand(
                    prepared = pending.prepared,
                    challengeId = pending.challenge.challengeId,
                    signatureBase64 = encoded,
                )
                pendingCommandStepUp = null
                onCommandSuccess(pending.deviceId, receipt)
            } catch (error: StepUpRequiredException) {
                pendingCommandStepUp = null
                val message = if (error.code == "step_up_replayed") {
                    "That confirmation was already used. Submit the command again to request a fresh challenge."
                } else {
                    error.message
                }
                updateOperations {
                    it.copy(commandSubmitting = false, commandError = message)
                }
            }
        }
    }

    private suspend fun onCommandSuccess(
        deviceId: String,
        receipt: com.aistudio.guardianai.admin.data.remote.GuardCommandReceiptDto,
    ) {
        pendingCommandStepUp = null
        val label = _state.value.operations.guardDevices
            .firstOrNull { it.id == deviceId }
            ?.label
            ?: "Guard device"
        if (_state.value.stage != AuthStage.Unlocked) return
        updateOperations {
            it.copy(
                commandSubmitting = false,
                commandError = null,
                commandReceipt = receipt,
                commandReceiptDeviceLabel = label,
                cancellingCommandId = null,
            )
        }
        try {
            val devices = operationsRepository.fetchGuardDevices()
            val events = operationsRepository.fetchGuardEvents(deviceId = deviceId, limit = 100)
            val commands = operationsRepository.fetchGuardCommands(deviceId = deviceId, limit = 100)
            val dashboard = operationsRepository.fetchDashboard()
            if (_state.value.stage != AuthStage.Unlocked) return
            updateOperations {
                it.copy(
                    guardDevices = devices,
                    guardLoaded = true,
                    guardError = null,
                    deviceEvents = events,
                    deviceCommands = commands,
                    deviceDetailDeviceId = deviceId,
                    deviceDetailLoading = false,
                    deviceDetailError = null,
                    dashboard = dashboard,
                    dashboardError = null,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: SessionExpiredException) {
            handleSessionExpired(error.message)
        } catch (_: Exception) {
        }
    }

    fun cancelGuardCommand(commandId: String, deviceId: String) {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.cancellingCommandId != null) return
        updateOperations { it.copy(cancellingCommandId = commandId, commandError = null) }
        launchOperations(
            onError = { message ->
                updateOperations { it.copy(cancellingCommandId = null, commandError = message) }
            },
        ) {
            val result = operationsRepository.cancelGuardCommand(commandId)
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations { ops ->
                ops.copy(
                    cancellingCommandId = null,
                    deviceCommands = ops.deviceCommands.map {
                        if (it.id == commandId) {
                            it.copy(status = result.status, lastError = "Cancelled by admin")
                        } else {
                            it
                        }
                    },
                )
            }
            refreshGuardSnapshot(deviceId)
        }
    }

    private suspend fun refreshGuardSnapshot(deviceId: String?) {
        val devices = optionalCall { operationsRepository.fetchGuardDevices() }
        val events = if (deviceId != null) {
            optionalCall { operationsRepository.fetchGuardEvents(deviceId = deviceId, limit = 100) }
        } else {
            null
        }
        val commands = if (deviceId != null) {
            optionalCall { operationsRepository.fetchGuardCommands(deviceId = deviceId, limit = 100) }
        } else {
            null
        }
        val dashboard = optionalCall { operationsRepository.fetchDashboard() }
        if (_state.value.stage != AuthStage.Unlocked) return
        updateOperations { ops ->
            ops.copy(
                guardDevices = devices ?: ops.guardDevices,
                guardLoaded = ops.guardLoaded || devices != null,
                guardError = if (devices != null) null else ops.guardError,
                deviceEvents = events ?: ops.deviceEvents,
                deviceCommands = commands ?: ops.deviceCommands,
                dashboard = dashboard ?: ops.dashboard,
                dashboardError = if (dashboard != null) null else ops.dashboardError,
                cancellingCommandId = null,
            )
        }
    }

    fun clearCommandFeedback() {
        updateOperations {
            it.copy(
                commandError = null,
                commandReceipt = null,
                commandReceiptDeviceLabel = null,
            )
        }
    }

    fun ensureUsersLoaded() {
        val ops = _state.value.operations
        if (_state.value.stage != AuthStage.Unlocked || ops.usersLoaded || ops.usersLoading) return
        loadUsersInternal(ops.usersIncludeDeleted)
    }

    fun refreshUsers() {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.usersLoading) return
        loadUsersInternal(_state.value.operations.usersIncludeDeleted)
    }

    fun setUsersIncludeDeleted(includeDeleted: Boolean) {
        val ops = _state.value.operations
        if (_state.value.stage != AuthStage.Unlocked || ops.usersLoading) return
        if (ops.usersIncludeDeleted == includeDeleted && ops.usersLoaded) return
        loadUsersInternal(includeDeleted)
    }

    private fun loadUsersInternal(includeDeleted: Boolean) {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.usersLoading) return
        updateOperations {
            it.copy(
                usersIncludeDeleted = includeDeleted,
                usersLoading = true,
                usersError = null,
            )
        }
        launchOperations(
            onError = { message ->
                updateOperations { it.copy(usersLoading = false, usersError = message) }
            },
        ) {
            val users = operationsRepository.fetchUsers(includeDeleted)
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    users = users,
                    usersLoading = false,
                    usersError = null,
                    usersLoaded = true,
                )
            }
        }
    }

    fun loadUserDetail(userId: String) {
        loadUserDetailInternal(userId, clearFeedback = true, clearExisting = true)
    }

    fun refreshUserDetail(userId: String) {
        loadUserDetailInternal(userId, clearFeedback = false, clearExisting = false)
    }

    private fun loadUserDetailInternal(
        userId: String,
        clearFeedback: Boolean,
        clearExisting: Boolean,
    ) {
        val current = _state.value
        if (current.stage != AuthStage.Unlocked || current.operations.userDetailLoading) return
        val sameUser = current.operations.userDetailUserId == userId
        updateOperations { ops ->
            ops.copy(
                userDetailUserId = userId,
                userDetailLoading = true,
                userDetailError = null,
                userDetail = if (clearExisting || !sameUser) null else ops.userDetail,
                userUsage = if (clearExisting || !sameUser) null else ops.userUsage,
                userSessions = if (clearExisting || !sameUser) emptyList() else ops.userSessions,
                userLoginHistory = if (clearExisting || !sameUser) {
                    emptyList()
                } else {
                    ops.userLoginHistory
                },
                userActionError = if (clearFeedback) null else ops.userActionError,
                userActionMessage = if (clearFeedback) null else ops.userActionMessage,
            )
        }
        launchOperations(
            onError = { message ->
                updateOperations {
                    it.copy(userDetailLoading = false, userDetailError = message)
                }
            },
        ) {
            val detail = operationsRepository.fetchUserDetail(userId)
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(userDetail = detail, userDetailLoading = false, userDetailError = null)
            }
            val usage = optionalCall { operationsRepository.fetchUserUsage(userId) }
            val sessions = optionalCall { operationsRepository.fetchUserSessions(userId) }
            val history = optionalCall { operationsRepository.fetchUserLoginHistory(userId) }
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    userUsage = usage,
                    userSessions = sessions?.sessions ?: emptyList(),
                    userLoginHistory = history ?: emptyList(),
                )
            }
        }
    }

    fun updateUserRole(userId: String, role: String) {
        runUserAction(
            userId = userId,
            onSuccessMessage = { "Role updated to ${roleLabel(it.role ?: role)}." },
        ) {
            operationsRepository.updateUserRole(userId, role)
        }
    }

    fun blockUser(userId: String, reason: String) {
        val cleanReason = reason.trim()
        if (cleanReason.length < 3) {
            updateOperations {
                it.copy(userActionError = "Enter a block reason of at least 3 characters.")
            }
            return
        }
        runUserAction(
            userId = userId,
            onSuccessMessage = { "User blocked and active sessions revoked." },
        ) {
            operationsRepository.blockUser(userId, cleanReason)
        }
    }

    fun unblockUser(userId: String) {
        runUserAction(
            userId = userId,
            onSuccessMessage = { "User unblocked." },
        ) {
            operationsRepository.unblockUser(userId)
        }
    }

    fun deleteUser(userId: String) {
        runUserAction(
            userId = userId,
            onSuccessMessage = { "User soft-deleted. Data is purged after 30 days unless restored." },
        ) {
            operationsRepository.deleteUser(userId)
        }
    }

    fun restoreUser(userId: String) {
        runUserAction(
            userId = userId,
            onSuccessMessage = { "User restored and active again." },
        ) {
            operationsRepository.restoreUser(userId)
        }
    }

    fun purgeUser(userId: String) {
        runUserAction(
            userId = userId,
            onSuccessMessage = { "User permanently purged." },
            clearDetailOnSuccess = true,
        ) {
            operationsRepository.purgeUser(userId)
        }
    }

    fun revokeUserSession(userId: String, sessionId: String) {
        runUserAction(
            userId = userId,
            onSuccessMessage = { result ->
                if (result.status == "already_revoked") {
                    "Session was already revoked."
                } else {
                    "Admin session revoked."
                }
            },
        ) {
            operationsRepository.revokeUserSession(userId, sessionId)
        }
    }

    fun revokeAllUserSessions(userId: String) {
        runUserAction(
            userId = userId,
            onSuccessMessage = { result ->
                val count = result.sessionsRevoked ?: 0
                "Revoked $count active session${if (count == 1) "" else "s"} and rotated the auth epoch."
            },
        ) {
            operationsRepository.revokeAllUserSessions(userId)
        }
    }

    fun clearUserFeedback() {
        updateOperations { it.copy(userActionError = null, userActionMessage = null) }
    }

    private fun runUserAction(
        userId: String,
        onSuccessMessage: (UserActionResponseDto) -> String,
        clearDetailOnSuccess: Boolean = false,
        block: suspend () -> UserActionResponseDto,
    ) {
        val current = _state.value
        if (current.stage != AuthStage.Unlocked || current.operations.userActionBusy) return
        updateOperations {
            it.copy(
                userActionBusy = true,
                userActionError = null,
                userActionMessage = null,
            )
        }
        launchOperations(
            onError = { message ->
                updateOperations {
                    it.copy(userActionBusy = false, userActionError = message)
                }
            },
        ) {
            val result = block()
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    userActionBusy = false,
                    userActionError = null,
                    userActionMessage = onSuccessMessage(result),
                    userDetail = if (clearDetailOnSuccess) null else it.userDetail,
                    userDetailUserId = if (clearDetailOnSuccess) null else it.userDetailUserId,
                    userUsage = if (clearDetailOnSuccess) null else it.userUsage,
                    userSessions = if (clearDetailOnSuccess) emptyList() else it.userSessions,
                    userLoginHistory = if (clearDetailOnSuccess) {
                        emptyList()
                    } else {
                        it.userLoginHistory
                    },
                )
            }
            val users = optionalCall {
                operationsRepository.fetchUsers(_state.value.operations.usersIncludeDeleted)
            }
            if (users != null && _state.value.stage == AuthStage.Unlocked) {
                updateOperations {
                    it.copy(
                        users = users,
                        usersLoaded = true,
                        usersError = null,
                    )
                }
            }
            if (!clearDetailOnSuccess) {
                reloadUserDetailData(userId)
            }
            val dashboard = optionalCall { operationsRepository.fetchDashboard() }
            if (dashboard != null && _state.value.stage == AuthStage.Unlocked) {
                updateOperations { it.copy(dashboard = dashboard, dashboardError = null) }
            }
        }
    }

    private suspend fun reloadUserDetailData(userId: String) {
        val detail = optionalCall { operationsRepository.fetchUserDetail(userId) } ?: return
        val usage = optionalCall { operationsRepository.fetchUserUsage(userId) }
        val sessions = optionalCall { operationsRepository.fetchUserSessions(userId) }
        val history = optionalCall { operationsRepository.fetchUserLoginHistory(userId) }
        if (_state.value.stage != AuthStage.Unlocked) return
        updateOperations {
            it.copy(
                userDetail = detail,
                userUsage = usage,
                userSessions = sessions?.sessions ?: emptyList(),
                userLoginHistory = history ?: emptyList(),
                userDetailLoading = false,
                userDetailError = null,
            )
        }
    }

    fun ensureIncidentsLoaded() {
        val ops = _state.value.operations
        if (_state.value.stage != AuthStage.Unlocked || ops.incidentsLoaded || ops.incidentsLoading) return
        loadIncidentsInternal(ops.incidentsStatusFilter)
    }

    fun refreshIncidents() {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.incidentsLoading) return
        loadIncidentsInternal(_state.value.operations.incidentsStatusFilter)
    }

    fun setIncidentStatusFilter(status: String?) {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.incidentsLoading) return
        loadIncidentsInternal(status)
    }

    private fun loadIncidentsInternal(status: String?) {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.incidentsLoading) return
        updateOperations {
            it.copy(
                incidentsStatusFilter = status,
                incidentsLoading = true,
                incidentsError = null,
            )
        }
        launchOperations(
            onError = { message ->
                updateOperations { it.copy(incidentsLoading = false, incidentsError = message) }
            },
        ) {
            val incidents = operationsRepository.fetchIncidents(status)
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    incidents = incidents,
                    incidentsLoading = false,
                    incidentsError = null,
                    incidentsLoaded = true,
                )
            }
        }
    }

    fun loadIncidentDetail(incidentId: String) {
        val current = _state.value
        if (current.stage != AuthStage.Unlocked || current.operations.incidentDetailLoading) return
        val sameIncident = current.operations.incidentDetailId == incidentId
        updateOperations {
            it.copy(
                incidentDetailId = incidentId,
                incidentDetailLoading = true,
                incidentDetailError = null,
                incidentDetail = if (sameIncident) it.incidentDetail else null,
                incidentReviewError = null,
                incidentReviewMessage = null,
            )
        }
        launchOperations(
            onError = { message ->
                updateOperations {
                    it.copy(incidentDetailLoading = false, incidentDetailError = message)
                }
            },
        ) {
            val detail = operationsRepository.fetchIncidentDetail(incidentId)
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    incidentDetail = detail,
                    incidentDetailLoading = false,
                    incidentDetailError = null,
                )
            }
        }
    }

    fun submitIncidentReview(incidentId: String, decision: String, notes: String) {
        val current = _state.value
        if (current.stage != AuthStage.Unlocked || current.operations.incidentReviewBusy) return
        val cleanNotes = notes.trim()
        if (cleanNotes.length < 3) {
            updateOperations {
                it.copy(incidentReviewError = "Enter reviewer notes of at least 3 characters.")
            }
            return
        }
        if (cleanNotes.length > 2000) {
            updateOperations {
                it.copy(incidentReviewError = "Reviewer notes must be 2000 characters or fewer.")
            }
            return
        }
        updateOperations {
            it.copy(
                incidentReviewBusy = true,
                incidentReviewError = null,
                incidentReviewMessage = null,
            )
        }
        launchOperations(
            onError = { message ->
                updateOperations {
                    it.copy(incidentReviewBusy = false, incidentReviewError = message)
                }
            },
        ) {
            val response = operationsRepository.reviewIncident(incidentId, decision, cleanNotes)
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            val message = buildString {
                append("Review saved: ")
                append(response.status.replace('_', ' '))
                append('.')
                response.disclaimer?.takeIf { it.isNotBlank() }?.let {
                    append(' ')
                    append(it)
                }
            }
            updateOperations { ops ->
                ops.copy(
                    incidentReviewBusy = false,
                    incidentReviewError = null,
                    incidentReviewMessage = message,
                    incidentDetail = ops.incidentDetail?.takeIf { it.id == incidentId }?.copy(
                        status = response.status,
                        reviewStatus = response.reviewStatus,
                        reviewerNotes = response.reviewerNotes,
                    ),
                )
            }
            val detail = optionalCall { operationsRepository.fetchIncidentDetail(incidentId) }
            if (detail != null && _state.value.stage == AuthStage.Unlocked) {
                updateOperations { it.copy(incidentDetail = detail) }
            }
            val incidents = optionalCall {
                operationsRepository.fetchIncidents(_state.value.operations.incidentsStatusFilter)
            }
            if (incidents != null && _state.value.stage == AuthStage.Unlocked) {
                updateOperations {
                    it.copy(
                        incidents = incidents,
                        incidentsLoaded = true,
                        incidentsError = null,
                    )
                }
            }
            val dashboard = optionalCall { operationsRepository.fetchDashboard() }
            if (dashboard != null && _state.value.stage == AuthStage.Unlocked) {
                updateOperations { it.copy(dashboard = dashboard, dashboardError = null) }
            }
        }
    }

    fun clearIncidentReviewFeedback() {
        updateOperations { it.copy(incidentReviewError = null, incidentReviewMessage = null) }
    }

    fun refreshLiveMap() {
        if (_state.value.stage != AuthStage.Unlocked || _state.value.operations.liveMapLoading) return
        updateOperations { it.copy(liveMapLoading = true, liveMapError = null) }
        launchOperations(
            onError = { message ->
                updateOperations { it.copy(liveMapLoading = false, liveMapError = message) }
            },
        ) {
            val liveMap = operationsRepository.fetchLiveMap()
            if (_state.value.stage != AuthStage.Unlocked) return@launchOperations
            updateOperations {
                it.copy(
                    liveMap = liveMap,
                    liveMapLoading = false,
                    liveMapError = null,
                )
            }
        }
    }

    private fun updateOperations(transform: (OperationsUiState) -> OperationsUiState) {
        _state.update { it.copy(operations = transform(it.operations)) }
    }

    private fun launchOperations(
        onError: (String) -> Unit,
        block: suspend () -> Unit,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: SessionExpiredException) {
                handleSessionExpired(error.message)
            } catch (error: AdminApiException) {
                onError(error.message)
            } catch (error: AdminKeyException) {
                onError(error.message ?: "Biometric signing key is unavailable.")
            } catch (error: Exception) {
                onError("Something went wrong (${error.javaClass.simpleName}). Try again.")
            }
        }
    }

    private suspend fun <T> optionalCall(block: suspend () -> T): T? = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: SessionExpiredException) {
        throw error
    } catch (_: Exception) {
        null
    }

    fun refreshPushStatus() {
        if (_state.value.pushBusy) return
        _state.update { it.copy(pushBusy = true, pushStatus = "Registering…") }
        viewModelScope.launch(Dispatchers.IO) {
            syncPushInternal()
        }
    }

    private suspend fun syncPushInternal() {
        val result = try {
            pushManager.syncRegistration()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            PushSyncResult.Failed("Push registration failed. Try again.")
        }
        val status = when (result) {
            PushSyncResult.Registered -> "Registered with Guardian push"
            PushSyncResult.NotConfigured -> "Firebase is not configured in this build"
            PushSyncResult.NotEnrolled -> "Device enrollment required"
            is PushSyncResult.Failed -> result.message
        }
        _state.update { it.copy(pushBusy = false, pushStatus = status) }
    }

    fun sendTestNotification() {
        val posted = notificationHelper.postTestNotification()
        _state.update {
            it.copy(
                testNotificationStatus = if (posted) {
                    "Test notification posted."
                } else {
                    "Notifications are disabled. Allow them in system settings first."
                },
            )
        }
    }

    fun clearTestNotificationStatus() {
        _state.update { it.copy(testNotificationStatus = null) }
    }

    fun notificationsEnabled(): Boolean = notificationHelper.notificationsEnabled()

    fun emergencyChannelHigh(): Boolean = notificationHelper.emergencyChannelHigh()

    fun lockNow() {
        if (_state.value.stage != AuthStage.Unlocked) return
        pendingBiometric = null
        pendingUnlockChallengeData = null
        pendingCommandStepUp = null
        backgroundedAtMillis = null
        _state.update {
            it.copy(
                stage = AuthStage.Locked,
                alerts = emptyList(),
                unreadAlerts = 0,
                alertsLoading = false,
                alertsError = null,
                busy = false,
                error = null,
                pendingAlertId = null,
                operations = OperationsUiState(),
            )
        }
    }

    fun onForegrounded() {
        val backgroundedAt = backgroundedAtMillis
        backgroundedAtMillis = null
        if (backgroundedAt == null || _state.value.stage != AuthStage.Unlocked) return
        val elapsed = SystemClock.elapsedRealtime() - backgroundedAt
        if (elapsed >= BACKGROUND_LOCK_THRESHOLD_MS) {
            lockNow()
        }
    }

    fun onBackgrounded() {
        if (_state.value.stage == AuthStage.Unlocked) {
            backgroundedAtMillis = SystemClock.elapsedRealtime()
        }
    }

    fun signOut() {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch(Dispatchers.IO) {
            cancelPendingSecureFlow()
            withTimeoutOrNull(5000) {
                runCatching { repository.logout() }
            }
            runCatching { repository.clearLocalSession() }
            pendingOpenAlerts = false
            backgroundedAtMillis = null
            val keySummary = runCatching { keyStore.existingSummary() }.getOrNull()
            _state.value = AdminUiState(
                stage = AuthStage.Login,
                session = null,
                keySummary = keySummary,
            )
        }
    }

    private fun cancelPendingSecureFlow() {
        pendingBiometric = null
        pendingUnlockChallengeData = null
        pendingCommandStepUp = null
        enrollmentStart = null
    }

    fun onNotificationOpened(alertId: String?) {
        if (!alertId.isNullOrBlank()) {
            _state.update { it.copy(pendingAlertId = alertId) }
        }
        if (_state.value.stage == AuthStage.Unlocked) {
            _state.update { it.copy(alertOpenRequests = it.alertOpenRequests + 1) }
        } else {
            pendingOpenAlerts = true
        }
    }

    fun consumePendingAlert() {
        _state.update { it.copy(pendingAlertId = null) }
    }

    private fun launchAction(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (error: CancellationException) {
                throw error
            } catch (error: SessionExpiredException) {
                handleSessionExpired(error.message)
            } catch (error: AdminApiException) {
                _state.update { it.copy(busy = false, error = error.message) }
            } catch (error: AdminKeyException) {
                _state.update { it.copy(busy = false, error = error.message) }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        busy = false,
                        error = "Something went wrong (${error.javaClass.simpleName}). Try again.",
                    )
                }
            }
        }
    }

    private suspend fun handleSessionExpired(message: String?) {
        cancelPendingSecureFlow()
        runCatching { sessionStore.clearSession() }
        _state.update {
            AdminUiState(
                stage = AuthStage.Login,
                session = null,
                error = message?.takeIf { text -> text.isNotBlank() }
                    ?: "Your admin session has expired. Sign in again.",
                keySummary = runCatching { keyStore.existingSummary() }.getOrNull(),
            )
        }
    }

    private fun buildUnlockChallenge(): String {
        val nonceBytes = ByteArray(32)
        SecureRandom().nextBytes(nonceBytes)
        val nonce = Base64.encodeToString(nonceBytes, Base64.NO_WRAP)
        val timestamp = System.currentTimeMillis() / 1000
        return "guardian-admin-unlock-v1\n$nonce\n$timestamp"
    }

    private fun biometricMessage(status: Int): String = when (status) {
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
            "Enroll a fingerprint or face in system settings before continuing."
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
            "This device does not have strong biometric hardware."
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
            "Biometric hardware is temporarily unavailable. Try again shortly."
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
            "Install the pending security update before using biometrics."
        else -> "Strong biometric authentication is required for Guardian Admin Control."
    }

    companion object {
        private const val BACKGROUND_LOCK_THRESHOLD_MS = 120_000L
    }
}
