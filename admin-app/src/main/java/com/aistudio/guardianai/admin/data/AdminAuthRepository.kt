package com.aistudio.guardianai.admin.data

import android.os.Build
import com.aistudio.guardianai.admin.BuildConfig
import com.aistudio.guardianai.admin.data.remote.AdminAlertDto
import com.aistudio.guardianai.admin.data.remote.AdminApiService
import com.aistudio.guardianai.admin.data.remote.AdminDeviceDto
import com.aistudio.guardianai.admin.data.remote.AdminSessionPayload
import com.aistudio.guardianai.admin.data.remote.AlertListResponse
import com.aistudio.guardianai.admin.data.remote.ApiError
import com.aistudio.guardianai.admin.data.remote.EnrollCompleteRequest
import com.aistudio.guardianai.admin.data.remote.EnrollStartRequest
import com.aistudio.guardianai.admin.data.remote.LoginRequest
import com.aistudio.guardianai.admin.data.remote.LoginResponse
import com.aistudio.guardianai.admin.data.remote.MarkAllAlertsResponse
import com.aistudio.guardianai.admin.data.remote.MeResponse
import com.aistudio.guardianai.admin.data.remote.MfaSetupResponse
import com.aistudio.guardianai.admin.data.remote.MfaTokenRequest
import com.aistudio.guardianai.admin.data.remote.MfaVerifyRequest
import com.aistudio.guardianai.admin.data.remote.PushTokenRequest
import com.aistudio.guardianai.admin.data.remote.RefreshRequest
import com.aistudio.guardianai.admin.data.remote.SessionPayload
import com.aistudio.guardianai.admin.data.remote.StepUpChallengeDto
import com.aistudio.guardianai.admin.data.remote.toSession
import com.aistudio.guardianai.admin.security.KeySummary
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.max

class SessionExpiredException(
    message: String = "Your admin session has expired. Sign in again.",
) : Exception(message)

class AdminApiException(
    val statusCode: Int,
    override val message: String,
    val code: String? = null,
    val stepUp: StepUpChallengeDto? = null,
) : Exception(message)

class DeviceAlreadyEnrolledException(val recordId: String) : Exception()

sealed interface LoginOutcome {
    data class MfaRequired(
        val email: String,
        val mfaToken: String,
        val setupRequired: Boolean,
    ) : LoginOutcome

    data class Authenticated(
        val session: AdminSession,
        val recoveryCodes: List<String>?,
    ) : LoginOutcome
}

data class IssuedSession(
    val session: AdminSession,
    val recoveryCodes: List<String>?,
)

data class EnrollmentStart(
    val deviceId: String,
    val canonical: String,
    val recordId: String,
)

data class MeSnapshot(
    val me: MeResponse,
    val session: AdminSession,
)

