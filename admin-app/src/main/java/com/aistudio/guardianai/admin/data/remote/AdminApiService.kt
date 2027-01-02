package com.aistudio.guardianai.admin.data.remote

import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface AdminApiService {
    @POST("api/v1/admin/auth/login")
    suspend fun login(@Body request: LoginRequest): Response<LoginResponse>

    @POST("api/v1/admin/auth/mfa/setup")
    suspend fun mfaSetup(@Body request: MfaTokenRequest): Response<MfaSetupResponse>

    @POST("api/v1/admin/auth/mfa/verify")
    suspend fun mfaVerify(@Body request: MfaVerifyRequest): Response<SessionPayload>

    @POST("api/v1/admin/auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): Response<SessionPayload>

    @POST("api/v1/admin/auth/logout")
    suspend fun logout(@Header("Authorization") authorization: String): Response<StatusResponse>

    @POST("api/v1/admin/auth/logout-all")
    suspend fun logoutAll(@Header("Authorization") authorization: String): Response<StatusResponse>

    @GET("api/v1/admin/auth/me")
    suspend fun me(@Header("Authorization") authorization: String): Response<MeResponse>

    @POST("api/v1/admin/auth/devices/enroll/start")
    suspend fun enrollStart(
        @Header("Authorization") authorization: String,
        @Body request: EnrollStartRequest,
    ): Response<EnrollStartResponse>

    @POST("api/v1/admin/auth/devices/enroll/complete")
    suspend fun enrollComplete(
        @Header("Authorization") authorization: String,
        @Body request: EnrollCompleteRequest,
    ): Response<EnrollCompleteResponse>

    @GET("api/v1/admin/auth/devices")
    suspend fun listDevices(
        @Header("Authorization") authorization: String,
    ): Response<DeviceListResponse>

    @POST("api/v1/admin/auth/devices/{recordId}/push-token")
    suspend fun registerPushToken(
        @Header("Authorization") authorization: String,
        @Path("recordId") recordId: String,
        @Body request: PushTokenRequest,
    ): Response<PushTokenResponse>

    @DELETE("api/v1/admin/auth/devices/{recordId}")
    suspend fun revokeDevice(
        @Header("Authorization") authorization: String,
        @Path("recordId") recordId: String,
    ): Response<RevokeDeviceResponse>

    @GET("api/v1/admin/alerts")
    suspend fun listAlerts(
        @Header("Authorization") authorization: String,
        @Query("limit") limit: Int = 50,
    ): Response<AlertListResponse>

    @POST("api/v1/admin/alerts/{alertId}/read")
    suspend fun markAlertRead(
        @Header("Authorization") authorization: String,
        @Path("alertId") alertId: String,
    ): Response<AdminAlertDto>

    @POST("api/v1/admin/alerts/read-all")
    suspend fun markAllAlertsRead(
        @Header("Authorization") authorization: String,
    ): Response<MarkAllAlertsResponse>

    @GET("api/v1/admin/dashboard")
    suspend fun getDashboard(
        @Header("Authorization") authorization: String,
    ): Response<DashboardResponseDto>

    @GET("api/v1/admin/guard/devices")
    suspend fun listGuardDevices(
        @Header("Authorization") authorization: String,
    ): Response<List<AdminGuardDeviceDto>>

    @GET("api/v1/admin/guard/live-map")
    suspend fun getLiveMap(
        @Header("Authorization") authorization: String,
    ): Response<LiveMapResponseDto>

    @GET("api/v1/admin/guard/events")
    suspend fun listGuardEvents(
        @Header("Authorization") authorization: String,
        @Query("device_id") deviceId: String? = null,
        @Query("severity") severity: String? = null,
        @Query("limit") limit: Int = 100,
    ): Response<List<GuardEventDto>>

    @GET("api/v1/admin/guard/commands")
    suspend fun listGuardCommands(
        @Header("Authorization") authorization: String,
        @Query("device_id") deviceId: String? = null,
        @Query("status") status: String? = null,
        @Query("command") command: String? = null,
        @Query("limit") limit: Int = 100,
    ): Response<List<GuardCommandDto>>

    @POST("api/v1/admin/guard/commands")
    suspend fun createGuardCommand(
        @Header("Authorization") authorization: String,
        @Body body: RequestBody,
        @Header("X-Admin-Device-Id") deviceId: String? = null,
        @Header("X-Admin-Step-Up") stepUp: String? = null,
    ): Response<GuardCommandReceiptDto>

    @POST("api/v1/admin/guard/commands/{commandId}/cancel")
    suspend fun cancelGuardCommand(
        @Header("Authorization") authorization: String,
        @Path("commandId") commandId: String,
    ): Response<GuardCommandCancelResponseDto>

    @GET("api/v1/admin/users")
    suspend fun listUsers(
        @Header("Authorization") authorization: String,
        @Query("include_deleted") includeDeleted: Boolean = false,
    ): Response<List<AdminUserDto>>

    @GET("api/v1/admin/users/{userId}")
    suspend fun getUserDetail(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
    ): Response<AdminUserDetailDto>

    @GET("api/v1/admin/users/{userId}/sessions")
    suspend fun getUserSessions(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
    ): Response<UserSessionsResponseDto>

    @DELETE("api/v1/admin/users/{userId}/sessions/{sessionId}")
    suspend fun revokeUserSession(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
        @Path("sessionId") sessionId: String,
    ): Response<UserActionResponseDto>

    @POST("api/v1/admin/users/{userId}/sessions/revoke-all")
    suspend fun revokeAllUserSessions(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
    ): Response<UserActionResponseDto>

    @GET("api/v1/admin/users/{userId}/login-history")
    suspend fun getUserLoginHistory(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
        @Query("limit") limit: Int = 50,
    ): Response<List<UserLoginHistoryDto>>

    @GET("api/v1/admin/users/{userId}/usage")
    suspend fun getUserUsage(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
        @Query("days") days: Int = 7,
    ): Response<AdminUserUsageDto>

    @PATCH("api/v1/admin/users/{userId}/role")
    suspend fun updateUserRole(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
        @Body request: RoleUpdateRequestDto,
    ): Response<UserActionResponseDto>

    @POST("api/v1/admin/users/{userId}/block")
    suspend fun blockUser(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
        @Body request: BlockUserRequestDto,
    ): Response<UserActionResponseDto>

    @POST("api/v1/admin/users/{userId}/unblock")
    suspend fun unblockUser(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
    ): Response<UserActionResponseDto>

    @DELETE("api/v1/admin/users/{userId}")
    suspend fun deleteUser(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
    ): Response<UserActionResponseDto>

    @POST("api/v1/admin/users/{userId}/restore")
    suspend fun restoreUser(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
    ): Response<UserActionResponseDto>

    @DELETE("api/v1/admin/users/{userId}/purge")
    suspend fun purgeUser(
        @Header("Authorization") authorization: String,
        @Path("userId") userId: String,
    ): Response<UserActionResponseDto>

    @GET("api/v1/admin/incidents")
    suspend fun listIncidents(
        @Header("Authorization") authorization: String,
        @Query("status") status: String? = null,
    ): Response<List<AdminIncidentDto>>

    @POST("api/v1/admin/incidents/{incidentId}/review")
    suspend fun reviewIncident(
        @Header("Authorization") authorization: String,
        @Path("incidentId") incidentId: String,
        @Body request: IncidentReviewRequestDto,
    ): Response<IncidentReviewResponseDto>

    @GET("api/v1/incidents/{incidentId}")
    suspend fun getIncidentDetail(
        @Header("Authorization") authorization: String,
        @Path("incidentId") incidentId: String,
    ): Response<IncidentDetailDto>
}
