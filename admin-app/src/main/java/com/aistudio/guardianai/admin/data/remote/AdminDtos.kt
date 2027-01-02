package com.aistudio.guardianai.admin.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ApiError(
    @param:Json(name = "detail") val detail: Any? = null,
)

@JsonClass(generateAdapter = true)
data class LoginRequest(
    @param:Json(name = "email") val email: String,
    @param:Json(name = "password") val password: String,
)

@JsonClass(generateAdapter = true)
data class LoginResponse(
    @param:Json(name = "mfa_required") val mfaRequired: Boolean = false,
    @param:Json(name = "totp_enrolled") val totpEnrolled: Boolean? = null,
    @param:Json(name = "setup_required") val setupRequired: Boolean = false,
    @param:Json(name = "mfa_token") val mfaToken: String? = null,
    @param:Json(name = "expires_in") val expiresIn: Int? = null,
    @param:Json(name = "access_token") val accessToken: String? = null,
    @param:Json(name = "refresh_token") val refreshToken: String? = null,
    @param:Json(name = "token_type") val tokenType: String? = null,
    @param:Json(name = "session_id") val sessionId: String? = null,
    @param:Json(name = "user_id") val userId: String? = null,
    @param:Json(name = "email") val email: String? = null,
    @param:Json(name = "full_name") val fullName: String? = null,
    @param:Json(name = "role") val role: String? = null,
    @param:Json(name = "preferred_language") val preferredLanguage: String? = null,
    @param:Json(name = "mfa_method") val mfaMethod: String? = null,
    @param:Json(name = "recovery_codes") val recoveryCodes: List<String>? = null,
    @param:Json(name = "device_enrollment_required") val deviceEnrollmentRequired: Boolean? = null,
    @param:Json(name = "session") val session: SessionInfo? = null,
)

