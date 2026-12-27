package com.example.guard

import android.content.Context
import com.example.data.remote.GuardCommandAckReq
import org.json.JSONArray
import org.json.JSONObject

class GuardCommandAckOutbox(context: Context) {
    data class PendingAck(
        val commandId: String,
        val request: GuardCommandAckReq,
    )

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun add(commandId: String, request: GuardCommandAckReq) {
        synchronized(LOCK) {
            val array = JSONArray()
            val existing = read()
            for (index in 0 until existing.length()) {
                val item = existing.optJSONObject(index) ?: continue
                if (item.optString("command_id") != commandId) {
                    array.put(item)
                }
            }
            array.put(
                JSONObject()
                    .put("command_id", commandId)
                    .put("device_fingerprint", request.deviceFingerprint)
                    .put("status", request.status)
                    .put("result", request.result.orEmpty())
                    .put("error", request.error.orEmpty()),
            )
            prefs.edit().putString(KEY_PENDING, array.toString()).commit()
        }
    }

    fun pending(): List<PendingAck> {
        synchronized(LOCK) {
            val array = read()
            val pending = mutableListOf<PendingAck>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val commandId = item.optString("command_id")
                if (commandId.isBlank()) continue
                pending += PendingAck(
                    commandId = commandId,
                    request = GuardCommandAckReq(
                        deviceFingerprint = item.optString("device_fingerprint"),
                        status = item.optString("status", "acknowledged"),
                        result = item.optString("result").ifBlank { null },
                        error = item.optString("error").ifBlank { null },
                    ),
                )
            }
            return pending
        }
    }

    fun remove(commandId: String) {
        synchronized(LOCK) {
            val array = JSONArray()
            val existing = read()
            for (index in 0 until existing.length()) {
                val item = existing.optJSONObject(index) ?: continue
                if (item.optString("command_id") != commandId) {
                    array.put(item)
                }
            }
            prefs.edit().putString(KEY_PENDING, array.toString()).commit()
        }
    }

    fun clear() {
        synchronized(LOCK) {
            prefs.edit().remove(KEY_PENDING).commit()
        }
    }

    private fun read(): JSONArray =
        runCatching { JSONArray(prefs.getString(KEY_PENDING, "[]")) }
            .getOrElse { JSONArray() }

    companion object {
        private const val PREFS = "guard_command_acks"
        private const val KEY_PENDING = "pending"
        private val LOCK = Any()
    }
}
