package com.example.guard

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import com.example.data.remote.GuardDeviceLogBatchReq
import com.example.data.remote.GuardDeviceLogDto
import com.example.data.remote.GuardianApiService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

object GuardLogUploader {
    private val mutex = Mutex()

    suspend fun flush(context: Context, maxBatches: Int = 3): Boolean = withContext(Dispatchers.IO) {
        if (!GuardRemoteLogger.ENABLED) return@withContext true
        mutex.withLock {
            val appContext = context.applicationContext
            GuardRemoteLogger.awaitPendingWrites()
            val api = GuardianApiService.create(appContext)
            var uploadedAny = false
            repeat(maxBatches) {
                val batch = GuardRemoteLogger.pendingBatch(appContext)
                if (batch.entries.isEmpty()) return@repeat

                val payload = GuardDeviceLogBatchReq(
                    deviceId = runCatching {
                        GuardTelemetryQueue(appContext).deviceFingerprint()
                    }.getOrDefault("unknown-device"),
                    deviceLabel = "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}"
                        .trim()
                        .ifBlank { "Android device" },
                    testerName = batch.testerName.ifBlank { null },
                    sessionId = batch.sessionId,
                    appVersion = BuildConfig.VERSION_NAME,
                    androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    logs = batch.entries.map { it.toLogDto() },
                )

                val response = try {
                    api.sendDeviceLogs(BuildConfig.GUARD_LOG_KEY, payload)
                } catch (error: Exception) {
                    GuardRemoteLogger.markUploadResult(
                        appContext,
                        false,
                        "network ${error.javaClass.simpleName}",
                    )
                    return@withContext false
                }

                if (!response.isSuccessful) {
                    GuardRemoteLogger.markUploadResult(appContext, false, "HTTP ${response.code()}")
                    return@withContext false
                }

                val sentIds = batch.entries
                    .map { it.optString("client_log_id") }
                    .filter { it.isNotBlank() }
                    .toSet()
                GuardRemoteLogger.removePending(appContext, sentIds)
                uploadedAny = true
            }
            GuardRemoteLogger.markUploadResult(
                appContext,
                true,
                if (uploadedAny) "Uploaded" else "Nothing pending",
            )
            uploadedAny
        }
    }

    private fun JSONObject.toLogDto(): GuardDeviceLogDto {
        val metadata = mutableMapOf<String, String>()
        optJSONObject("metadata")?.let { meta ->
            val keys = meta.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                metadata[key] = meta.optString(key, "")
            }
        }
        return GuardDeviceLogDto(
            clientLogId = optString("client_log_id"),
            level = optString("level", GuardRemoteLogger.LEVEL_INFO),
            tag = optString("tag", "app"),
            message = optString("message", ""),
            metadata = metadata,
            occurredAt = optString("occurred_at"),
        )
    }
}