class AdminAuthRepository(
    private val api: AdminApiService,
    private val sessionStore: AdminSessionStore,
    private val moshi: Moshi,
) {
    private val refreshMutex = Mutex()

    suspend fun login(email: String, password: String): LoginOutcome {
        val cleanEmail = email.trim()
        val response = execute { api.login(LoginRequest(email = cleanEmail, password = password)) }
        response.toPayload()?.let { payload ->
            val session = persistIssuedSession(payload, cleanEmail)
            return LoginOutcome.Authenticated(session, payload.recoveryCodes)
        }
        val mfaToken = response.mfaToken
            ?: throw AdminApiException(500, "Unexpected login response from the server.")
        return LoginOutcome.MfaRequired(
            email = cleanEmail,
            mfaToken = mfaToken,
            setupRequired = response.setupRequired,
        )
    }

    suspend fun setupMfa(mfaToken: String): MfaSetupResponse =
        execute { api.mfaSetup(MfaTokenRequest(mfaToken)) }

    suspend fun verifyMfa(
        mfaToken: String,
        totpCode: String? = null,
        recoveryCode: String? = null,
    ): IssuedSession {
        val deviceId = sessionStore.getOrCreateDeviceId()
        val payload = execute {
            api.mfaVerify(
                MfaVerifyRequest(
                    mfaToken = mfaToken,
                    totpCode = totpCode?.trim()?.takeIf { it.isNotEmpty() },
                    recoveryCode = recoveryCode?.trim()?.takeIf { it.isNotEmpty() },
                    deviceId = deviceId,
                ),
            )
        }
        val session = persistIssuedSession(payload.toSession(payload.email), payload.email)
        return IssuedSession(session = session, recoveryCodes = payload.recoveryCodes)
    }

    suspend fun startEnrollment(keySummary: KeySummary): EnrollmentStart {
        val deviceId = sessionStore.getOrCreateDeviceId()
        val label = "${Build.MANUFACTURER.trim()} ${Build.MODEL.trim()}"
            .trim()
            .ifBlank { "Android device" }
            .take(120)
        val request = EnrollStartRequest(
            deviceId = deviceId,
            label = label,
            platform = "android",
            hardwareBacked = keySummary.hardwareBacked,
            strongbox = keySummary.strongbox,
            appVersion = BuildConfig.VERSION_NAME.take(32),
        )
        return try {
            val started = authorized { auth -> api.enrollStart(auth, request) }
            EnrollmentStart(
                deviceId = deviceId,
                canonical = started.canonical,
                recordId = started.deviceRecordId,
            )
        } catch (error: AdminApiException) {
            if (error.statusCode == 409) {
                val existing = reconcileActiveDevice()
                if (existing != null) throw DeviceAlreadyEnrolledException(existing)
            }
            throw error
        }
    }

    suspend fun completeEnrollment(
        start: EnrollmentStart,
        publicKeyPem: String,
        signatureBase64: String,
        attestationSummary: Map<String, Any?>,
    ): AdminSession {
        val result = authorized { auth ->
            api.enrollComplete(
                auth,
                EnrollCompleteRequest(
                    deviceId = start.deviceId,
                    publicKeyPem = publicKeyPem,
                    signature = signatureBase64,
                    attestationSummary = attestationSummary,
                ),
            )
        }
        val existing = currentSessionOrThrow()
        val recordId = result.device?.id ?: start.recordId
        val updated = existing.copy(
            deviceRecordId = recordId,
            deviceEnrolled = true,
        )
        sessionStore.saveSession(updated)
        return updated
    }

    suspend fun reconcileActiveDevice(): String? {
        val deviceId = sessionStore.getOrCreateDeviceId()
        val devices = authorized { auth -> api.listDevices(auth) }.devices
        val matched = devices.firstOrNull {
            it.deviceId == deviceId && it.status == "active"
        } ?: return null
        val existing = currentSessionOrThrow()
        sessionStore.saveSession(
            existing.copy(deviceRecordId = matched.id, deviceEnrolled = true),
        )
        return matched.id
    }

    suspend fun revokeDevice(recordId: String) {
        try {
            authorized { auth -> api.revokeDevice(auth, recordId) }
        } catch (error: AdminApiException) {
            if (error.statusCode != 404) throw error
        }
    }

    suspend fun registerPushToken(recordId: String, token: String): AdminDeviceDto? {
        val response = authorized { auth ->
            api.registerPushToken(
                auth,
                recordId,
                PushTokenRequest(
                    fcmToken = token,
                    pushEnabled = true,
                    notifyCategories = null,
                ),
            )
        }
        return response.device
    }

    suspend fun markPushRegistered(recordId: String) {
        val existing = sessionStore.readSession() ?: return
        if (existing.deviceRecordId == recordId && !existing.pushRegistered) {
            sessionStore.saveSession(existing.copy(pushRegistered = true))
        }
    }

    suspend fun fetchMeAndSyncSession(): MeSnapshot {
        val me = authorized { auth -> api.me(auth) }
        val existing = currentSessionOrThrow()
        val localDeviceId = sessionStore.getOrCreateDeviceId()
        val matched = me.devices.firstOrNull {
            it.deviceId == localDeviceId && it.status == "active"
        }
        val updated = existing.copy(
            email = me.email.ifBlank { existing.email },
            fullName = me.fullName ?: existing.fullName,
            role = me.role,
            preferredLanguage = me.preferredLanguage ?: existing.preferredLanguage,
            deviceRecordId = matched?.id ?: existing.deviceRecordId,
            deviceEnrolled = matched != null || existing.deviceEnrolled,
        )
        sessionStore.saveSession(updated)
        return MeSnapshot(me = me, session = updated)
    }

    suspend fun <T> authorizedRequest(block: suspend (String) -> Response<T>): T =
        authorized(block)

    suspend fun listAlerts(): AlertListResponse =
        authorized { auth -> api.listAlerts(auth, limit = 50) }

    suspend fun markAlertRead(alertId: String): AdminAlertDto =
        authorized { auth -> api.markAlertRead(auth, alertId) }

    suspend fun markAllAlertsRead(): MarkAllAlertsResponse =
        authorized { auth -> api.markAllAlertsRead(auth) }

    suspend fun logout() {
        try {
            val session = ensureFreshSession()
            api.logout("Bearer ${session.accessToken}")
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
        } finally {
            sessionStore.clearSession()
        }
    }

    suspend fun clearLocalSession() {
        sessionStore.clearSession()
    }

    private suspend fun persistIssuedSession(
        payload: AdminSessionPayload,
        fallbackEmail: String,
    ): AdminSession {
        val deviceId = sessionStore.getOrCreateDeviceId()
        val recordId = discoverDeviceRecord(payload.accessToken, deviceId)
        val email = payload.email.ifBlank { fallbackEmail }
        val session = AdminSession(
            accessToken = payload.accessToken,
            refreshToken = payload.refreshToken,
            expiresAtEpochSeconds = nowEpochSeconds() + max(30, payload.expiresIn),
            sessionId = payload.sessionId,
            userId = payload.userId,
            email = email,
            fullName = payload.fullName ?: email,
            role = payload.role,
            preferredLanguage = payload.preferredLanguage ?: "en",
            deviceRecordId = recordId,
            deviceEnrolled = recordId != null,
            pushRegistered = false,
        )
        sessionStore.saveSession(session)
        return session
    }

    private suspend fun discoverDeviceRecord(accessToken: String, deviceId: String): String? {
        return try {
            val devices = execute { api.listDevices("Bearer $accessToken") }.devices
            devices.firstOrNull { it.deviceId == deviceId && it.status == "active" }?.id
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun currentSessionOrThrow(): AdminSession =
        sessionStore.readSession() ?: throw SessionExpiredException()

    private fun isExpiring(session: AdminSession): Boolean =
        session.expiresAtEpochSeconds <= nowEpochSeconds() + 30

    private suspend fun ensureFreshSession(): AdminSession {
        val existing = currentSessionOrThrow()
        if (!isExpiring(existing)) return existing
        return refreshMutex.withLock {
            val latest = currentSessionOrThrow()
            if (!isExpiring(latest)) latest else refreshLocked(latest)
        }
    }

    private suspend fun refreshLocked(existing: AdminSession): AdminSession {
        val payload = try {
            execute { api.refresh(RefreshRequest(existing.refreshToken)) }
        } catch (error: AdminApiException) {
            if (error.statusCode in setOf(400, 401, 403)) {
                sessionStore.clearSession()
                throw SessionExpiredException()
            }
            throw error
        }
        val updated = existing.copy(
            accessToken = payload.accessToken,
            refreshToken = payload.refreshToken,
            expiresAtEpochSeconds = nowEpochSeconds() + max(30, payload.expiresIn),
            sessionId = payload.sessionId,
            userId = payload.userId,
            email = payload.email.ifBlank { existing.email },
            fullName = payload.fullName ?: existing.fullName,
            role = payload.role,
            preferredLanguage = payload.preferredLanguage ?: existing.preferredLanguage,
        )
        sessionStore.saveSession(updated)
        return updated
    }

    private suspend fun <T> authorized(block: suspend (String) -> Response<T>): T {
        val session = ensureFreshSession()
        val first = try {
            block("Bearer ${session.accessToken}")
        } catch (error: IOException) {
            throw networkError()
        }
        if (first.code() == 401) {
            val refreshed = refreshMutex.withLock {
                val latest = currentSessionOrThrow()
                if (latest.accessToken != session.accessToken) {
                    latest
                } else {
                    refreshLocked(latest)
                }
            }
            val retry = try {
                block("Bearer ${refreshed.accessToken}")
            } catch (error: IOException) {
                throw networkError()
            }
            if (!retry.isSuccessful) throw parseError(retry)
            return retry.body() ?: throw emptyResponse(retry.code())
        }
        if (!first.isSuccessful) throw parseError(first)
        return first.body() ?: throw emptyResponse(first.code())
    }

    private suspend fun <T> execute(block: suspend () -> Response<T>): T {
        val response = try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            throw networkError()
        }
        if (!response.isSuccessful) throw parseError(response)
        return response.body() ?: throw emptyResponse(response.code())
    }

    private fun parseError(response: Response<*>): AdminApiException {
        val raw = runCatching { response.errorBody()?.string() }.getOrNull()
        val detail = raw?.let {
            runCatching { moshi.adapter(ApiError::class.java).fromJson(it)?.detail }.getOrNull()
        }
        val detailMap = detail as? Map<*, *>
        val code = (detailMap?.get("code") as? String)?.takeIf { it.isNotBlank() }
        val stepUpRaw = detailMap?.get("step_up")
        val stepUp = stepUpRaw?.let { value ->
            runCatching {
                moshi.adapter(StepUpChallengeDto::class.java).fromJsonValue(value)
            }.getOrNull()
        }
        val message = extractDetailMessage(detail)
            ?: defaultMessageFor(response.code())
        return AdminApiException(
            statusCode = response.code(),
            message = message,
            code = code,
            stepUp = stepUp,
        )
    }

    private fun extractDetailMessage(detail: Any?): String? = when (detail) {
        is String -> detail.takeIf { it.isNotBlank() }
        is Map<*, *> -> (detail["msg"] ?: detail["message"]) as? String
        is List<*> -> detail.asSequence()
            .mapNotNull { item ->
                val map = item as? Map<*, *> ?: return@mapNotNull null
                val msg = map["msg"] as? String
                val loc = (map["loc"] as? List<*>)?.joinToString(".") { it.toString() }
                when {
                    msg.isNullOrBlank() -> null
                    loc.isNullOrBlank() -> msg
                    else -> "$loc: $msg"
                }
            }
            .firstOrNull()
        else -> null
    }

    private fun defaultMessageFor(code: Int): String = when (code) {
        400 -> "The request could not be completed."
        401 -> "Your credentials or session were not accepted."
        403 -> "Your admin role does not permit this action."
        404 -> "The requested resource was not found."
        409 -> "That action conflicts with the current state."
        422 -> "Please check the submitted information."
        428 -> "Biometric confirmation is required for this action."
        429 -> "Too many attempts. Wait a moment and try again."
        in 500..599 -> "The Guardian server is temporarily unavailable."
        else -> "Request failed (HTTP $code)."
    }

    private fun networkError(): AdminApiException = AdminApiException(
        0,
        "Cannot reach the Guardian server. Check your connection and try again.",
    )

    private fun emptyResponse(code: Int): AdminApiException =
        AdminApiException(code, "The server returned an empty response.")

    private fun nowEpochSeconds(): Long = TimeUnit.MILLISECONDS.toSeconds(System.currentTimeMillis())

    private fun LoginResponse.toPayload(): AdminSessionPayload? {
        val access = accessToken ?: return null
        val refresh = refreshToken ?: return null
        val sessionId = sessionId ?: return null
        val userId = userId ?: return null
        val role = role ?: return null
        return AdminSessionPayload(
            accessToken = access,
            refreshToken = refresh,
            expiresIn = expiresIn ?: 900,
            sessionId = sessionId,
            userId = userId,
            email = email.orEmpty(),
            fullName = fullName ?: email.orEmpty(),
            role = role,
            preferredLanguage = preferredLanguage ?: "en",
            recoveryCodes = recoveryCodes,
        )
    }
}