@JsonClass(generateAdapter = true)
data class SessionInfo(
    @param:Json(name = "id") val id: String,
    @param:Json(name = "admin_device_id") val adminDeviceId: String? = null,
    @param:Json(name = "ip") val ip: String? = null,
    @param:Json(name = "user_agent") val userAgent: String? = null,
    @param:Json(name = "created_at") val createdAt: String? = null,
    @param:Json(name = "last_used_at") val lastUsedAt: String? = null,
    @param:Json(name = "idle_expires_at") val idleExpiresAt: String? = null,
    @param:Json(name = "absolute_expires_at") val absoluteExpiresAt: String? = null,
    @param:Json(name = "revoked_at") val revokedAt: String? = null,
    @param:Json(name = "revoked_reason") val revokedReason: String? = null,
    @param:Json(name = "is_current") val isCurrent: Boolean = false,
    @param:Json(name = "is_active") val isActive: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class MfaTokenRequest(
    @param:Json(name = "mfa_token") val mfaToken: String,
)

@JsonClass(generateAdapter = true)
data class MfaSetupResponse(
    @param:Json(name = "secret") val secret: String,
    @param:Json(name = "otpauth_uri") val otpauthUri: String,
    @param:Json(name = "algorithm") val algorithm: String = "SHA1",
    @param:Json(name = "digits") val digits: Int = 6,
    @param:Json(name = "period") val period: Int = 30,
    @param:Json(name = "issuer") val issuer: String = "Guardian Admin",
    @param:Json(name = "account") val account: String = "",
    @param:Json(name = "message") val message: String = "",
)

@JsonClass(generateAdapter = true)
data class MfaVerifyRequest(
    @param:Json(name = "mfa_token") val mfaToken: String,
    @param:Json(name = "totp_code") val totpCode: String? = null,
    @param:Json(name = "recovery_code") val recoveryCode: String? = null,
    @param:Json(name = "device_id") val deviceId: String? = null,
)

@JsonClass(generateAdapter = true)
data class RefreshRequest(
    @param:Json(name = "refresh_token") val refreshToken: String,
)

@JsonClass(generateAdapter = true)
data class SessionPayload(
    @param:Json(name = "access_token") val accessToken: String,
    @param:Json(name = "refresh_token") val refreshToken: String,
    @param:Json(name = "token_type") val tokenType: String? = null,
    @param:Json(name = "expires_in") val expiresIn: Int = 900,
    @param:Json(name = "session_id") val sessionId: String,
    @param:Json(name = "user_id") val userId: String,
    @param:Json(name = "email") val email: String,
    @param:Json(name = "full_name") val fullName: String? = null,
    @param:Json(name = "role") val role: String,
    @param:Json(name = "preferred_language") val preferredLanguage: String? = null,
    @param:Json(name = "mfa_method") val mfaMethod: String? = null,
    @param:Json(name = "recovery_codes") val recoveryCodes: List<String>? = null,
    @param:Json(name = "device_enrollment_required") val deviceEnrollmentRequired: Boolean = false,
    @param:Json(name = "session") val session: SessionInfo? = null,
)

@JsonClass(generateAdapter = true)
data class StatusResponse(
    @param:Json(name = "status") val status: String? = null,
    @param:Json(name = "session_id") val sessionId: String? = null,
    @param:Json(name = "sessions_revoked") val sessionsRevoked: Int? = null,
)

@JsonClass(generateAdapter = true)
data class MeResponse(
    @param:Json(name = "user_id") val userId: String,
    @param:Json(name = "email") val email: String,
    @param:Json(name = "full_name") val fullName: String? = null,
    @param:Json(name = "role") val role: String,
    @param:Json(name = "preferred_language") val preferredLanguage: String? = null,
    @param:Json(name = "must_change_password") val mustChangePassword: Boolean = false,
    @param:Json(name = "mfa_enrolled") val mfaEnrolled: Boolean = false,
    @param:Json(name = "mfa_confirmed_at") val mfaConfirmedAt: String? = null,
    @param:Json(name = "recovery_codes_remaining") val recoveryCodesRemaining: Int = 0,
    @param:Json(name = "active_sessions") val activeSessions: Int = 0,
    @param:Json(name = "active_admin_devices") val activeAdminDevices: Int = 0,
    @param:Json(name = "device_enrollment_required") val deviceEnrollmentRequired: Boolean = false,
    @param:Json(name = "current_session") val currentSession: SessionInfo? = null,
    @param:Json(name = "devices") val devices: List<AdminDeviceDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class AdminDeviceDto(
    @param:Json(name = "id") val id: String,
    @param:Json(name = "device_id") val deviceId: String,
    @param:Json(name = "label") val label: String? = null,
    @param:Json(name = "platform") val platform: String? = null,
    @param:Json(name = "status") val status: String = "active",
    @param:Json(name = "key_algorithm") val keyAlgorithm: String? = null,
    @param:Json(name = "hardware_backed") val hardwareBacked: Boolean = false,
    @param:Json(name = "strongbox") val strongbox: Boolean = false,
    @param:Json(name = "attestation_summary") val attestationSummary: Map<String, Any?> = emptyMap(),
    @param:Json(name = "approved_at") val approvedAt: String? = null,
    @param:Json(name = "push_enabled") val pushEnabled: Boolean = false,
    @param:Json(name = "notify_categories") val notifyCategories: List<String> = emptyList(),
    @param:Json(name = "push_token_registered") val pushTokenRegistered: Boolean = false,
    @param:Json(name = "last_used_at") val lastUsedAt: String? = null,
    @param:Json(name = "revoked_at") val revokedAt: String? = null,
    @param:Json(name = "revoked_reason") val revokedReason: String? = null,
    @param:Json(name = "created_at") val createdAt: String? = null,
    @param:Json(name = "updated_at") val updatedAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class DeviceListResponse(
    @param:Json(name = "devices") val devices: List<AdminDeviceDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class EnrollStartRequest(
    @param:Json(name = "device_id") val deviceId: String,
    @param:Json(name = "label") val label: String,
    @param:Json(name = "platform") val platform: String = "android",
    @param:Json(name = "hardware_backed") val hardwareBacked: Boolean,
    @param:Json(name = "strongbox") val strongbox: Boolean,
    @param:Json(name = "app_version") val appVersion: String,
)

@JsonClass(generateAdapter = true)
data class EnrollStartResponse(
    @param:Json(name = "device_record_id") val deviceRecordId: String,
    @param:Json(name = "device_id") val deviceId: String,
    @param:Json(name = "enrollment_id") val enrollmentId: String? = null,
    @param:Json(name = "canonical") val canonical: String,
    @param:Json(name = "algorithm") val algorithm: String = "ES256",
    @param:Json(name = "signature_encoding") val signatureEncoding: String = "base64",
    @param:Json(name = "expires_at") val expiresAt: String? = null,
    @param:Json(name = "expires_in") val expiresIn: Int = 0,
)

@JsonClass(generateAdapter = true)
data class EnrollCompleteRequest(
    @param:Json(name = "device_id") val deviceId: String,
    @param:Json(name = "public_key_pem") val publicKeyPem: String,
    @param:Json(name = "signature") val signature: String,
    @param:Json(name = "attestation_summary") val attestationSummary: Map<String, Any?>,
)

@JsonClass(generateAdapter = true)
data class EnrollCompleteResponse(
    @param:Json(name = "status") val status: String? = null,
    @param:Json(name = "session_bound") val sessionBound: Boolean = false,
    @param:Json(name = "device") val device: AdminDeviceDto? = null,
)

@JsonClass(generateAdapter = true)
data class PushTokenRequest(
    @param:Json(name = "fcm_token") val fcmToken: String,
    @param:Json(name = "push_enabled") val pushEnabled: Boolean = true,
    @param:Json(name = "notify_categories") val notifyCategories: List<String>? = null,
)

@JsonClass(generateAdapter = true)
data class PushTokenResponse(
    @param:Json(name = "device") val device: AdminDeviceDto? = null,
)

@JsonClass(generateAdapter = true)
data class RevokeDeviceResponse(
    @param:Json(name = "status") val status: String? = null,
    @param:Json(name = "sessions_revoked") val sessionsRevoked: Int? = null,
    @param:Json(name = "device") val device: AdminDeviceDto? = null,
)

@JsonClass(generateAdapter = true)
data class AdminAlertDto(
    @param:Json(name = "id") val id: String,
    @param:Json(name = "category") val category: String = "general",
    @param:Json(name = "severity") val severity: String = "info",
    @param:Json(name = "title") val title: String = "",
    @param:Json(name = "message") val message: String = "",
    @param:Json(name = "resource_type") val resourceType: String? = null,
    @param:Json(name = "resource_id") val resourceId: String? = null,
    @param:Json(name = "details") val details: Map<String, Any?> = emptyMap(),
    @param:Json(name = "created_at") val createdAt: String? = null,
    @param:Json(name = "read_at") val readAt: String? = null,
    @param:Json(name = "read_by_user_id") val readByUserId: String? = null,
    @param:Json(name = "is_read") val isRead: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class AlertListResponse(
    @param:Json(name = "items") val items: List<AdminAlertDto> = emptyList(),
    @param:Json(name = "unread") val unread: Int = 0,
)

@JsonClass(generateAdapter = true)
data class MarkAllAlertsResponse(
    @param:Json(name = "marked_read") val markedRead: Int = 0,
    @param:Json(name = "items") val items: List<AdminAlertDto> = emptyList(),
    @param:Json(name = "unread") val unread: Int = 0,
)

@JsonClass(generateAdapter = true)
data class StepUpChallengeDto(
    @param:Json(name = "challenge_id") val challengeId: String,
    @param:Json(name = "canonical") val canonical: String,
    @param:Json(name = "nonce") val nonce: String? = null,
    @param:Json(name = "action") val action: String? = null,
    @param:Json(name = "target") val target: String? = null,
    @param:Json(name = "body_sha256") val bodySha256: String? = null,
    @param:Json(name = "algorithm") val algorithm: String = "ES256",
    @param:Json(name = "expires_at") val expiresAt: String? = null,
    @param:Json(name = "expires_in") val expiresIn: Int? = null,
    @param:Json(name = "assertion_header") val assertionHeader: String? = null,
    @param:Json(name = "device_header") val deviceHeader: String? = null,
)

@JsonClass(generateAdapter = true)
data class DashboardResponseDto(
    @param:Json(name = "metrics") val metrics: DashboardMetricsDto = DashboardMetricsDto(),
    @param:Json(name = "status_breakdown") val statusBreakdown: Map<String, Int> = emptyMap(),
    @param:Json(name = "category_breakdown") val categoryBreakdown: Map<String, Int> = emptyMap(),
    @param:Json(name = "recent_activity") val recentActivity: List<DashboardActivityDto> = emptyList(),
    @param:Json(name = "system_health") val systemHealth: SystemHealthDto = SystemHealthDto(),
)

@JsonClass(generateAdapter = true)
data class DashboardMetricsDto(
    @param:Json(name = "total_incidents") val totalIncidents: Int = 0,
    @param:Json(name = "active_incidents") val activeIncidents: Int = 0,
    @param:Json(name = "awaiting_review") val awaitingReview: Int = 0,
    @param:Json(name = "closed_incidents") val closedIncidents: Int = 0,
    @param:Json(name = "total_synced_outbox_events") val totalSyncedOutboxEvents: Int = 0,
    @param:Json(name = "guard_devices") val guardDevices: Int = 0,
    @param:Json(name = "guard_devices_online") val guardDevicesOnline: Int = 0,
    @param:Json(name = "guard_lockdowns_active") val guardLockdownsActive: Int = 0,
)

@JsonClass(generateAdapter = true)
data class DashboardActivityDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "incident_id") val incidentId: String = "",
    @param:Json(name = "event_type") val eventType: String = "",
    @param:Json(name = "note") val note: String = "",
    @param:Json(name = "actor_role") val actorRole: String = "",
    @param:Json(name = "timestamp") val timestamp: String? = null,
)

@JsonClass(generateAdapter = true)
data class SystemHealthDto(
    @param:Json(name = "database") val database: String = "unknown",
    @param:Json(name = "ml_models_loaded") val mlModelsLoaded: Boolean = false,
    @param:Json(name = "ml_model_version") val mlModelVersion: String = "unavailable",
)

@JsonClass(generateAdapter = true)
data class EmergencyContactSummaryDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "name") val name: String = "",
    @param:Json(name = "relationship_label") val relationshipLabel: String? = null,
    @param:Json(name = "phone_masked") val phoneMasked: String? = null,
    @param:Json(name = "preferred_language") val preferredLanguage: String? = null,
    @param:Json(name = "emergency_consent") val emergencyConsent: Boolean = false,
    @param:Json(name = "is_primary_emergency") val isPrimaryEmergency: Boolean = false,
    @param:Json(name = "alert") val alert: Map<String, Any?>? = null,
)

@JsonClass(generateAdapter = true)
data class AdminGuardDeviceDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "user_id") val userId: String = "",
    @param:Json(name = "user_email") val userEmail: String? = null,
    @param:Json(name = "user_name") val userName: String? = null,
    @param:Json(name = "device_fingerprint") val deviceFingerprint: String = "",
    @param:Json(name = "label") val label: String = "",
    @param:Json(name = "manufacturer") val manufacturer: String? = null,
    @param:Json(name = "brand") val brand: String? = null,
    @param:Json(name = "model") val model: String? = null,
    @param:Json(name = "android_version") val androidVersion: String? = null,
    @param:Json(name = "app_version") val appVersion: String? = null,
    @param:Json(name = "security_patch") val securityPatch: String? = null,
    @param:Json(name = "secure_lock") val secureLock: Boolean = false,
    @param:Json(name = "device_admin") val deviceAdmin: Boolean = false,
    @param:Json(name = "accessibility_enabled") val accessibilityEnabled: Boolean = false,
    @param:Json(name = "overlay_enabled") val overlayEnabled: Boolean = false,
    @param:Json(name = "notification_listener") val notificationListener: Boolean = false,
    @param:Json(name = "armed") val armed: Boolean = false,
    @param:Json(name = "lockdown_active") val lockdownActive: Boolean = false,
    @param:Json(name = "protection_service_running") val protectionServiceRunning: Boolean = false,
    @param:Json(name = "sim_state") val simState: String? = null,
    @param:Json(name = "battery_percent") val batteryPercent: Int? = null,
    @param:Json(name = "network_type") val networkType: String? = null,
    @param:Json(name = "pending_commands") val pendingCommands: Int = 0,
    @param:Json(name = "push_ready") val pushReady: Boolean = false,
    @param:Json(name = "uninstall_suspected_at") val uninstallSuspectedAt: String? = null,
    @param:Json(name = "uninstall_suspected_reason") val uninstallSuspectedReason: String? = null,
    @param:Json(name = "online") val online: Boolean = false,
    @param:Json(name = "seconds_since_seen") val secondsSinceSeen: Long? = null,
    @param:Json(name = "last_seen_at") val lastSeenAt: String? = null,
    @param:Json(name = "last_heartbeat_at") val lastHeartbeatAt: String? = null,
    @param:Json(name = "last_latitude") val lastLatitude: Double? = null,
    @param:Json(name = "last_longitude") val lastLongitude: Double? = null,
    @param:Json(name = "last_location_accuracy") val lastLocationAccuracy: Double? = null,
    @param:Json(name = "last_location_at") val lastLocationAt: String? = null,
    @param:Json(name = "last_location_source") val lastLocationSource: String? = null,
    @param:Json(name = "location_sharing") val locationSharing: Boolean = false,
    @param:Json(name = "location_age_seconds") val locationAgeSeconds: Long? = null,
    @param:Json(name = "emergency_contact") val emergencyContact: EmergencyContactSummaryDto? = null,
)

