package com.example.guard

import android.content.Context
import android.util.Log
import com.example.GuardianApplication
import com.example.data.local.GuardMediaQueueEntity

object GuardPhotoDelivery {
    private const val TAG = "GuardPhotoDelivery"

    suspend fun persistAndDeliver(
        context: Context,
        incidentId: String,
        sender: String,
        result: GuardPhotoCapture.Result,
    ) {
        if (incidentId.isBlank()) return
        val app = context.applicationContext as? GuardianApplication ?: return
        val capturedAt = System.currentTimeMillis()
        var saved = 0

        result.rear?.takeIf { it.exists() && it.length() > 0L }?.let { file ->
            runCatching {
                app.repository.attachGuardCapture(incidentId, file, "rear", capturedAt)
                saved++
            }.onFailure { Log.w(TAG, "Unable to store rear capture evidence", it) }
        }
        result.front?.takeIf { it.exists() && it.length() > 0L }?.let { file ->
            runCatching {
                app.repository.attachGuardCapture(incidentId, file, "front", capturedAt)
                saved++
            }.onFailure { Log.w(TAG, "Unable to store front capture evidence", it) }
        }

        if (saved == 0) {
            settlePhotoGate(context, incidentId)
            GuardEventLogger.logAsync(
                context,
                GuardEventLogger.Types.PERMISSION_MISSING,
                "Intruder photo capture returned no usable frames",
            )
            return
        }

        val recipient = sender.takeIf { GuardSmsSender.isValidPhone(it) }.orEmpty()
        runCatching {
            app.database.guardMediaQueueDao().insert(
                GuardMediaQueueEntity(
                    incidentId = incidentId,
                    recipient = recipient,
                    rearPath = result.rear?.absolutePath,
                    frontPath = result.front?.absolutePath,
                    capturedAtMillis = capturedAt,
                ),
            )
            GuardMediaUploadWorker.enqueue(context)
        }.onFailure {
            Log.w(TAG, "Unable to queue intruder photo delivery", it)
            settlePhotoGate(context, incidentId)
        }

        GuardEventLogger.logAsync(
            context,
            GuardEventLogger.Types.INTRUDER_PHOTOS,
            "Captured $saved intruder photo(s) for incident $incidentId",
        )
        GuardTelemetryQueue(context).record(
            eventType = "intruder_capture",
            severity = "warning",
            source = "capture",
            note = "Captured $saved intruder photo(s)",
            incidentId = incidentId,
            metadata = mapOf("photos" to saved.toString()),
        )
    }

    internal fun settlePhotoGate(context: Context, incidentId: String) {
        if (incidentId.isBlank()) return
        val store = GuardTriggerContextStore(context)
        val savedAt = store.markPhotoLinkSettledForCurrentTrigger(incidentId)
        if (savedAt > 0L) {
            GdIntakeLinkWorker.enqueue(context, incidentId, savedAt)
        }
    }
}
