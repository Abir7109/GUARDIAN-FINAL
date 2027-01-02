package com.aistudio.guardianai.admin.data

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AdminSession(
    @param:Json(name = "access_token") val accessToken: String,
    @param:Json(name = "refresh_token") val refreshToken: String,
    @param:Json(name = "expires_at_epoch_seconds") val expiresAtEpochSeconds: Long,
    @param:Json(name = "session_id") val sessionId: String,
    @param:Json(name = "user_id") val userId: String,
    @param:Json(name = "email") val email: String,
    @param:Json(name = "full_name") val fullName: String,
    @param:Json(name = "role") val role: String,
    @param:Json(name = "preferred_language") val preferredLanguage: String = "en",
    @param:Json(name = "device_record_id") val deviceRecordId: String? = null,
    @param:Json(name = "device_enrolled") val deviceEnrolled: Boolean = false,
    @param:Json(name = "push_registered") val pushRegistered: Boolean = false,
)