@JsonClass(generateAdapter = true)
data class GuardEventDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "device_id") val deviceId: String = "",
    @param:Json(name = "incident_id") val incidentId: String? = null,
    @param:Json(name = "event_type") val eventType: String = "",
    @param:Json(name = "severity") val severity: String = "info",
    @param:Json(name = "source") val source: String? = null,
    @param:Json(name = "note") val note: String = "",
    @param:Json(name = "latitude") val latitude: Double? = null,
    @param:Json(name = "longitude") val longitude: Double? = null,
    @param:Json(name = "metadata") val metadata: Map<String, Any?> = emptyMap(),
    @param:Json(name = "occurred_at") val occurredAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class GuardCommandDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "device_id") val deviceId: String = "",
    @param:Json(name = "command") val command: String = "",
    @param:Json(name = "status") val status: String = "",
    @param:Json(name = "reason") val reason: String? = null,
    @param:Json(name = "payload") val payload: Map<String, Any?> = emptyMap(),
    @param:Json(name = "requested_by_user_id") val requestedByUserId: String? = null,
    @param:Json(name = "result") val result: String? = null,
    @param:Json(name = "last_error") val lastError: String? = null,
    @param:Json(name = "requested_at") val requestedAt: String? = null,
    @param:Json(name = "delivered_at") val deliveredAt: String? = null,
    @param:Json(name = "acknowledged_at") val acknowledgedAt: String? = null,
    @param:Json(name = "expires_at") val expiresAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class GuardCommandSmsNotificationDto(
    @param:Json(name = "contacts") val contacts: Int = 0,
    @param:Json(name = "sent") val sent: Int = 0,
    @param:Json(name = "failed") val failed: Int = 0,
    @param:Json(name = "skipped") val skipped: Int = 0,
    @param:Json(name = "provider") val provider: String? = null,
    @param:Json(name = "results") val results: List<Map<String, Any?>> = emptyList(),
    @param:Json(name = "skipped_contacts") val skippedContacts: List<Map<String, Any?>> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class GuardCommandReceiptDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "status") val status: String = "",
    @param:Json(name = "command") val command: String = "",
    @param:Json(name = "reason") val reason: String? = null,
    @param:Json(name = "expires_at") val expiresAt: String? = null,
    @param:Json(name = "sms_notifications") val smsNotifications: GuardCommandSmsNotificationDto? = null,
    @param:Json(name = "note") val note: String = "",
)

