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

    fun loginFailure(statusCode: Int, rawErrorBody: String?, language: String = "en"): String {
        val bn = language == "bn"
        val detail = detailFromErrorBody(rawErrorBody)
        return when (statusCode) {
            401 -> if (bn) "ইমেইল বা পাসওয়ার্ড ভুল।" else detail.ifBlank { "Invalid email or password." }
            403 -> if (bn) "আপনার অ্যাকাউন্ট অ্যাডমিন দ্বারা ব্লক করা হয়েছে।"
            else detail.ifBlank { "Account blocked by an administrator." }
            422 -> if (bn) "সঠিক ইমেইল ও পাসওয়ার্ড দিন।"
            else detail.ifBlank { "Enter a valid email address and password." }
            429 -> if (bn) "অনেকবার সাইন ইন চেষ্টা হয়েছে। এক মিনিট অপেক্ষা করে আবার চেষ্টা করুন।"
            else "Too many login attempts. Wait a minute and try again."
            in 500..599 -> if (bn) {
                "গার্ডিয়ান সার্ভার সাময়িকভাবে বন্ধ আছে (HTTP $statusCode)। এটি ভুল পাসওয়ার্ডের সমস্যা নয়; একটু পরে আবার চেষ্টা করুন।"
            } else {
                "Guardian server is temporarily unavailable (HTTP $statusCode). This is not a wrong-password error; try again shortly."
            }
            else -> if (bn) detail.ifBlank { "সাইন ইন ব্যর্থ হয়েছে (HTTP $statusCode)।" }
            else detail.ifBlank { "Login failed (HTTP $statusCode)." }
        }
    }

    fun registrationFailure(statusCode: Int, rawErrorBody: String?, language: String = "en"): String {
        val bn = language == "bn"
        val detail = detailFromErrorBody(rawErrorBody)
        return when (statusCode) {
            409 -> if (bn) "এই ইমেইলে একটি অ্যাকাউন্ট ইতিমধ্যে আছে। সাইন ইন করুন।"
            else detail.ifBlank { "An account with this email already exists. Sign in instead." }
            422 -> if (bn) "সঠিক ইমেইল, পূর্ণ নাম এবং কমপক্ষে ৮ অক্ষরের পাসওয়ার্ড দিন।"
            else detail.ifBlank { "Enter a valid email, full name, and a password of at least 8 characters." }
            429 -> if (bn) "অনেকবার নিবন্ধন চেষ্টা হয়েছে। এক মিনিট অপেক্ষা করে আবার চেষ্টা করুন।"
            else "Too many registration attempts. Wait a minute and try again."
            in 500..599 -> if (bn) {
                "গার্ডিয়ান সার্ভার সাময়িকভাবে বন্ধ আছে (HTTP $statusCode)। আপনার অ্যাকাউন্ট তৈরি হয়নি; একটু পরে আবার চেষ্টা করুন।"
            } else {
                "Guardian server is temporarily unavailable (HTTP $statusCode). Your account was not created; try again shortly."
            }
            else -> if (bn) detail.ifBlank { "নিবন্ধন ব্যর্থ হয়েছে (HTTP $statusCode)।" }
            else detail.ifBlank { "Registration failed (HTTP $statusCode)." }
        }
    }

    fun loginNetworkFailure(error: Throwable?, language: String = "en"): String {
        val reason = error?.message?.takeIf { it.isNotBlank() } ?: "network error"
        return if (language == "bn") {
            "গার্ডিয়ান সার্ভারে পৌঁছানো যায়নি ($reason)। ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"
        } else {
            "Could not reach Guardian server ($reason). Check your connection and try again."
        }
    }

    fun registrationNetworkFailure(error: Throwable?, language: String = "en"): String {
        val reason = error?.message?.takeIf { it.isNotBlank() } ?: "network error"
        return if (language == "bn") {
            "গার্ডিয়ান সার্ভারে পৌঁছানো যায়নি ($reason)। আপনার অ্যাকাউন্ট তৈরি হয়নি; ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"
        } else {
            "Could not reach Guardian server ($reason). Your account was not created; check your connection and try again."
        }
    }
}
