package com.example.guard

import android.content.Context
import com.example.security.KeystoreCryptoManager
import org.json.JSONObject

data class GuardTriggerContext(
    val incidentId: String,
    val channel: String,
    val senderMasked: String,
    val senderPhone: String,
    val packageName: String,
    val notificationKey: String,
    val hasReplyAction: Boolean,
    val savedAtMillis: Long,
)

class GuardTriggerContextStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: GuardTriggerContext) {
        if (context.incidentId.isBlank()) return
        prune()
        val encryptedPhone = context.senderPhone
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { KeystoreCryptoManager.encrypt(it) }.getOrDefault("") }
            .orEmpty()
        val json = JSONObject().apply {
            put("incident_id", context.incidentId)
            put("channel", context.channel)
            put("sender_masked", context.senderMasked)
            put("sender_phone", encryptedPhone)
            put("package", context.packageName)
            put("notification_key", context.notificationKey)
            put("has_reply_action", context.hasReplyAction)
            put("saved_at", context.savedAtMillis)
        }
        prefs.edit().putString(keyFor(context.incidentId), json.toString()).apply()
    }

    fun get(incidentId: String, nowMillis: Long = System.currentTimeMillis()): GuardTriggerContext? {
        if (incidentId.isBlank()) return null
        val raw = prefs.getString(keyFor(incidentId), null) ?: return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: run {
            prefs.edit().remove(keyFor(incidentId)).apply()
            return null
        }
        val savedAt = json.optLong("saved_at", 0L)
        if (savedAt <= 0L || nowMillis - savedAt > TTL_MS) {
            prefs.edit().remove(keyFor(incidentId)).apply()
            return null
        }
        val storedPhone = json.optString("sender_phone")
        val senderPhone = if (storedPhone.isBlank()) {
            ""
        } else {
            runCatching { KeystoreCryptoManager.decrypt(storedPhone) }.getOrDefault("")
        }
        return GuardTriggerContext(
            incidentId = incidentId,
            channel = json.optString("channel"),
            senderMasked = json.optString("sender_masked"),
            senderPhone = senderPhone,
            packageName = json.optString("package"),
            notificationKey = json.optString("notification_key"),
            hasReplyAction = json.optBoolean("has_reply_action"),
            savedAtMillis = savedAt,
        )
    }

    fun markGdRequested(incidentId: String) {
        if (incidentId.isBlank()) return
        prefs.edit().putBoolean(requestedKeyFor(incidentId), true).apply()
    }

    fun wasGdRequested(incidentId: String): Boolean =
        incidentId.isNotBlank() && prefs.getBoolean(requestedKeyFor(incidentId), false)

    fun clear(incidentId: String) {
        if (incidentId.isBlank()) return
        prefs.edit()
            .remove(keyFor(incidentId))
            .remove(requestedKeyFor(incidentId))
            .apply()
    }

    private fun prune() {
        val now = System.currentTimeMillis()
        prefs.all.keys
            .filter { it.startsWith(KEY_PREFIX) }
            .forEach { key ->
                val raw = prefs.getString(key, null) ?: return@forEach
                val savedAt = runCatching { JSONObject(raw).optLong("saved_at", 0L) }.getOrDefault(0L)
                if (savedAt <= 0L || now - savedAt > TTL_MS) {
                    prefs.edit().remove(key).apply()
                }
            }
    }

    private fun keyFor(incidentId: String) = "$KEY_PREFIX$incidentId"

    private fun requestedKeyFor(incidentId: String) = "$REQUESTED_PREFIX$incidentId"

    private companion object {
        const val PREFS = "guard_trigger_context"
        const val KEY_PREFIX = "context_"
        const val REQUESTED_PREFIX = "gd_requested_"
        const val TTL_MS = 24 * 60 * 60 * 1000L
    }
}