@JsonClass(generateAdapter = true)
data class GuardCommandCancelResponseDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "status") val status: String = "",
)

@JsonClass(generateAdapter = true)
data class GuardCommandCreateRequestDto(
    @param:Json(name = "device_id") val deviceId: String,
    @param:Json(name = "command") val command: String,
    @param:Json(name = "payload") val payload: Map<String, Any?> = emptyMap(),
    @param:Json(name = "reason") val reason: String,
    @param:Json(name = "confirmation_phrase") val confirmationPhrase: String? = null,
    @param:Json(name = "expires_in_minutes") val expiresInMinutes: Int = 15,
)

@JsonClass(generateAdapter = true)
data class LiveMapDeviceDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "user_id") val userId: String = "",
    @param:Json(name = "user_email") val userEmail: String? = null,
    @param:Json(name = "user_name") val userName: String? = null,
    @param:Json(name = "label") val label: String = "",
    @param:Json(name = "brand") val brand: String? = null,
    @param:Json(name = "model") val model: String? = null,
    @param:Json(name = "online") val online: Boolean = false,
    @param:Json(name = "armed") val armed: Boolean = false,
    @param:Json(name = "lockdown_active") val lockdownActive: Boolean = false,
    @param:Json(name = "battery_percent") val batteryPercent: Int? = null,
    @param:Json(name = "network_type") val networkType: String? = null,
    @param:Json(name = "sim_state") val simState: String? = null,
    @param:Json(name = "location_sharing") val locationSharing: Boolean = false,
    @param:Json(name = "latitude") val latitude: Double? = null,
    @param:Json(name = "longitude") val longitude: Double? = null,
    @param:Json(name = "accuracy_meters") val accuracyMeters: Double? = null,
    @param:Json(name = "location_source") val locationSource: String? = null,
    @param:Json(name = "last_location_at") val lastLocationAt: String? = null,
    @param:Json(name = "location_age_seconds") val locationAgeSeconds: Long? = null,
    @param:Json(name = "last_seen_at") val lastSeenAt: String? = null,
    @param:Json(name = "seconds_since_seen") val secondsSinceSeen: Long? = null,
)

