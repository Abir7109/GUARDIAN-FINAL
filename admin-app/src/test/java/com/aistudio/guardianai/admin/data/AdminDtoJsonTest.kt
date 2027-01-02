package com.aistudio.guardianai.admin.data

import com.aistudio.guardianai.admin.data.remote.AdminDeviceDto
import com.aistudio.guardianai.admin.data.remote.AdminUserDetailDto
import com.aistudio.guardianai.admin.data.remote.AlertListResponse
import com.aistudio.guardianai.admin.data.remote.ApiError
import com.aistudio.guardianai.admin.data.remote.DashboardResponseDto
import com.aistudio.guardianai.admin.data.remote.EnrollStartResponse
import com.aistudio.guardianai.admin.data.remote.GuardCommandCreateRequestDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandReceiptDto
import com.aistudio.guardianai.admin.data.remote.IncidentDetailDto
import com.aistudio.guardianai.admin.data.remote.IncidentReviewResponseDto
import com.aistudio.guardianai.admin.data.remote.LiveMapResponseDto
import com.aistudio.guardianai.admin.data.remote.LoginResponse
import com.aistudio.guardianai.admin.data.remote.MeResponse
import com.aistudio.guardianai.admin.data.remote.MfaSetupResponse
import com.aistudio.guardianai.admin.data.remote.SessionPayload
import com.aistudio.guardianai.admin.data.remote.StepUpChallengeDto
import com.aistudio.guardianai.admin.data.remote.UserSessionsResponseDto
import com.aistudio.guardianai.admin.data.remote.toSession
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminDtoJsonTest {
    private val moshi = Moshi.Builder().build()

    @Test
    fun parsesLoginResponseAndMfaSetup() {
        val login = moshi.adapter(LoginResponse::class.java).fromJson(
            """
            {
              "mfa_required": true,
              "totp_enrolled": false,
              "setup_required": true,
              "mfa_token": "mfa-123",
              "expires_in": 300
            }
            """.trimIndent(),
        )
        assertNotNull(login)
        assertTrue(login!!.mfaRequired)
        assertEquals(false, login.totpEnrolled)
        assertTrue(login.setupRequired)
        assertEquals("mfa-123", login.mfaToken)
        assertEquals(300, login.expiresIn)
        assertNull(login.accessToken)

        val setup = moshi.adapter(MfaSetupResponse::class.java).fromJson(
            """
            {
              "secret": "JBSWY3DPEHPK3PXP",
              "otpauth_uri": "otpauth://totp/Guardian%20Admin:admin@example.com?secret=JBSWY3DPEHPK3PXP&issuer=Guardian%20Admin",
              "account": "admin@example.com"
            }
            """.trimIndent(),
        )
        assertNotNull(setup)
        assertEquals("JBSWY3DPEHPK3PXP", setup!!.secret)
        assertEquals("Guardian Admin", setup.issuer)
        assertEquals(6, setup.digits)
        assertEquals(30, setup.period)
        assertEquals("admin@example.com", setup.account)
    }

    @Test
    fun parsesSessionPayloadAndBuildsAdminSession() {
        val payload = moshi.adapter(SessionPayload::class.java).fromJson(
            """
            {
              "access_token": "access-1",
              "refresh_token": "refresh-1",
              "token_type": "bearer",
              "expires_in": 900,
              "session_id": "sess-1",
              "user_id": "user-1",
              "email": "admin@example.com",
              "full_name": "Ada Admin",
              "role": "super_admin",
              "preferred_language": "en",
              "mfa_method": "totp",
              "recovery_codes": ["CODE-1", "CODE-2"],
              "device_enrollment_required": false,
              "session": {
                "id": "sess-1",
                "admin_device_id": "dev-rec-1",
                "is_current": true,
                "is_active": true
              }
            }
            """.trimIndent(),
        )
        assertNotNull(payload)
        assertEquals("access-1", payload!!.accessToken)
        assertEquals("refresh-1", payload.refreshToken)
        assertEquals(900, payload.expiresIn)
        assertEquals("sess-1", payload.sessionId)
        assertEquals("super_admin", payload.role)
        assertEquals(listOf("CODE-1", "CODE-2"), payload.recoveryCodes)
        assertEquals("dev-rec-1", payload.session?.adminDeviceId)
        assertTrue(payload.session!!.isCurrent)

        val session = payload.toSession("fallback@example.com")
        assertEquals("access-1", session.accessToken)
        assertEquals("refresh-1", session.refreshToken)
        assertEquals("sess-1", session.sessionId)
        assertEquals("user-1", session.userId)
        assertEquals("admin@example.com", session.email)
        assertEquals("Ada Admin", session.fullName)
        assertEquals("super_admin", session.role)
        assertEquals("en", session.preferredLanguage)
        assertEquals(listOf("CODE-1", "CODE-2"), session.recoveryCodes)
    }

    @Test
    fun parsesMeResponseWithDeviceFlags() {
        val me = moshi.adapter(MeResponse::class.java).fromJson(
            """
            {
              "user_id": "user-1",
              "email": "admin@example.com",
              "full_name": "Ada Admin",
              "role": "admin",
              "must_change_password": false,
              "mfa_enrolled": true,
              "mfa_confirmed_at": "2027-01-01T00:00:00Z",
              "recovery_codes_remaining": 8,
              "active_sessions": 2,
              "active_admin_devices": 1,
              "device_enrollment_required": false,
              "current_session": {"id": "sess-1", "is_current": true},
              "devices": [
                {
                  "id": "rec-1",
                  "device_id": "and-123",
                  "label": "Pixel 9",
                  "platform": "android",
                  "status": "active",
                  "key_algorithm": "EC_P256",
                  "hardware_backed": true,
                  "strongbox": false,
                  "attestation_summary": {"security_level": "TEE"},
                  "push_enabled": true,
                  "notify_categories": ["emergency", "general"],
                  "push_token_registered": true
                }
              ]
            }
            """.trimIndent(),
        )
        assertNotNull(me)
        assertEquals("user-1", me!!.userId)
        assertTrue(me.mfaEnrolled)
        assertEquals(8, me.recoveryCodesRemaining)
        assertEquals(2, me.activeSessions)
        assertEquals(1, me.activeAdminDevices)
        assertEquals("sess-1", me.currentSession?.id)
        assertEquals(1, me.devices.size)
        val device: AdminDeviceDto = me.devices.first()
        assertEquals("rec-1", device.id)
        assertEquals("and-123", device.deviceId)
        assertTrue(device.hardwareBacked)
        assertFalse(device.strongbox)
        assertTrue(device.pushTokenRegistered)
        assertEquals(listOf("emergency", "general"), device.notifyCategories)
        assertEquals("TEE", device.attestationSummary["security_level"])
    }

    @Test
    fun parsesEnrollmentChallengeAndAlerts() {
        val enroll = moshi.adapter(EnrollStartResponse::class.java).fromJson(
            """
            {
              "device_record_id": "rec-1",
              "device_id": "and-123",
              "enrollment_id": "enr-1",
              "canonical": "guardian-admin-device-enroll-v1\nand-123\nuser-1\nnonce\n1900000000",
              "algorithm": "ES256",
              "signature_encoding": "base64",
              "expires_at": "2027-01-01T00:05:00Z",
              "expires_in": 300
            }
            """.trimIndent(),
        )
        assertNotNull(enroll)
        assertEquals("rec-1", enroll!!.deviceRecordId)
        assertEquals("ES256", enroll.algorithm)
        assertTrue(enroll.canonical.contains("\nand-123\n"))
        assertEquals(300, enroll.expiresIn)

        val alerts = moshi.adapter(AlertListResponse::class.java).fromJson(
            """
            {
              "items": [
                {
                  "id": "alert-1",
                  "category": "lockdown",
                  "severity": "critical",
                  "title": "Lockdown requested",
                  "message": "A guard device requested lockdown.",
                  "resource_type": "guard_device",
                  "resource_id": "device-1",
                  "details": {"command_id": "cmd-1"},
                  "created_at": "2027-01-01T00:00:00Z",
                  "read_at": null,
                  "is_read": false
                }
              ],
              "unread": 1
            }
            """.trimIndent(),
        )
        assertNotNull(alerts)
        assertEquals(1, alerts!!.unread)
        val alert = alerts.items.first()
        assertEquals("alert-1", alert.id)
        assertEquals("lockdown", alert.category)
        assertEquals("critical", alert.severity)
        assertFalse(alert.isRead)
        assertNull(alert.readAt)
        assertEquals("cmd-1", alert.details["command_id"])
    }

    @Test
    fun roundTripsAdminSessionAndParsesApiErrorDetail() {
        val original = AdminSession(
            accessToken = "access-1",
            refreshToken = "refresh-1",
            expiresAtEpochSeconds = 1_900_000_000L,
            sessionId = "sess-1",
            userId = "user-1",
            email = "admin@example.com",
            fullName = "Ada Admin",
            role = "super_admin",
            preferredLanguage = "en",
            deviceRecordId = "rec-1",
            deviceEnrolled = true,
            pushRegistered = true,
        )
        val adapter = moshi.adapter(AdminSession::class.java)
        val json = adapter.toJson(original)
        assertTrue(json.contains("\"device_record_id\":\"rec-1\""))
        assertTrue(json.contains("\"device_enrolled\":true"))
        assertEquals(original, adapter.fromJson(json))

        val withDefaults = adapter.fromJson(
            """
            {
              "access_token": "a",
              "refresh_token": "r",
              "expires_at_epoch_seconds": 10,
              "session_id": "s",
              "user_id": "u",
              "email": "e",
              "full_name": "f",
              "role": "admin"
            }
            """.trimIndent(),
        )
        assertNotNull(withDefaults)
        assertEquals("en", withDefaults!!.preferredLanguage)
        assertNull(withDefaults.deviceRecordId)
        assertFalse(withDefaults.deviceEnrolled)
        assertFalse(withDefaults.pushRegistered)

        val error = moshi.adapter(ApiError::class.java).fromJson(
            """{"detail": {"code": "step_up_required", "message": "Biometric step-up required"}}""",
        )
        assertNotNull(error)
        val detail = error!!.detail as Map<*, *>
        assertEquals("step_up_required", detail["code"])
    }

    @Test
    fun parsesStepUpDashboardAndGuardCommandPayloads() {
        val challenge = moshi.adapter(StepUpChallengeDto::class.java).fromJson(
            """
            {
              "challenge_id": "ch-1",
              "canonical": "guardian-admin-stepup-v1\nch-1\nnonce\nend_lockdown\ndevice-1\nhash\n1900000000",
              "nonce": "nonce",
              "action": "end_lockdown",
              "target": "device-1",
              "body_sha256": "hash",
              "algorithm": "ES256",
              "expires_at": "2027-01-01T00:05:00Z",
              "expires_in": 300,
              "assertion_header": "X-Admin-Step-Up",
              "device_header": "X-Admin-Device-Id"
            }
            """.trimIndent(),
        )
        assertNotNull(challenge)
        assertEquals("ch-1", challenge!!.challengeId)
        assertEquals("end_lockdown", challenge.action)
        assertEquals("ES256", challenge.algorithm)
        assertTrue(challenge.canonical.contains("nonce"))
        assertEquals(300, challenge.expiresIn)

        val dashboard = moshi.adapter(DashboardResponseDto::class.java).fromJson(
            """
            {
              "metrics": {
                "total_incidents": 12,
                "active_incidents": 3,
                "awaiting_review": 2,
                "closed_incidents": 7,
                "guard_devices": 5,
                "guard_devices_online": 4,
                "guard_lockdowns_active": 1
              },
              "recent_activity": [
                {
                  "id": "ev-1",
                  "incident_id": "inc-1",
                  "event_type": "reviewer_decision",
                  "note": "Marked under review",
                  "actor_role": "reviewer",
                  "timestamp": "2027-01-01T00:00:00Z"
                }
              ],
              "system_health": {
                "database": "ok",
                "ml_models_loaded": true,
                "ml_model_version": "v1"
              }
            }
            """.trimIndent(),
        )
        assertNotNull(dashboard)
        assertEquals(3, dashboard!!.metrics.activeIncidents)
        assertEquals(4, dashboard.metrics.guardDevicesOnline)
        assertEquals(1, dashboard.metrics.guardLockdownsActive)
        assertEquals(1, dashboard.recentActivity.size)
        assertEquals("reviewer_decision", dashboard.recentActivity.first().eventType)
        assertTrue(dashboard.systemHealth.mlModelsLoaded)

        val request = GuardCommandCreateRequestDto(
            deviceId = "device-1",
            command = "end_lockdown",
            reason = "Owner confirmed safe",
            confirmationPhrase = "END LOCKDOWN",
        )
        val requestJson = moshi.adapter(GuardCommandCreateRequestDto::class.java).toJson(request)
        assertTrue(requestJson.contains("\"confirmation_phrase\":\"END LOCKDOWN\""))
        assertTrue(requestJson.contains("\"expires_in_minutes\":15"))

        val receipt = moshi.adapter(GuardCommandReceiptDto::class.java).fromJson(
            """
            {
              "id": "cmd-1",
              "status": "pending",
              "command": "end_lockdown",
              "reason": "Owner confirmed safe",
              "expires_at": "2027-01-01T00:15:00Z",
              "sms_notifications": {"contacts": 2, "sent": 1, "failed": 1, "skipped": 0},
              "note": "Command queued"
            }
            """.trimIndent(),
        )
        assertNotNull(receipt)
        assertEquals("cmd-1", receipt!!.id)
        assertEquals("end_lockdown", receipt.command)
        assertEquals(2, receipt.smsNotifications?.contacts)
        assertEquals(1, receipt.smsNotifications?.failed)
    }

    @Test
    fun parsesUserDetailSessionsIncidentAndLiveMapPayloads() {
        val user = moshi.adapter(AdminUserDetailDto::class.java).fromJson(
            """
            {
              "id": "user-1",
              "email": "owner@example.com",
              "role": "user",
              "is_active": true,
              "full_name": "Owner Name",
              "blocked_at": null,
              "auth_epoch": 3,
              "stats": {
                "total_incidents": 4,
                "active_incidents": 1,
                "guard_devices": 2,
                "guard_devices_online": 1,
                "lockdowns_active": 0,
                "active_sessions": 1,
                "admin_devices_active": 0
              },
              "guard_devices": [
                {
                  "id": "device-1",
                  "device_fingerprint": "fp-1",
                  "label": "Daily phone",
                  "online": true,
                  "armed": true,
                  "lockdown_active": false,
                  "location_sharing": true
                }
              ],
              "admin_devices": []
            }
            """.trimIndent(),
        )
        assertNotNull(user)
        assertEquals("owner@example.com", user!!.email)
        assertEquals(3, user.authEpoch)
        assertEquals(4, user.stats.totalIncidents)
        assertEquals(1, user.stats.activeSessions)
        assertEquals(1, user.guardDevices.size)
        assertEquals("Daily phone", user.guardDevices.first().label)
        assertTrue(user.guardDevices.first().online)

        val sessions = moshi.adapter(UserSessionsResponseDto::class.java).fromJson(
            """
            {
              "sessions": [
                {
                  "id": "sess-1",
                  "admin_device_id": "dev-1",
                  "ip": "127.0.0.1",
                  "created_at": "2027-01-01T00:00:00Z",
                  "is_current": true,
                  "is_active": true
                }
              ]
            }
            """.trimIndent(),
        )
        assertNotNull(sessions)
        assertEquals(1, sessions!!.sessions.size)
        assertTrue(sessions.sessions.first().isActive)

        val incident = moshi.adapter(IncidentDetailDto::class.java).fromJson(
            """
            {
              "id": "inc-1",
              "user_id": "user-1",
              "category": "emergency",
              "status": "submitted_for_review",
              "title": "Emergency report",
              "description": "Reported through Guardian",
              "missing_fields": ["location"],
              "review_status": "submitted_for_review",
              "events": [
                {
                  "id": "ev-1",
                  "event_type": "submitted",
                  "note": "Report submitted",
                  "actor_role": "user",
                  "event_timestamp": "2027-01-01T00:00:00Z"
                }
              ]
            }
            """.trimIndent(),
        )
        assertNotNull(incident)
        assertEquals("inc-1", incident!!.id)
        assertEquals(1, incident.events.size)
        assertEquals("submitted", incident.events.first().eventType)
        assertEquals(listOf("location"), incident.missingFields)

        val review = moshi.adapter(IncidentReviewResponseDto::class.java).fromJson(
            """
            {
              "incident_id": "inc-1",
              "status": "under_review",
              "review_status": "under_review",
              "reviewer_notes": "Checking details",
              "disclaimer": "Internal review only"
            }
            """.trimIndent(),
        )
        assertNotNull(review)
        assertEquals("under_review", review!!.status)
        assertEquals("Checking details", review.reviewerNotes)

        val liveMap = moshi.adapter(LiveMapResponseDto::class.java).fromJson(
            """
            {
              "generated_at": "2027-01-01T00:00:00Z",
              "devices": [
                {
                  "id": "device-1",
                  "user_id": "user-1",
                  "label": "Daily phone",
                  "online": true,
                  "armed": true,
                  "lockdown_active": false,
                  "location_sharing": true,
                  "latitude": 23.8103,
                  "longitude": 90.4125,
                  "location_age_seconds": 30
                }
              ],
              "emergencies": [
                {
                  "incident_id": "inc-1",
                  "device_id": "device-1",
                  "title": "Emergency report",
                  "category": "emergency",
                  "status": "active",
                  "severity": "high",
                  "latitude": 23.81,
                  "longitude": 90.41
                }
              ],
              "shutdown_alerts": [
                {
                  "id": "shut-1",
                  "event_id": "ev-1",
                  "event_type": "device_shutdown",
                  "device_id": "device-1",
                  "title": "Device shutting down",
                  "latitude": 23.82,
                  "longitude": 90.42
                }
              ]
            }
            """.trimIndent(),
        )
        assertNotNull(liveMap)
        assertEquals(1, liveMap!!.devices.size)
        assertEquals(23.8103, liveMap.devices.first().latitude!!, 0.00001)
        assertEquals(1, liveMap.emergencies.size)
        assertEquals("inc-1", liveMap.emergencies.first().incidentId)
        assertEquals(1, liveMap.shutdownAlerts.size)
        assertEquals("device_shutdown", liveMap.shutdownAlerts.first().eventType)
    }
}
