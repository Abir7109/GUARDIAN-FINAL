package com.example.guard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

data class PendingGuardSms(
    val id: String,
    val recipient: String,
    val message: String,
    val incidentId: String?,
    val createdAt: Long,
    var attempts: Int,
    var lastAttemptAt: Long,
    var lastReason: String?,
)

class GuardSmsQueue(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enqueue(recipient: String, message: String, incidentId: String? = null): Boolean {
        if (!GuardSmsSender.isValidPhone(recipient) || message.isBlank()) return false
        synchronized(LOCK) {
            val now = System.currentTimeMillis()
            val array = readArray()
            prune(array, now)
            val fingerprint = fingerprint(recipient, message)
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                if (item.optString("fingerprint") == fingerprint &&
                    now - item.optLong("created_at") < GuardConstants.SMS_DEDUPE_WINDOW_MS
                ) {
                    return false
                }
            }
            while (array.length() >= GuardConstants.SMS_QUEUE_MAX_ENTRIES) {
                array.remove(0)
            }
            array.put(
                JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("fingerprint", fingerprint)
                    .put("recipient", recipient)
                    .put("message", message)
                    .put("incident_id", incidentId)
                    .put("created_at", now)
                    .put("attempts", 0)
                    .put("last_attempt_at", 0L)
                    .put("last_reason", JSONObject.NULL),
            )
            save(array)
            return true
        }
    }

    fun pending(): List<PendingGuardSms> {
        synchronized(LOCK) {
            val array = readArray()
            prune(array, System.currentTimeMillis())
            save(array)
            return buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        PendingGuardSms(
                            id = item.optString("id"),
                            recipient = item.optString("recipient"),
                            message = item.optString("message"),
                            incidentId = item.optString("incident_id").ifBlank { null },
                            createdAt = item.optLong("created_at"),
                            attempts = item.optInt("attempts"),
                            lastAttemptAt = item.optLong("last_attempt_at"),
                            lastReason = item.optString("last_reason").ifBlank { null },
                        ),
                    )
                }
            }
        }
    }

    fun markRetry(id: String, reason: String?) {
        synchronized(LOCK) {
            val array = readArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                if (item.optString("id") != id) continue
                item.put("attempts", item.optInt("attempts") + 1)
                item.put("last_attempt_at", System.currentTimeMillis())
                item.put("last_reason", reason ?: JSONObject.NULL)
                break
            }
            prune(array, System.currentTimeMillis())
            save(array)
        }
    }

    fun remove(id: String) {
        synchronized(LOCK) {
            val array = readArray()
            val remaining = JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                if (item.optString("id") != id) remaining.put(item)
            }
            save(remaining)
        }
    }

    fun purgeLocation() {
        synchronized(LOCK) {
            val array = readArray()
            val remaining = JSONArray()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                if (!item.optString("message").contains("maps.google.com/?q=")) {
                    remaining.put(item)
                }
            }
            if (remaining.length() != array.length()) save(remaining)
        }
    }

    fun count(): Int = pending().size

    private fun readArray(): JSONArray = runCatching {
        JSONArray(prefs.getString(KEY_QUEUE, "[]"))
    }.getOrElse { JSONArray() }

    private fun save(array: JSONArray) {
        prefs.edit().putString(KEY_QUEUE, array.toString()).apply()
    }

    private fun prune(array: JSONArray, now: Long) {
        var index = array.length() - 1
        while (index >= 0) {
            val item = array.optJSONObject(index)
            val expired = item == null ||
                now - item.optLong("created_at") > GuardConstants.SMS_RETRY_MAX_AGE_MS ||
                item.optInt("attempts") >= GuardConstants.SMS_RETRY_MAX_ATTEMPTS
            if (expired) array.remove(index)
            index -= 1
        }
    }

    private fun fingerprint(recipient: String, message: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$recipient|$message".toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val value = byte.toInt() and 0xff
                append(HEX[value ushr 4])
                append(HEX[value and 0x0f])
            }
        }
    }

    companion object {
        private const val PREFS = "guard_sms_queue"
        private const val KEY_QUEUE = "pending_sms"
        private const val HEX = "0123456789abcdef"
        private val LOCK = Any()
    }
}
