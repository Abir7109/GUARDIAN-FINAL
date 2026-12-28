package com.example.data.remote

import org.json.JSONArray
import org.json.JSONObject

internal fun shouldSignOutAfterRefreshFailure(refreshCode: Int): Boolean =
    refreshCode == 401 || refreshCode == 403

internal object AuthErrorMessages {
    fun detailFromErrorBody(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return runCatching {
            when (val detail = JSONObject(raw).opt("detail")) {
                is String -> detail.trim()
                is JSONArray -> (0 until detail.length()).mapNotNull { index ->
                    val item = detail.opt(index)
                    when (item) {
                        is String -> item.trim().takeIf { it.isNotBlank() }
                        is JSONObject -> {
                            val message = item.optString("msg").trim()
                            if (message.isBlank()) return@mapNotNull null
                            val location = item.optJSONArray("loc")?.let { loc ->
                                (0 until loc.length()).joinToString(".") { loc.opt(it)?.toString().orEmpty() }
                            }.orEmpty()
                            if (location.isBlank()) message else "$location: $message"
                        }
                        else -> null
                    }
                }.joinToString("; ")
                else -> ""
            }
        }.getOrDefault("")
    }

    fun loginFailure(statusCode: Int, rawErrorBody: String?): String {
        val detail = detailFromErrorBody(rawErrorBody)
        return when (statusCode) {
            401 -> detail.ifBlank { "Invalid email or password." }
            403 -> detail.ifBlank { "Account blocked by an administrator." }
            422 -> detail.ifBlank { "Enter a valid email address and password." }
            429 -> "Too many login attempts. Wait a minute and try again."
            in 500..599 -> "Guardian server is temporarily unavailable (HTTP $statusCode). This is not a wrong-password error; try again shortly."
            else -> detail.ifBlank { "Login failed (HTTP $statusCode)." }
        }
    }

    fun registrationFailure(statusCode: Int, rawErrorBody: String?): String {
        val detail = detailFromErrorBody(rawErrorBody)
        return when (statusCode) {
            409 -> detail.ifBlank { "An account with this email already exists. Sign in instead." }
            422 -> detail.ifBlank { "Enter a valid email, full name, and a password of at least 8 characters." }
            429 -> "Too many registration attempts. Wait a minute and try again."
            in 500..599 -> "Guardian server is temporarily unavailable (HTTP $statusCode). Your account was not created; try again shortly."
            else -> detail.ifBlank { "Registration failed (HTTP $statusCode)." }
        }
    }

    fun loginNetworkFailure(error: Throwable?): String {
        val reason = error?.message?.takeIf { it.isNotBlank() } ?: "network error"
        return "Could not reach Guardian server ($reason). Check your connection and try again."
    }

    fun registrationNetworkFailure(error: Throwable?): String {
        val reason = error?.message?.takeIf { it.isNotBlank() } ?: "network error"
        return "Could not reach Guardian server ($reason). Your account was not created; check your connection and try again."
    }
}
