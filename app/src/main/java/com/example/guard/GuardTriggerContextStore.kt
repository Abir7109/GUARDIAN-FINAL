package com.example.guard

import android.content.Context
import android.util.Log
import com.example.security.KeystoreCryptoManager
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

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
        synchronized(PREFS_LOCK) {
            prune()
            val encryptedPhone = context.senderPhone
                .takeIf { it.isNotBlank() }
                ?.let { phone ->
                    runCatching { KeystoreCryptoManager.encrypt(phone) }
                        .onFailure {
                            Log.w(TAG, "Unable to encrypt trigger sender phone for incident ${context.incidentId}")
                        }
                        .getOrDefault("")
                }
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
            val committed = prefs.edit()
                .putString(keyFor(context.incidentId), json.toString())
                .remove(requestedKeyFor(context.incidentId))
                .remove(alertKeyFor(context.incidentId))
                .remove(photoKeyFor(context.incidentId))
                .commit()
            if (committed) {
                if (context.senderPhone.isNotBlank()) {
                    inMemorySenderPhones[context.incidentId] =
                        context.savedAtMillis to context.senderPhone
                } else {
                    inMemorySenderPhones.remove(context.incidentId)
                }
            }
        }
    }

    fun get(incidentId: String, nowMillis: Long = System.currentTimeMillis()): GuardTriggerContext? {
        if (incidentId.isBlank()) return null
        synchronized(PREFS_LOCK) {
            val raw = prefs.getString(keyFor(incidentId), null) ?: return null
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: run {
                prefs.edit().remove(keyFor(incidentId)).apply()
                inMemorySenderPhones.remove(incidentId)
                return null
            }
            val savedAt = json.optLong("saved_at", 0L)
            if (savedAt <= 0L || nowMillis - savedAt > TTL_MS) {
                prefs.edit().remove(keyFor(incidentId)).apply()
                inMemorySenderPhones.remove(incidentId)
                return null
            }
            val storedPhone = json.optString("sender_phone")
            val decryptedPhone = if (storedPhone.isBlank()) {
                ""
            } else {
                runCatching { KeystoreCryptoManager.decrypt(storedPhone) }.getOrDefault("")
            }
            val senderPhone = decryptedPhone.ifBlank {
                inMemorySenderPhones[incidentId]
                    ?.takeIf { it.first == savedAt }
                    ?.second
                    .orEmpty()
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
    }

    fun markGdRequested(incidentId: String, triggerSavedAtMillis: Long) {
        if (incidentId.isBlank() || triggerSavedAtMillis <= 0L) return
        synchronized(PREFS_LOCK) {
            prefs.edit()
                .putLong(requestedKeyFor(incidentId), triggerSavedAtMillis)
                .commit()
        }
    }

    fun wasGdRequested(incidentId: String, triggerSavedAtMillis: Long): Boolean {
        if (incidentId.isBlank() || triggerSavedAtMillis <= 0L) return false
        return synchronized(PREFS_LOCK) {
            prefs.getLong(requestedKeyFor(incidentId), 0L) == triggerSavedAtMillis
        }
    }

    fun markAlertAttempted(incidentId: String, triggerSavedAtMillis: Long) {
        if (incidentId.isBlank() || triggerSavedAtMillis <= 0L) return
        synchronized(PREFS_LOCK) {
            prefs.edit()
                .putLong(alertKeyFor(incidentId), triggerSavedAtMillis)
                .commit()
        }
    }

    fun markPhotoLinkSettled(incidentId: String, triggerSavedAtMillis: Long) {
        if (incidentId.isBlank() || triggerSavedAtMillis <= 0L) return
        synchronized(PREFS_LOCK) {
            prefs.edit()
                .putLong(photoKeyFor(incidentId), triggerSavedAtMillis)
                .commit()
        }
    }

    fun markPhotoLinkSettledForCurrentTrigger(incidentId: String): Long {
        val savedAt = get(incidentId)?.savedAtMillis ?: return 0L
        markPhotoLinkSettled(incidentId, savedAt)
        return savedAt
    }

    /**
     * GD intake must follow the alert reply and the intruder-photo link.
     * The timeout is a safety net for capture/upload failures that never report back.
     */
    fun isGdGateOpen(
        incidentId: String,
        triggerSavedAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        if (incidentId.isBlank() || triggerSavedAtMillis <= 0L) return false
        synchronized(PREFS_LOCK) {
            val alertMark = prefs.getLong(alertKeyFor(incidentId), 0L)
            val photoMark = prefs.getLong(photoKeyFor(incidentId), 0L)
            if (alertMark == triggerSavedAtMillis && photoMark == triggerSavedAtMillis) {
                return true
            }
        }
        return nowMillis - triggerSavedAtMillis >= GD_GATE_TIMEOUT_MS
    }

    fun clear(incidentId: String) {
        if (incidentId.isBlank()) return
        synchronized(PREFS_LOCK) {
            prefs.edit()
                .remove(keyFor(incidentId))
                .remove(requestedKeyFor(incidentId))
                .remove(legacyRequestedKeyFor(incidentId))
                .remove(alertKeyFor(incidentId))
                .remove(photoKeyFor(incidentId))
                .apply()
            inMemorySenderPhones.remove(incidentId)
        }
    }

    private fun prune() {
        val now = System.currentTimeMillis()
        prefs.all.keys.forEach { key ->
            when {
                key.startsWith(KEY_PREFIX) -> {
                    val raw = prefs.getString(key, null) ?: return@forEach
                    val savedAt = runCatching { JSONObject(raw).optLong("saved_at", 0L) }
                        .getOrDefault(0L)
                    if (savedAt <= 0L || now - savedAt > TTL_MS) {
                        prefs.edit().remove(key).apply()
                    }
                }
                key.startsWith(REQUESTED_PREFIX) -> {
                    val requestedAt = prefs.getLong(key, 0L)
                    if (requestedAt <= 0L || now - requestedAt > TTL_MS) {
                        prefs.edit().remove(key).apply()
                    }
                }
                key.startsWith(LEGACY_REQUESTED_PREFIX) -> {
                    prefs.edit().remove(key).apply()
                }
                key.startsWith(ALERT_PREFIX) || key.startsWith(PHOTO_PREFIX) -> {
                    val mark = prefs.getLong(key, 0L)
                    if (mark <= 0L || now - mark > TTL_MS) {
                        prefs.edit().remove(key).apply()
                    }
                }
            }
        }
        inMemorySenderPhones.entries.removeAll { (_, value) ->
            now - value.first > TTL_MS
        }
    }

    private fun keyFor(incidentId: String) = "$KEY_PREFIX$incidentId"

    private fun requestedKeyFor(incidentId: String) = "$REQUESTED_PREFIX$incidentId"

    private fun legacyRequestedKeyFor(incidentId: String) = "$LEGACY_REQUESTED_PREFIX$incidentId"

    private fun alertKeyFor(incidentId: String) = "$ALERT_PREFIX$incidentId"

    private fun photoKeyFor(incidentId: String) = "$PHOTO_PREFIX$incidentId"

    private companion object {
        const val PREFS = "guard_trigger_context"
        const val KEY_PREFIX = "context_"
        const val REQUESTED_PREFIX = "gd_requested_at_"
        const val LEGACY_REQUESTED_PREFIX = "gd_requested_"
        const val ALERT_PREFIX = "gd_alert_"
        const val PHOTO_PREFIX = "gd_photo_"
        const val TTL_MS = 24 * 60 * 60 * 1000L
        const val GD_GATE_TIMEOUT_MS = 30_000L
        const val TAG = "GuardTriggerCtx"
        val PREFS_LOCK = Any()
        val inMemorySenderPhones = ConcurrentHashMap<String, Pair<Long, String>>()
    }
}
