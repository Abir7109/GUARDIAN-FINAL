package com.example.guard

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

data class GuardNotificationContext(
    val packageName: String,
    val sender: String,
    val replyAction: GuardReplyAction?,
    val notificationKey: String = "",
)

object GuardNotificationReplyStore {
    private const val INCIDENT_TTL_MS = 60 * 60 * 1000L
    private const val MAX_INCIDENTS = 32

    private data class IncidentReply(
        val context: GuardNotificationContext,
        val expiresAtMillis: Long,
    )

    private val current = AtomicReference<GuardNotificationContext?>(null)
    private val incidents = ConcurrentHashMap<String, IncidentReply>()

    fun remember(context: GuardNotificationContext) {
        current.set(context)
    }

    fun get(): GuardNotificationContext? = current.get()

    fun rememberForIncident(
        incidentId: String,
        context: GuardNotificationContext,
        nowMillis: Long = System.currentTimeMillis(),
    ) {
        if (incidentId.isBlank()) return
        prune(nowMillis)
        incidents[incidentId] = IncidentReply(context, nowMillis + INCIDENT_TTL_MS)
    }

    fun getForIncident(
        incidentId: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): GuardNotificationContext? {
        if (incidentId.isBlank()) return null
        val entry = incidents[incidentId] ?: return null
        if (entry.expiresAtMillis <= nowMillis) {
            incidents.remove(incidentId)
            return null
        }
        return entry.context
    }

    fun clearForIncident(incidentId: String) {
        incidents.remove(incidentId)
    }

    fun clear() {
        current.set(null)
    }

    private fun prune(nowMillis: Long) {
        if (incidents.size < MAX_INCIDENTS) return
        incidents.entries.removeAll { it.value.expiresAtMillis <= nowMillis }
    }
}
