package com.example.guard

import com.example.data.local.IncidentEntity
import com.example.data.local.IncidentEventEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class GuardCaseFileDraft(
    val text: String,
    val missingInformation: List<String>,
)

object GuardCaseFileBuilder {
    const val DISCLAIMER = "DRAFT ONLY — NOT AN OFFICIALLY SUBMITTED GENERAL DIARY"

    fun build(
        incident: IncidentEntity,
        events: List<IncidentEventEntity>,
        completedActions: List<String>,
    ): GuardCaseFileDraft {
        val missing = buildList {
            if (incident.description.isBlank()) add("incident_narrative")
            if (incident.locationLabel.isBlank()) add("location")
            if (incident.imeiLast4.length != 4) add("device_imei")
            if (incident.deviceBrand.isBlank() && incident.deviceModel.isBlank()) {
                add("device_details")
            }
        }
        val timeline = events.takeLast(10)
        val device = listOf(incident.deviceBrand, incident.deviceModel)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Not provided" }
        val text = buildString {
            appendLine("[$DISCLAIMER]")
            appendLine()
            appendLine(
                "Subject: On-device case file — " +
                    incident.category.replace('_', ' ').replaceFirstChar { it.uppercase() },
            )
            appendLine("Incident ID: ${incident.id}")
            appendLine("Date & Time: ${formatUtc(incident.occurredAtMillis)}")
            appendLine("Location: ${incident.locationLabel.ifBlank { "Not provided" }}")
            appendLine("Device: $device (IMEI: ${maskImei(incident.imeiLast4)})")
            appendLine()
            appendLine("Incident Narrative:")
            appendLine(incident.description.ifBlank { "Pending owner description." })
            appendLine()
            appendLine("Protection Actions Already Taken:")
            if (completedActions.isEmpty()) {
                appendLine("- None recorded yet")
            } else {
                completedActions.forEach { appendLine("- $it") }
            }
            appendLine()
            appendLine("Timeline:")
            if (timeline.isEmpty()) {
                appendLine("- No timeline events recorded")
            } else {
                timeline.forEach { event ->
                    appendLine(
                        "- ${formatUtc(event.eventTimestampMillis)} — " +
                            "${event.eventType.replace('_', ' ')}: ${event.note}",
                    )
                }
            }
            appendLine()
            appendLine("Missing Details to Verify Before Filing Online GD (https://gd.police.gov.bd/):")
            if (missing.isEmpty()) {
                appendLine("- Core fields present; verify NID & invoice.")
            } else {
                missing.forEach { appendLine("- $it") }
            }
        }.trim()
        return GuardCaseFileDraft(text, missing)
    }

    private fun maskImei(last4: String): String =
        if (last4.length == 4) "***********$last4" else "Not provided"

    private fun formatUtc(millis: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return formatter.format(Date(millis))
    }
}
