package com.aistudio.guardianai.admin.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aistudio.guardianai.admin.data.AdminSession
import com.aistudio.guardianai.admin.data.remote.AdminIncidentDto
import com.aistudio.guardianai.admin.data.remote.IncidentDetailDto
import com.aistudio.guardianai.admin.data.remote.IncidentEventDto
import com.aistudio.guardianai.admin.ui.AdminAppViewModel
import com.aistudio.guardianai.admin.ui.AdminUiState
import com.aistudio.guardianai.admin.ui.components.AdminTextArea
import com.aistudio.guardianai.admin.ui.components.AdminTextField
import com.aistudio.guardianai.admin.ui.components.DetailTopBar
import com.aistudio.guardianai.admin.ui.components.ErrorBanner
import com.aistudio.guardianai.admin.ui.components.GuardianCard
import com.aistudio.guardianai.admin.ui.components.LabeledRow
import com.aistudio.guardianai.admin.ui.components.NoticeBanner
import com.aistudio.guardianai.admin.ui.components.ScreenTitle
import com.aistudio.guardianai.admin.ui.components.SecondaryActionButton
import com.aistudio.guardianai.admin.ui.components.SectionLabel
import com.aistudio.guardianai.admin.ui.components.SelectablePill
import com.aistudio.guardianai.admin.ui.components.SeverityPill
import com.aistudio.guardianai.admin.ui.components.SoftDivider
import com.aistudio.guardianai.admin.ui.components.StatusPill
import com.aistudio.guardianai.admin.ui.components.categoryLabel
import com.aistudio.guardianai.admin.ui.components.formatAlertTime
import com.aistudio.guardianai.admin.ui.components.humanLabel
import com.aistudio.guardianai.admin.ui.components.incidentStatusLabel
import com.aistudio.guardianai.admin.ui.components.roleLabel
import com.aistudio.guardianai.admin.ui.components.shortDeviceId
import com.aistudio.guardianai.admin.ui.theme.ButterYellow
import com.aistudio.guardianai.admin.ui.theme.CreamFieldSurface
import com.aistudio.guardianai.admin.ui.theme.PowderBlueSoft
import com.aistudio.guardianai.admin.ui.theme.SageGreenSoft
import com.aistudio.guardianai.admin.ui.theme.SoftCharcoal
import com.aistudio.guardianai.admin.ui.theme.SoftCreamSurface
import com.aistudio.guardianai.admin.ui.theme.TextMuted
import com.aistudio.guardianai.admin.ui.theme.TextPrimary
import com.aistudio.guardianai.admin.ui.theme.TextSecondary
import com.aistudio.guardianai.admin.ui.theme.WarmCoral
import com.aistudio.guardianai.admin.ui.theme.WarmCoralSoft

private val REVIEW_TRANSITIONS: Map<String, List<String>> = mapOf(
    "submitted_for_review" to listOf("under_review", "additional_info_requested", "closed"),
    "under_review" to listOf("additional_info_requested", "approved", "closed"),
    "additional_info_requested" to listOf("under_review", "closed"),
)

private val STATUS_FILTERS = listOf(
    null to "All",
    "active" to "Active",
    "submitted_for_review" to "Submitted",
    "under_review" to "Under review",
    "additional_info_requested" to "Info requested",
    "approved" to "Approved",
    "closed" to "Closed",
)

private fun incidentStatusBackground(status: String): Color = when (status) {
    "active" -> WarmCoralSoft
    "additional_info_requested" -> ButterYellow
    "submitted_for_review", "under_review" -> PowderBlueSoft
    "approved" -> SageGreenSoft
    "closed", "rejected" -> CreamFieldSurface
    else -> CreamFieldSurface
}

private fun incidentStatusContent(status: String): Color = when (status) {
    "active" -> WarmCoral
    else -> SoftCharcoal
}

private fun decisionLabel(decision: String): String = when (decision) {
    "under_review" -> "Mark under review"
    "additional_info_requested" -> "Request more information"
    "approved" -> "Approve"
    "closed" -> "Close internal review"
    else -> humanLabel(decision)
}

private fun incidentDeviceLabel(incident: AdminIncidentDto): String =
    incident.deviceName?.takeIf { it.isNotBlank() }
        ?: listOfNotNull(incident.deviceBrand, incident.deviceModel).joinToString(" ").trim().ifBlank { "No device" }