@JsonClass(generateAdapter = true)
data class LiveMapEmergencyDto(
    @param:Json(name = "incident_id") val incidentId: String = "",
    @param:Json(name = "device_id") val deviceId: String = "",
    @param:Json(name = "device_label") val deviceLabel: String? = null,
    @param:Json(name = "title") val title: String = "",
    @param:Json(name = "category") val category: String = "",
    @param:Json(name = "status") val status: String = "",
    @param:Json(name = "severity") val severity: String = "warning",
    @param:Json(name = "event_type") val eventType: String? = null,
    @param:Json(name = "source") val source: String? = null,
    @param:Json(name = "note") val note: String = "",
    @param:Json(name = "latitude") val latitude: Double? = null,
    @param:Json(name = "longitude") val longitude: Double? = null,
    @param:Json(name = "occurred_at") val occurredAt: String? = null,
    @param:Json(name = "case_file_status") val caseFileStatus: String? = null,
    @param:Json(name = "emergency_contact") val emergencyContact: EmergencyContactSummaryDto? = null,
    @param:Json(name = "photo_url") val photoUrl: String? = null,
    @param:Json(name = "photo_captured_at") val photoCapturedAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class LiveMapShutdownAlertDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "event_id") val eventId: String = "",
    @param:Json(name = "event_type") val eventType: String = "",
    @param:Json(name = "device_id") val deviceId: String = "",
    @param:Json(name = "device_label") val deviceLabel: String? = null,
    @param:Json(name = "user_id") val userId: String = "",
    @param:Json(name = "owner_label") val ownerLabel: String? = null,
    @param:Json(name = "incident_id") val incidentId: String? = null,
    @param:Json(name = "title") val title: String = "",
    @param:Json(name = "severity") val severity: String = "warning",
    @param:Json(name = "source") val source: String? = null,
    @param:Json(name = "note") val note: String = "",
    @param:Json(name = "latitude") val latitude: Double? = null,
    @param:Json(name = "longitude") val longitude: Double? = null,
    @param:Json(name = "occurred_at") val occurredAt: String? = null,
    @param:Json(name = "photo_url") val photoUrl: String? = null,
    @param:Json(name = "photo_captured_at") val photoCapturedAt: String? = null,
    @param:Json(name = "view_url") val viewUrl: String? = null,
    @param:Json(name = "detected_by") val detectedBy: String? = null,
)

