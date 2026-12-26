package com.example.guard

import android.content.Context
import android.provider.Settings
import com.example.data.remote.GuardEventDto
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class GuardTelemetryQueue(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun deviceFingerprint(): String {
        synchronized(LOCK) {
            val existing = prefs.getString(KEY_FINGERPRINT, null)
            if (!existing.isNullOrBlank()) return existing
            val androidId = runCatching {
                Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
            }.getOrNull()
            val created = stableFingerprint(appContext.packageName, androidId)
                ?: "install-${UUID.randomUUID()}"
            prefs.edit().putString(KEY_FINGERPRINT, created).apply()
            return created
        }
    }

    fun record(
        eventType: String,
        severity: String,
        source: String?,
        note: String,
        incidentId: String? = null,
        latitude: Double? = null,
        longitude: Double? = null,
        metadata: Map<String, String> = emptyMap(),
    ) {
        synchronized(LOCK) {
            val array = runCatching { JSONArray(prefs.getString(KEY_EVENTS, "[]")) }
                .getOrElse { JSONArray() }
            while (array.length() >= MAX_EVENTS) {
                array.remove(0)
            }
            val meta = JSONObject()
            metadata.forEach { (key, value) -> meta.put(key, value) }
            array.put(
                JSONObject()
                    .put("client_event_id", UUID.randomUUID().toString())
                    .put("event_type", eventType)
                    .put("severity", severity)
                    .put("source", source)
                    .put("note", note.take(1800))
                    .put("incident_id", incidentId)
                    .put("latitude", latitude)
                    .put("longitude", longitude)
                    .put("metadata", meta)
                    .put("occurred_at", isoNow()),
            )
            prefs.edit().putString(KEY_EVENTS, array.toString()).apply()
        }
    }

    fun pending(): List<GuardEventDto> {
        synchronized(LOCK) {
            val array = runCatching { JSONArray(prefs.getString(KEY_EVENTS, "[]")) }
                .getOrElse { JSONArray() }
            val events = mutableListOf<GuardEventDto>()
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val metadata = mutableMapOf<String, Any?>()
                obj.optJSONObject("metadata")?.let { meta ->
                    val keys = meta.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        metadata[key] = meta.opt(key)
                    }
                }
                events += GuardEventDto(
                    clientEventId = obj.optString("client_event_id"),
                    eventType = obj.optString("event_type"),
                    severity = obj.optString("severity", "info"),
                    source = obj.optString("source").ifBlank { null },
                    note = obj.optString("note"),
                    incidentId = obj.optString("incident_id").ifBlank { null },
                    latitude = if (obj.isNull("latitude")) null else obj.optDouble("latitude"),
                    longitude = if (obj.isNull("longitude")) null else obj.optDouble("longitude"),
                    metadata = metadata,
                    occurredAt = obj.optString("occurred_at", isoNow()),
                )
            }
            return events
        }
    }

    fun stripLocation() {
        synchronized(LOCK) {
            val array = runCatching { JSONArray(prefs.getString(KEY_EVENTS, "[]")) }
                .getOrElse { JSONArray() }
            var changed = false
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                if (!obj.isNull("latitude") || !obj.isNull("longitude")) {
                    obj.put("latitude", JSONObject.NULL)
                    obj.put("longitude", JSONObject.NULL)
                    changed = true
                }
            }
            if (changed) {
                prefs.edit().putString(KEY_EVENTS, array.toString()).apply()
            }
        }
    }

    fun remove(clientEventIds: Set<String>) {
        if (clientEventIds.isEmpty()) return
        synchronized(LOCK) {
            val array = runCatching { JSONArray(prefs.getString(KEY_EVENTS, "[]")) }
                .getOrElse { JSONArray() }
            val remaining = JSONArray()
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                if (obj.optString("client_event_id") !in clientEventIds) {
                    remaining.put(obj)
                }
            }
            prefs.edit().putString(KEY_EVENTS, remaining.toString()).apply()
        }
    }

    private fun isoNow(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date())
    }

    companion object {
        private const val PREFS = "guard_telemetry"
        private const val KEY_FINGERPRINT = "device_fingerprint"
        private const val KEY_EVENTS = "queued_events"
        private const val MAX_EVENTS = 80
        private val LOCK = Any()

        internal fun stableFingerprint(packageName: String, androidId: String?): String? {
            val raw = androidId?.trim().orEmpty()
            if (raw.isBlank()) return null
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$packageName:$raw".toByteArray(Charsets.UTF_8))
            val hex = buildString(digest.size * 2) {
                for (byte in digest) {
                    val value = byte.toInt() and 0xff
                    append(HEX[value ushr 4])
                    append(HEX[value and 0x0f])
                }
            }
            return "did-$hex"
        }

        private const val HEX = "0123456789abcdef"
    }
}