@Composable
fun IncidentsScreen(
    state: AdminUiState,
    viewModel: AdminAppViewModel,
    onOpenIncident: (String) -> Unit,
) {
    val ops = state.operations
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.ensureIncidentsLoaded()
    }

    val filtered = ops.incidents.filter { incident ->
        query.isBlank() || listOf(
            incident.title,
            incident.category,
            incident.id,
            incident.userId,
            incident.deviceName.orEmpty(),
            incident.deviceBrand.orEmpty(),
            incident.deviceModel.orEmpty(),
            incident.aiSummary.orEmpty(),
        ).any { it.contains(query.trim(), ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            ScreenTitle(
                title = "Incidents",
                subtitle = "${ops.incidents.size} loaded · ${ops.incidents.count { it.status == "active" }} active",
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = viewModel::refreshIncidents,
                enabled = !ops.incidentsLoading,
            ) {
                if (ops.incidentsLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = SoftCharcoal,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh incidents",
                        tint = SoftCharcoal,
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!ops.incidentsError.isNullOrBlank()) {
                item { ErrorBanner(ops.incidentsError) }
            }
            item {
                AdminTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "Search incidents",
                    placeholder = "Title, category, device or incident ID",
                    leadingIcon = Icons.Rounded.Search,
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    STATUS_FILTERS.forEach { (status, label) ->
                        SelectablePill(
                            text = label,
                            selected = ops.incidentsStatusFilter == status,
                            onClick = { viewModel.setIncidentStatusFilter(status) },
                        )
                    }
                }
            }
            when {
                ops.incidentsLoading && ops.incidents.isEmpty() -> {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = SoftCharcoal)
                        }
                    }
                }

                filtered.isEmpty() -> {
                    item {
                        GuardianCard {
                            Text(
                                text = if (ops.incidents.isEmpty()) "No incidents in this view" else "No incidents match your search",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Choose another status filter or clear the search to review reports.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                else -> {
                    items(items = filtered, key = { it.id }) { incident ->
                        GuardianCard(modifier = Modifier.clickable { onOpenIncident(incident.id) }) {
                            Row(verticalAlignment = Alignment.Top) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = incident.title.ifBlank { "Untitled incident" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${categoryLabel(incident.category)} · ${incidentDeviceLabel(incident)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                StatusPill(
                                    text = incidentStatusLabel(incident.status),
                                    background = incidentStatusBackground(incident.status),
                                    contentColor = incidentStatusContent(incident.status),
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (incident.reviewStatus.isNotBlank() && incident.reviewStatus != incident.status) {
                                    StatusPill(
                                        text = "Review: ${humanLabel(incident.reviewStatus)}",
                                        background = CreamFieldSurface,
                                        contentColor = TextSecondary,
                                    )
                                }
                                if (incident.hasCaseFile) {
                                    StatusPill("Case file ready", SageGreenSoft, SoftCharcoal)
                                } else if (!incident.caseFileStatus.isNullOrBlank()) {
                                    StatusPill("Case: ${humanLabel(incident.caseFileStatus)}", CreamFieldSurface, TextSecondary)
                                }
                            }
                            if (incident.missingFields.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Missing: ${incident.missingFields.joinToString(", ") { humanLabel(it) }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = WarmCoral,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            incident.aiSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = summary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Occurred ${formatAlertTime(incident.occurredAt).ifBlank { "unknown" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "User ${shortDeviceId(incident.userId)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IncidentDetailScreen(
    state: AdminUiState,
    session: AdminSession,
    incidentId: String,
    viewModel: AdminAppViewModel,
    onBack: () -> Unit,
) {
    val ops = state.operations
    val detail = ops.incidentDetail?.takeIf { it.id == incidentId }
    var decision by remember(incidentId) { mutableStateOf("") }
    var notes by remember(incidentId) { mutableStateOf("") }

    LaunchedEffect(incidentId) {
        viewModel.loadIncidentDetail(incidentId)
    }
    LaunchedEffect(detail?.status) {
        val transitions = detail?.status?.let { REVIEW_TRANSITIONS[it] }.orEmpty()
        if (decision !in transitions) {
            decision = transitions.firstOrNull() ?: ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        DetailTopBar(
            title = "Incident detail",
            subtitle = detail?.title,
            onBack = onBack,
            onRefresh = { viewModel.loadIncidentDetail(incidentId) },
            refreshing = ops.incidentDetailLoading,
        )
        when {
            detail == null && ops.incidentDetailLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = SoftCharcoal)
                }
            }

            detail == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ErrorBanner(ops.incidentDetailError ?: "Incident not found.")
                    SecondaryActionButton(
                        text = "Retry",
                        onClick = { viewModel.loadIncidentDetail(incidentId) },
                        icon = Icons.Rounded.Refresh,
                    )
                }
            }

            else -> {
                val transitions = REVIEW_TRANSITIONS[detail.status].orEmpty()
                val canReview = transitions.isNotEmpty()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!ops.incidentDetailError.isNullOrBlank()) ErrorBanner(ops.incidentDetailError)

                    GuardianCard {
                        Row(verticalAlignment = Alignment.Top) {
                            Column(modifier = Modifier.weight(1f)) {
                                SectionLabel(categoryLabel(detail.category))
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = detail.title.ifBlank { "Untitled incident" },
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = TextPrimary,
                                )
                            }
                            if (detail.description.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StatusPill(
                                text = incidentStatusLabel(detail.status),
                                background = incidentStatusBackground(detail.status),
                                contentColor = incidentStatusContent(detail.status),
                            )
                            if (detail.reviewStatus.isNotBlank()) {
                                StatusPill(
                                    text = "Review: ${humanLabel(detail.reviewStatus)}",
                                    background = CreamFieldSurface,
                                    contentColor = TextSecondary,
                                )
                            }
                        }
                        if (detail.description.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = detail.description,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        SoftDivider()
                        Spacer(Modifier.height(12.dp))
                        LabeledRow(label = "User", value = shortDeviceId(detail.userId))
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Occurred", value = formatAlertTime(detail.occurredAt).ifBlank { "Unknown" })
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Updated", value = formatAlertTime(detail.updatedAt).ifBlank { "Unknown" })
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(
                            label = "Device",
                            value = listOfNotNull(detail.deviceBrand, detail.deviceModel)
                                .joinToString(" ").trim().ifBlank { "Not provided" },
                        )
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "IMEI (masked)", value = detail.imeiMasked?.ifBlank { null } ?: "Not provided")
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Location", value = detail.locationLabel?.ifBlank { null } ?: "Not provided")
                        detail.locationAccuracyMeters?.let { accuracy ->
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(label = "Location accuracy", value = "%.0f m".format(accuracy))
                        }
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(
                            label = "Client incident ID",
                            value = detail.clientIncidentId?.ifBlank { null } ?: "Not provided",
                        )
                    }

                    if (detail.missingFields.isNotEmpty()) {
                        GuardianCard(containerColor = WarmCoralSoft, borderColor = WarmCoral.copy(alpha = 0.3f)) {
                            SectionLabel("Missing report fields")
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = detail.missingFields.joinToString(", ") { humanLabel(it) },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                            )
                        }
                    }

                    detail.aiSummary?.takeIf { it.isNotBlank() }?.let { summary ->
                        GuardianCard(containerColor = PowderBlueSoft, borderColor = PowderBlueSoft) {
                            SectionLabel("AI summary")
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "AI summaries support reviewer triage and are not a final determination.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }
                    }

                    GuardianCard {
                        SectionLabel("Internal review")
                        Spacer(Modifier.height(10.dp))
                        if (detail.reviewerNotes != null && detail.reviewerNotes.isNotBlank()) {
                            Text(
                                text = "Current reviewer notes",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = detail.reviewerNotes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(10.dp))
                            SoftDivider()
                            Spacer(Modifier.height(10.dp))
                        }
                        NoticeBanner(ops.incidentReviewMessage)
                        ErrorBanner(ops.incidentReviewError)
                        if (!canReview) {
                            Text(
                                text = "This incident is ${incidentStatusLabel(detail.status).lowercase()} and has no further internal review decisions.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        } else {
                            Text(
                                text = "Reviewer: ${roleLabel(session.role)} · Choose the next review decision and record notes of at least 3 characters.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                            Spacer(Modifier.height(10.dp))
                            SectionLabel("Decision")
                            Spacer(Modifier.height(6.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                transitions.forEach { option ->
                                    SelectablePill(
                                        text = decisionLabel(option),
                                        selected = decision == option,
                                        onClick = { decision = option },
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            AdminTextArea(
                                value = notes,
                                onValueChange = {
                                    notes = it.take(2000)
                                    if (ops.incidentReviewError != null) viewModel.clearIncidentReviewFeedback()
                                },
                                label = "Reviewer notes (required)",
                                placeholder = "Record what you verified and why this decision is appropriate",
                                enabled = !ops.incidentReviewBusy,
                                minLines = 3,
                            )
                            Spacer(Modifier.height(10.dp))
                            SecondaryActionButton(
                                text = if (ops.incidentReviewBusy) "Saving review…" else decisionLabel(decision.ifBlank { "under_review" }),
                                onClick = {
                                    viewModel.submitIncidentReview(incidentId, decision, notes)
                                },
                                enabled = decision.isNotBlank() &&
                                    notes.trim().length >= 3 &&
                                    !ops.incidentReviewBusy,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Review decisions are audited under your admin account. This app cannot edit the owner's report, only record the internal review.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }
                    }

                    GuardianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Timeline", modifier = Modifier.weight(1f))
                            StatusPill(
                                text = detail.events.size.toString(),
                                background = CreamFieldSurface,
                                contentColor = TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        if (detail.events.isEmpty()) {
                            Text(
                                text = "No timeline events are recorded for this incident.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        } else {
                            detail.events.forEachIndexed { index, event ->
                                if (index > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    SoftDivider()
                                    Spacer(Modifier.height(8.dp))
                                }
                                IncidentEventRow(event)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IncidentEventRow(event: IncidentEventDto) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SeverityPill(
                severity = when {
                    event.eventType.contains("review", ignoreCase = true) -> "info"
                    event.eventType.contains("emergency", ignoreCase = true) -> "high"
                    else -> "info"
                },
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = humanLabel(event.eventType),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatAlertTime(event.eventTimestamp),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
        if (event.note.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = event.note,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
        if (event.actorRole.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "By ${roleLabel(event.actorRole)}",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}