@JsonClass(generateAdapter = true)
data class LiveMapResponseDto(
    @param:Json(name = "generated_at") val generatedAt: String? = null,
    @param:Json(name = "devices") val devices: List<LiveMapDeviceDto> = emptyList(),
    @param:Json(name = "emergencies") val emergencies: List<LiveMapEmergencyDto> = emptyList(),
    @param:Json(name = "shutdown_alerts") val shutdownAlerts: List<LiveMapShutdownAlertDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class AdminUserDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "email") val email: String = "",
    @param:Json(name = "role") val role: String = "user",
    @param:Json(name = "is_active") val isActive: Boolean = true,
    @param:Json(name = "full_name") val fullName: String = "",
    @param:Json(name = "preferred_language") val preferredLanguage: String = "en",
    @param:Json(name = "created_at") val createdAt: String? = null,
    @param:Json(name = "blocked_at") val blockedAt: String? = null,
    @param:Json(name = "blocked_reason") val blockedReason: String? = null,
    @param:Json(name = "deleted_at") val deletedAt: String? = null,
    @param:Json(name = "purge_after") val purgeAfter: String? = null,
    @param:Json(name = "deleted_by_user_id") val deletedByUserId: String? = null,
    @param:Json(name = "last_login_at") val lastLoginAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class UserStatsDto(
    @param:Json(name = "total_incidents") val totalIncidents: Int = 0,
    @param:Json(name = "active_incidents") val activeIncidents: Int = 0,
    @param:Json(name = "guard_devices") val guardDevices: Int = 0,
    @param:Json(name = "guard_devices_online") val guardDevicesOnline: Int = 0,
    @param:Json(name = "lockdowns_active") val lockdownsActive: Int = 0,
    @param:Json(name = "active_sessions") val activeSessions: Int = 0,
    @param:Json(name = "admin_devices_active") val adminDevicesActive: Int = 0,
)

