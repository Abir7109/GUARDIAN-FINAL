package com.example.guard

import android.content.Context
import com.example.data.local.UserPreferencesRepository
import com.example.data.remote.AppActivityBatchReq
import com.example.data.remote.AppActivityEventDto
import com.example.data.remote.GuardianApiService
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

object GuardActivityReporter {
    private const val PREFS = "guard_activity_queue"
    private const val KEY_EVENTS = "events"
    private const val MAX_QUEUED = 200
    private const val BATCH_SIZE = 50
    private val lock = Any()

    fun record(
        context: Context,
        eventType: String,
        screen: String? = null,
        durationSeconds: Int? = null,
        metadata: Map<String, String> = emptyMap(),
    ) {
        runCatching {
            synchronized(lock) {
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val events = JSONArray(prefs.getString(KEY_EVENTS, "[]"))
                val event = JSONObject()
                    .put("client_event_id", UUID.randomUUID().toString())
                    .put("event_type", eventType)
                    .put("occurred_at", isoTimestamp())
                screen?.let { event.put("screen", it) }
                durationSeconds?.let { event.put("duration_seconds", it) }
                if (metadata.isNotEmpty()) {
                    val meta = JSONObject()
                    metadata.forEach { (key, value) -> meta.put(key, value) }
                    event.put("metadata", meta)
                }
                events.put(event)
                val trimmed = if (events.length() > MAX_QUEUED) {
                    JSONArray().apply {
                        for (index in events.length() - MAX_QUEUED until events.length()) {
                            put(events.get(index))
                        }
                    }
                } else {
                    events
                }
                prefs.edit().putString(KEY_EVENTS, trimmed.toString()).apply()
            }
        }
    }

    suspend fun flush(
        context: Context,
        api: GuardianApiService,
        bearer: String,
        fingerprint: String?,
    ) {
        val snapshot = synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val events = JSONArray(prefs.getString(KEY_EVENTS, "[]"))
            (0 until events.length()).map { events.getJSONObject(it) }
        }
        if (snapshot.isEmpty()) return

        snapshot.chunked(BATCH_SIZE).forEach { chunk ->
            val payload = chunk.mapNotNull { event ->
                runCatching {
                    AppActivityEventDto(
                        clientEventId = event.getString("client_event_id"),
                        eventType = event.getString("event_type"),
                        screen = event.optString("screen").takeIf { it.isNotBlank() },
                        durationSeconds = if (event.has("duration_seconds")) {
                            event.getInt("duration_seconds")
                        } else {
                            null
                        },
                        metadata = event.optJSONObject("metadata")?.let { meta ->
                            meta.keys().asSequence().associateWith { meta.getString(it) }
                        }.orEmpty(),
                        occurredAt = event.getString("occurred_at"),
                    )
                }.getOrNull()
            }
            if (payload.isEmpty()) return@forEach
            val response = runCatching {
                api.sendAppActivity(bearer, AppActivityBatchReq(fingerprint, payload))
            }.getOrNull()
            if (response?.isSuccessful == true) {
                remove(context, chunk.map { it.getString("client_event_id") }.toSet())
            }
        }
    }

    suspend fun flushPending(context: Context) {
        val prefs = UserPreferencesRepository(context).prefsFlow.first()
        if (prefs.accessToken.isBlank()) return
        flush(
            context = context,
            api = GuardianApiService.create(context),
            bearer = "Bearer ${prefs.accessToken}",
            fingerprint = GuardTelemetryQueue(context).deviceFingerprint(),
        )
    }

    fun clear(context: Context) {
        synchronized(lock) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_EVENTS)
                .apply()
        }
    }

    private fun remove(context: Context, sentIds: Set<String>) {
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val events = JSONArray(prefs.getString(KEY_EVENTS, "[]"))
            val remaining = JSONArray()
            for (index in 0 until events.length()) {
                val event = events.getJSONObject(index)
                if (event.getString("client_event_id") !in sentIds) {
                    remaining.put(event)
                }
            }
            prefs.edit().putString(KEY_EVENTS, remaining.toString()).apply()
        }
    }

    private fun isoTimestamp(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }
}
