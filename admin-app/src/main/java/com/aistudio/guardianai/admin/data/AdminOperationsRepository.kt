package com.aistudio.guardianai.admin.data

import com.aistudio.guardianai.admin.data.remote.AdminApiService
import com.aistudio.guardianai.admin.data.remote.AdminGuardDeviceDto
import com.aistudio.guardianai.admin.data.remote.AdminIncidentDto
import com.aistudio.guardianai.admin.data.remote.AdminUserDetailDto
import com.aistudio.guardianai.admin.data.remote.AdminUserDto
import com.aistudio.guardianai.admin.data.remote.AdminUserUsageDto
import com.aistudio.guardianai.admin.data.remote.BlockUserRequestDto
import com.aistudio.guardianai.admin.data.remote.DashboardResponseDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandCancelResponseDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandCreateRequestDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandReceiptDto
import com.aistudio.guardianai.admin.data.remote.GuardEventDto
import com.aistudio.guardianai.admin.data.remote.IncidentDetailDto
import com.aistudio.guardianai.admin.data.remote.IncidentReviewRequestDto
import com.aistudio.guardianai.admin.data.remote.IncidentReviewResponseDto
import com.aistudio.guardianai.admin.data.remote.LiveMapResponseDto
import com.aistudio.guardianai.admin.data.remote.RoleUpdateRequestDto
import com.aistudio.guardianai.admin.data.remote.StepUpChallengeDto
import com.aistudio.guardianai.admin.data.remote.UserActionResponseDto
import com.aistudio.guardianai.admin.data.remote.UserLoginHistoryDto
import com.aistudio.guardianai.admin.data.remote.UserSessionsResponseDto
import com.squareup.moshi.Moshi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

class StepUpRequiredException(
    val challenge: StepUpChallengeDto,
    val code: String? = null,
    message: String = "Biometric confirmation is required for this action.",
) : Exception(message)

class PreparedGuardCommand(
    val deviceId: String,
    val command: String,
    val bodyBytes: ByteArray,
)

class AdminOperationsRepository(
    private val api: AdminApiService,
    private val authRepository: AdminAuthRepository,
    private val sessionStore: AdminSessionStore,
    private val moshi: Moshi,
) {
    fun prepareGuardCommand(request: GuardCommandCreateRequestDto): PreparedGuardCommand {
        val json = moshi.adapter(GuardCommandCreateRequestDto::class.java).toJson(request)
        return PreparedGuardCommand(
            deviceId = request.deviceId,
            command = request.command,
            bodyBytes = json.toByteArray(Charsets.UTF_8),
        )
    }

    suspend fun submitGuardCommand(
        prepared: PreparedGuardCommand,
        challengeId: String? = null,
        signatureBase64: String? = null,
    ): GuardCommandReceiptDto {
        val localDeviceId = sessionStore.getOrCreateDeviceId()
        val assertion = if (challengeId != null && signatureBase64 != null) {
            "$challengeId.$signatureBase64"
        } else {
            null
        }
        val body = prepared.bodyBytes.toRequestBody(JSON_MEDIA_TYPE)
        return try {
            authRepository.authorizedRequest { auth ->
                api.createGuardCommand(
                    authorization = auth,
                    body = body,
                    deviceId = localDeviceId.takeIf { assertion != null },
                    stepUp = assertion,
                )
            }
        } catch (error: AdminApiException) {
            if (error.statusCode == 428 && error.stepUp != null) {
                throw StepUpRequiredException(
                    challenge = error.stepUp,
                    code = error.code,
                    message = error.message,
                )
            }
            throw error
        }
    }

    suspend fun cancelGuardCommand(commandId: String): GuardCommandCancelResponseDto =
        authRequest { auth -> api.cancelGuardCommand(auth, commandId) }

    suspend fun fetchDashboard(): DashboardResponseDto =
        authRequest { auth -> api.getDashboard(auth) }

    suspend fun fetchGuardDevices(): List<AdminGuardDeviceDto> =
        authRequest { auth -> api.listGuardDevices(auth) }

    suspend fun fetchLiveMap(): LiveMapResponseDto =
        authRequest { auth -> api.getLiveMap(auth) }

    suspend fun fetchGuardEvents(
        deviceId: String? = null,
        severity: String? = null,
        limit: Int = 100,
    ): List<GuardEventDto> = authRequest { auth ->
        api.listGuardEvents(auth, deviceId = deviceId, severity = severity, limit = limit)
    }

    suspend fun fetchGuardCommands(
        deviceId: String? = null,
        limit: Int = 100,
    ): List<GuardCommandDto> = authRequest { auth ->
        api.listGuardCommands(auth, deviceId = deviceId, limit = limit)
    }

    suspend fun fetchUsers(includeDeleted: Boolean): List<AdminUserDto> =
        authRequest { auth -> api.listUsers(auth, includeDeleted) }

    suspend fun fetchUserDetail(userId: String): AdminUserDetailDto =
        authRequest { auth -> api.getUserDetail(auth, userId) }

    suspend fun fetchUserSessions(userId: String): UserSessionsResponseDto =
        authRequest { auth -> api.getUserSessions(auth, userId) }

    suspend fun fetchUserLoginHistory(userId: String): List<UserLoginHistoryDto> =
        authRequest { auth -> api.getUserLoginHistory(auth, userId) }

    suspend fun fetchUserUsage(userId: String, days: Int = 7): AdminUserUsageDto =
        authRequest { auth -> api.getUserUsage(auth, userId, days) }

    suspend fun updateUserRole(
        userId: String,
        role: String,
        isActive: Boolean? = null,
    ): UserActionResponseDto = authRequest { auth ->
        api.updateUserRole(auth, userId, RoleUpdateRequestDto(role = role, isActive = isActive))
    }

    suspend fun blockUser(userId: String, reason: String): UserActionResponseDto =
        authRequest { auth -> api.blockUser(auth, userId, BlockUserRequestDto(reason)) }

    suspend fun unblockUser(userId: String): UserActionResponseDto =
        authRequest { auth -> api.unblockUser(auth, userId) }

    suspend fun deleteUser(userId: String): UserActionResponseDto =
        authRequest { auth -> api.deleteUser(auth, userId) }

    suspend fun restoreUser(userId: String): UserActionResponseDto =
        authRequest { auth -> api.restoreUser(auth, userId) }

    suspend fun purgeUser(userId: String): UserActionResponseDto =
        authRequest { auth -> api.purgeUser(auth, userId) }

    suspend fun revokeUserSession(userId: String, sessionId: String): UserActionResponseDto =
        authRequest { auth -> api.revokeUserSession(auth, userId, sessionId) }

    suspend fun revokeAllUserSessions(userId: String): UserActionResponseDto =
        authRequest { auth -> api.revokeAllUserSessions(auth, userId) }

    suspend fun fetchIncidents(status: String? = null): List<AdminIncidentDto> =
        authRequest { auth -> api.listIncidents(auth, status) }

    suspend fun fetchIncidentDetail(incidentId: String): IncidentDetailDto =
        authRequest { auth -> api.getIncidentDetail(auth, incidentId) }

    suspend fun reviewIncident(
        incidentId: String,
        decision: String,
        notes: String,
    ): IncidentReviewResponseDto = authRequest { auth ->
        api.reviewIncident(auth, incidentId, IncidentReviewRequestDto(decision, notes))
    }

    private suspend fun <T> authRequest(block: suspend (String) -> retrofit2.Response<T>): T =
        authRepository.authorizedRequest(block)

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