@JsonClass(generateAdapter = true)
data class AdminUserDetailDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "email") val email: String = "",
    @param:Json(name = "role") val role: String = "user",
    @param:Json(name = "is_active") val isActive: Boolean = true,
    @param:Json(name = "full_name") val fullName: String = "",
    @param:Json(name = "preferred_language") val preferredLanguage: String = "en",
    @param:Json(name = "created_at") val createdAt: String? = null,
    @param:Json(name = "updated_at") val updatedAt: String? = null,
    @param:Json(name = "last_login_at") val lastLoginAt: String? = null,
    @param:Json(name = "blocked_at") val blockedAt: String? = null,
    @param:Json(name = "blocked_reason") val blockedReason: String? = null,
    @param:Json(name = "blocked_by_user_id") val blockedByUserId: String? = null,
    @param:Json(name = "deleted_at") val deletedAt: String? = null,
    @param:Json(name = "purge_after") val purgeAfter: String? = null,
    @param:Json(name = "deleted_by_user_id") val deletedByUserId: String? = null,
    @param:Json(name = "must_change_password") val mustChangePassword: Boolean = false,
    @param:Json(name = "auth_epoch") val authEpoch: Int = 0,
    @param:Json(name = "stats") val stats: UserStatsDto = UserStatsDto(),
    @param:Json(name = "guard_devices") val guardDevices: List<AdminGuardDeviceDto> = emptyList(),
    @param:Json(name = "admin_devices") val adminDevices: List<AdminDeviceDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class UserSessionsResponseDto(
    @param:Json(name = "sessions") val sessions: List<SessionInfo> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class UserLoginHistoryDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "action") val action: String = "",
    @param:Json(name = "actor_role") val actorRole: String = "",
    @param:Json(name = "resource_type") val resourceType: String? = null,
    @param:Json(name = "resource_id") val resourceId: String? = null,
    @param:Json(name = "details") val details: Map<String, Any?> = emptyMap(),
    @param:Json(name = "created_at") val createdAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class RoleUpdateRequestDto(
    @param:Json(name = "role") val role: String,
    @param:Json(name = "is_active") val isActive: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class BlockUserRequestDto(
    @param:Json(name = "reason") val reason: String,
)

@JsonClass(generateAdapter = true)
data class UserActionResponseDto(
    @param:Json(name = "status") val status: String? = null,
    @param:Json(name = "user_id") val userId: String? = null,
    @param:Json(name = "email") val email: String? = null,
    @param:Json(name = "role") val role: String? = null,
    @param:Json(name = "is_active") val isActive: Boolean? = null,
    @param:Json(name = "blocked_at") val blockedAt: String? = null,
    @param:Json(name = "blocked_reason") val blockedReason: String? = null,
    @param:Json(name = "soft_deleted") val softDeleted: Boolean? = null,
    @param:Json(name = "deleted_at") val deletedAt: String? = null,
    @param:Json(name = "purge_after") val purgeAfter: String? = null,
    @param:Json(name = "session_id") val sessionId: String? = null,
    @param:Json(name = "sessions_revoked") val sessionsRevoked: Int? = null,
    @param:Json(name = "auth_epoch") val authEpoch: Int? = null,
    @param:Json(name = "purged") val purged: Map<String, Int> = emptyMap(),
)

@JsonClass(generateAdapter = true)
data class ScreenCountDto(
    @param:Json(name = "screen") val screen: String = "unknown",
    @param:Json(name = "count") val count: Int = 0,
)

@JsonClass(generateAdapter = true)
data class ActivityEventDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "event_type") val eventType: String = "",
    @param:Json(name = "screen") val screen: String? = null,
    @param:Json(name = "duration_seconds") val durationSeconds: Int? = null,
    @param:Json(name = "metadata") val metadata: Map<String, Any?> = emptyMap(),
    @param:Json(name = "occurred_at") val occurredAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class UsageDeviceDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "label") val label: String? = null,
    @param:Json(name = "app_version") val appVersion: String? = null,
    @param:Json(name = "armed") val armed: Boolean = false,
    @param:Json(name = "push_ready") val pushReady: Boolean = false,
    @param:Json(name = "last_seen_at") val lastSeenAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class AdminUserUsageDto(
    @param:Json(name = "user_id") val userId: String = "",
    @param:Json(name = "email") val email: String = "",
    @param:Json(name = "is_active") val isActive: Boolean = true,
    @param:Json(name = "blocked_reason") val blockedReason: String? = null,
    @param:Json(name = "window_days") val windowDays: Int = 7,
    @param:Json(name = "event_counts") val eventCounts: Map<String, Int> = emptyMap(),
    @param:Json(name = "sessions") val sessions: Int = 0,
    @param:Json(name = "top_screens") val topScreens: List<ScreenCountDto> = emptyList(),
    @param:Json(name = "recent_events") val recentEvents: List<ActivityEventDto> = emptyList(),
    @param:Json(name = "devices") val devices: List<UsageDeviceDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class AdminIncidentDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "user_id") val userId: String = "",
    @param:Json(name = "title") val title: String = "",
    @param:Json(name = "category") val category: String = "",
    @param:Json(name = "status") val status: String = "",
    @param:Json(name = "review_status") val reviewStatus: String = "",
    @param:Json(name = "device_brand") val deviceBrand: String? = null,
    @param:Json(name = "device_model") val deviceModel: String? = null,
    @param:Json(name = "device_name") val deviceName: String? = null,
    @param:Json(name = "imei_masked") val imeiMasked: String? = null,
    @param:Json(name = "case_file_status") val caseFileStatus: String? = null,
    @param:Json(name = "has_case_file") val hasCaseFile: Boolean = false,
    @param:Json(name = "ai_summary") val aiSummary: String? = null,
    @param:Json(name = "missing_fields") val missingFields: List<String> = emptyList(),
    @param:Json(name = "reviewer_notes") val reviewerNotes: String? = null,
    @param:Json(name = "occurred_at") val occurredAt: String? = null,
    @param:Json(name = "updated_at") val updatedAt: String? = null,
)

@JsonClass(generateAdapter = true)
data class IncidentEventDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "event_type") val eventType: String = "",
    @param:Json(name = "note") val note: String = "",
    @param:Json(name = "actor_role") val actorRole: String = "",
    @param:Json(name = "event_timestamp") val eventTimestamp: String? = null,
)

@JsonClass(generateAdapter = true)
data class IncidentDetailDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "user_id") val userId: String = "",
    @param:Json(name = "client_incident_id") val clientIncidentId: String? = null,
    @param:Json(name = "category") val category: String = "",
    @param:Json(name = "status") val status: String = "",
    @param:Json(name = "title") val title: String = "",
    @param:Json(name = "description") val description: String = "",
    @param:Json(name = "occurred_at") val occurredAt: String? = null,
    @param:Json(name = "device_brand") val deviceBrand: String? = null,
    @param:Json(name = "device_model") val deviceModel: String? = null,
    @param:Json(name = "imei_masked") val imeiMasked: String? = null,
    @param:Json(name = "location_label") val locationLabel: String? = null,
    @param:Json(name = "location_accuracy_meters") val locationAccuracyMeters: Double? = null,
    @param:Json(name = "ai_summary") val aiSummary: String? = null,
    @param:Json(name = "missing_fields") val missingFields: List<String> = emptyList(),
    @param:Json(name = "review_status") val reviewStatus: String = "",
    @param:Json(name = "reviewer_notes") val reviewerNotes: String? = null,
    @param:Json(name = "created_at") val createdAt: String? = null,
    @param:Json(name = "updated_at") val updatedAt: String? = null,
    @param:Json(name = "events") val events: List<IncidentEventDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class IncidentReviewRequestDto(
    @param:Json(name = "decision") val decision: String,
    @param:Json(name = "notes") val notes: String,
)

@JsonClass(generateAdapter = true)
data class IncidentReviewResponseDto(
    @param:Json(name = "incident_id") val incidentId: String = "",
    @param:Json(name = "status") val status: String = "",
    @param:Json(name = "review_status") val reviewStatus: String = "",
    @param:Json(name = "reviewer_notes") val reviewerNotes: String? = null,
    @param:Json(name = "disclaimer") val disclaimer: String? = null,
)

fun SessionPayload.toSession(emailFallback: String): AdminSessionPayload =
    AdminSessionPayload(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresIn = expiresIn,
        sessionId = sessionId,
        userId = userId,
        email = email.ifBlank { emailFallback },
        fullName = fullName ?: email.ifBlank { emailFallback },
        role = role,
        preferredLanguage = preferredLanguage ?: "en",
        recoveryCodes = recoveryCodes,
    )

data class AdminSessionPayload(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Int,
    val sessionId: String,
    val userId: String,
    val email: String,
    val fullName: String,
    val role: String,
    val preferredLanguage: String,
    val recoveryCodes: List<String>?,
)
