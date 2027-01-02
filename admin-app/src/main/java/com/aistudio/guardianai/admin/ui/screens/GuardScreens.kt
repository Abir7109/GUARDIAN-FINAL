package com.aistudio.guardianai.admin.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aistudio.guardianai.admin.data.AdminSession
import com.aistudio.guardianai.admin.data.remote.AdminGuardDeviceDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandDto
import com.aistudio.guardianai.admin.data.remote.GuardCommandReceiptDto
import com.aistudio.guardianai.admin.data.remote.GuardEventDto
import com.aistudio.guardianai.admin.ui.AdminAppViewModel
import com.aistudio.guardianai.admin.ui.AdminUiState
import com.aistudio.guardianai.admin.ui.components.AdminTextArea
import com.aistudio.guardianai.admin.ui.components.AdminTextField
import com.aistudio.guardianai.admin.ui.components.DetailTopBar
import com.aistudio.guardianai.admin.ui.components.ErrorBanner
import com.aistudio.guardianai.admin.ui.components.GuardianCard
import com.aistudio.guardianai.admin.ui.components.LabeledRow
import com.aistudio.guardianai.admin.ui.components.MetricTile
import com.aistudio.guardianai.admin.ui.components.NoticeBanner
import com.aistudio.guardianai.admin.ui.components.PrimaryActionButton
import com.aistudio.guardianai.admin.ui.components.ScreenTitle
import com.aistudio.guardianai.admin.ui.components.SecondaryActionButton
import com.aistudio.guardianai.admin.ui.components.SectionLabel
import com.aistudio.guardianai.admin.ui.components.SelectablePill
import com.aistudio.guardianai.admin.ui.components.SeverityPill
import com.aistudio.guardianai.admin.ui.components.SoftDivider
import com.aistudio.guardianai.admin.ui.components.StatusPill
import com.aistudio.guardianai.admin.ui.components.commandLabel
import com.aistudio.guardianai.admin.ui.components.formatAlertTime
import com.aistudio.guardianai.admin.ui.components.humanLabel
import com.aistudio.guardianai.admin.ui.components.isFullAdminRole
import com.aistudio.guardianai.admin.ui.components.shortDeviceId
import com.aistudio.guardianai.admin.ui.components.typedConfirmationPhrase
import com.aistudio.guardianai.admin.ui.theme.ButterYellow
import com.aistudio.guardianai.admin.ui.theme.CreamFieldSurface
import com.aistudio.guardianai.admin.ui.theme.OnCharcoal
import com.aistudio.guardianai.admin.ui.theme.PowderBlueSoft
import com.aistudio.guardianai.admin.ui.theme.SageGreenSoft
import com.aistudio.guardianai.admin.ui.theme.SoftCharcoal
import com.aistudio.guardianai.admin.ui.theme.SoftCreamSurface
import com.aistudio.guardianai.admin.ui.theme.SoftOutline
import com.aistudio.guardianai.admin.ui.theme.TextMuted
import com.aistudio.guardianai.admin.ui.theme.TextPrimary
import com.aistudio.guardianai.admin.ui.theme.TextSecondary
import com.aistudio.guardianai.admin.ui.theme.WarmCoral
import com.aistudio.guardianai.admin.ui.theme.WarmCoralSoft
import java.util.Locale

internal fun eligibleGuardCommands(role: String, device: AdminGuardDeviceDto?): List<String> {
    if (!isFullAdminRole(role)) return listOf("request_checkin")
    if (device?.lockdownActive == true) {
        return listOf(
            "end_lockdown",
            "stop_siren",
            "request_checkin",
            "request_location_ping",
            "sync_now",
        )
    }
    return listOf(
        "request_checkin",
        "request_location_ping",
        "sync_now",
        "engage_lockdown",
    )
}

internal fun presenceLabel(seconds: Long?): String = when {
    seconds == null -> "Last seen unknown"
    seconds < 60 -> "Last seen ${seconds}s ago"
    seconds < 3600 -> "Last seen ${seconds / 60}m ago"
    seconds < 86400 -> "Last seen ${seconds / 3600}h ago"
    else -> "Last seen ${seconds / 86400}d ago"
}

internal fun commandReceiptMessage(receipt: GuardCommandReceiptDto?): String? {
    if (receipt == null) return null
    val base = "Command accepted: ${commandLabel(receipt.command)} (${humanLabel(receipt.status)})."
    val sms = receipt.smsNotifications
    if (sms != null && sms.contacts > 0) {
        return "$base SMS notified ${sms.sent}/${sms.contacts} emergency contacts."
    }
    return base
}

@Composable
private fun GuardStatusPills(device: AdminGuardDeviceDto) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (device.lockdownActive) {
            StatusPill("Lockdown active", WarmCoralSoft, WarmCoral)
        }
        if (device.armed) {
            StatusPill("Armed", ButterYellow, SoftCharcoal)
        }
        StatusPill(
            text = if (device.online) "Online" else "Offline",
            background = if (device.online) SageGreenSoft else CreamFieldSurface,
            contentColor = if (device.online) SoftCharcoal else TextSecondary,
        )
        if (device.pendingCommands > 0) {
            StatusPill(
                text = "${device.pendingCommands} pending",
                background = PowderBlueSoft,
                contentColor = SoftCharcoal,
            )
        }
        if (device.uninstallSuspectedAt != null) {
            StatusPill("Uninstall suspected", WarmCoralSoft, WarmCoral)
        }
    }
}

@Composable
fun GuardFleetScreen(
    state: AdminUiState,
    session: AdminSession,
    viewModel: AdminAppViewModel,
    onOpenDevice: (String) -> Unit,
    onOpenLockdown: () -> Unit,
    onOpenLiveMap: () -> Unit,
) {
    val ops = state.operations
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }

    LaunchedEffect(Unit) {
        viewModel.ensureGuardLoaded()
    }

    val filtered = ops.guardDevices.filter { device ->
        val haystack = listOfNotNull(
            device.label,
            device.userEmail,
            device.userName,
            device.manufacturer,
            device.brand,
            device.model,
            device.deviceFingerprint,
            device.id,
        ).joinToString(" ")
        val matchesQuery = query.isBlank() || haystack.contains(query.trim(), ignoreCase = true)
        val matchesFilter = when (filter) {
            "online" -> device.online
            "armed" -> device.armed
            "lockdown" -> device.lockdownActive
            "pending" -> device.pendingCommands > 0
            else -> true
        }
        matchesQuery && matchesFilter
    }
    val onlineCount = ops.guardDevices.count { it.online }
    val lockdownCount = ops.guardDevices.count { it.lockdownActive }
    val pendingCount = ops.guardDevices.sumOf { it.pendingCommands }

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
                title = "Guard fleet",
                subtitle = "${ops.guardDevices.size} device${if (ops.guardDevices.size == 1) "" else "s"} · $onlineCount online",
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = viewModel::refreshGuardDevices,
                enabled = !ops.guardLoading,
            ) {
                if (ops.guardLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = SoftCharcoal,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh Guard devices",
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
            if (!ops.guardError.isNullOrBlank()) {
                item { ErrorBanner(ops.guardError) }
            }
            item {
                GuardianCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = "Online",
                            value = onlineCount.toString(),
                            hint = "of ${ops.guardDevices.size}",
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "Lockdowns",
                            value = lockdownCount.toString(),
                            hint = if (lockdownCount > 0) "Needs attention" else "All clear",
                            modifier = Modifier.weight(1f),
                            containerColor = if (lockdownCount > 0) WarmCoralSoft else CreamFieldSurface,
                        )
                        MetricTile(
                            label = "Pending",
                            value = pendingCount.toString(),
                            hint = "commands",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryActionButton(
                            text = "Lockdown center",
                            onClick = onOpenLockdown,
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Lock,
                        )
                        SecondaryActionButton(
                            text = "Live map",
                            onClick = onOpenLiveMap,
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.LocationOn,
                        )
                    }
                }
            }
            item {
                AdminTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "Search devices",
                    placeholder = "Device, owner, model or ID",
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
                    SelectablePill("All", filter == "all", onClick = { filter = "all" })
                    SelectablePill("Online", filter == "online", onClick = { filter = "online" })
                    SelectablePill("Armed", filter == "armed", onClick = { filter = "armed" })
                    SelectablePill("Lockdown", filter == "lockdown", onClick = { filter = "lockdown" })
                    SelectablePill("Pending", filter == "pending", onClick = { filter = "pending" })
                }
            }
            when {
                ops.guardLoading && ops.guardDevices.isEmpty() -> {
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
                                text = if (ops.guardDevices.isEmpty()) "No Guard devices registered yet" else "No devices match this view",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (ops.guardDevices.isEmpty()) {
                                    "Guard devices appear here after owners pair and arm the Guardian app."
                                } else {
                                    "Adjust the search or filter to see other devices."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                else -> {
                    items(items = filtered, key = { it.id }) { device ->
                        GuardianCard(modifier = Modifier.clickable { onOpenDevice(device.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = device.label.ifBlank { "${device.brand.orEmpty()} ${device.model.orEmpty()}".trim() }.ifBlank { "Guard device" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = device.userName?.takeIf { it.isNotBlank() } ?: device.userEmail ?: "Owner unavailable",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "View",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SoftCharcoal,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            GuardStatusPills(device)
                            Spacer(Modifier.height(10.dp))
                            LabeledRow(
                                label = "Last seen",
                                value = presenceLabel(device.secondsSinceSeen),
                            )
                            Spacer(Modifier.height(4.dp))
                            LabeledRow(
                                label = "Battery · network",
                                value = listOfNotNull(
                                    device.batteryPercent?.let { "$it%" },
                                    device.networkType?.takeIf { it.isNotBlank() },
                                ).joinToString(" · ").ifBlank { "Not reported" },
                            )
                            Spacer(Modifier.height(4.dp))
                            LabeledRow(
                                label = "Device ID",
                                value = shortDeviceId(device.deviceFingerprint.ifBlank { device.id }),
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class PendingGuardCommand(
    val deviceId: String,
    val deviceLabel: String,
    val command: String,
)

@Composable
private fun GuardCommandDialog(
    pending: PendingGuardCommand,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (reason: String, confirmationPhrase: String?) -> Unit,
) {
    var reason by remember(pending.deviceId, pending.command) { mutableStateOf("") }
    var typedPhrase by remember(pending.deviceId, pending.command) { mutableStateOf("") }
    val requiredPhrase = typedConfirmationPhrase(pending.command)
    val phraseMatches = requiredPhrase == null || typedPhrase == requiredPhrase
    val canSubmit = reason.trim().length >= 3 && phraseMatches && !submitting
    val guidance = when (pending.command) {
        "engage_lockdown" -> "This starts emergency lockdown on the device. Use it only for a genuine safety emergency."
        "end_lockdown" -> "This ends an active lockdown. Confirm the owner is safe before releasing it."
        "stop_siren" -> "This silences the active siren on the device. Lockdown remains active unless ended separately."
        "request_location_ping" -> "This asks the device for a fresh location update if the owner shared location access."
        "request_checkin" -> "This asks the owner to confirm they are safe."
        "sync_now" -> "This asks the device to sync queued events and refresh its status."
        else -> "Send this command to ${pending.deviceLabel}."
    }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Text(
                text = commandLabel(pending.command),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = pending.deviceLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                )
                Text(
                    text = guidance,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                AdminTextArea(
                    value = reason,
                    onValueChange = { reason = it },
                    label = "Reason (required)",
                    placeholder = "Explain why this command is needed",
                    enabled = !submitting,
                    minLines = 2,
                )
                if (requiredPhrase != null) {
                    Text(
                        text = "Type $requiredPhrase to confirm",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (typedPhrase.isNotEmpty() && !phraseMatches) WarmCoral else TextSecondary,
                    )
                    AdminTextField(
                        value = typedPhrase,
                        onValueChange = { typedPhrase = it.uppercase(Locale.getDefault()) },
                        label = "Confirmation phrase",
                        enabled = !submitting,
                    )
                }
                Text(
                    text = "Your biometrics will confirm this command before it is sent. The action is recorded in the audit log.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(reason.trim(), typedPhrase.trim().takeIf { it.isNotEmpty() })
                },
                enabled = canSubmit,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SoftCharcoal,
                    contentColor = OnCharcoal,
                    disabledContainerColor = SoftCharcoal.copy(alpha = 0.4f),
                    disabledContentColor = OnCharcoal.copy(alpha = 0.7f),
                ),
            ) {
                Text(if (submitting) "Sending…" else "Send command")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text("Cancel", color = SoftCharcoal)
            }
        },
        containerColor = SoftCreamSurface,
    )
}

@Composable
fun GuardLockdownCenterScreen(
    state: AdminUiState,
    session: AdminSession,
    viewModel: AdminAppViewModel,
    onBack: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenLiveMap: () -> Unit,
) {
    val ops = state.operations
    var pendingCommand by remember { mutableStateOf<PendingGuardCommand?>(null) }
    val canCommand = isFullAdminRole(session.role)

    LaunchedEffect(Unit) {
        viewModel.ensureGuardLoaded()
    }

    val lockdownDevices = ops.guardDevices.filter { it.lockdownActive }
    val armedDevices = ops.guardDevices.filter { it.armed && !it.lockdownActive }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        DetailTopBar(
            title = "Lockdown center",
            subtitle = "${lockdownDevices.size} active · ${ops.guardDevices.size} in fleet",
            onBack = onBack,
            onRefresh = viewModel::refreshGuardDevices,
            refreshing = ops.guardLoading,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!ops.guardError.isNullOrBlank()) {
                ErrorBanner(ops.guardError)
            }
            ErrorBanner(ops.commandError)
            NoticeBanner(commandReceiptMessage(ops.commandReceipt))

            GuardianCard(containerColor = if (lockdownDevices.isNotEmpty()) WarmCoralSoft else SageGreenSoft) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = SoftCreamSurface.copy(alpha = 0.7f),
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = if (lockdownDevices.isNotEmpty()) WarmCoral else SoftCharcoal,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (lockdownDevices.isNotEmpty()) "Lockdown needs attention" else "No active lockdowns",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = if (lockdownDevices.isNotEmpty()) {
                                "Review active devices and end lockdown only when the owner is safe."
                            } else {
                                "Armed devices stay ready if an emergency is reported."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
                if (!canCommand) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Your ${session.role.replace('_', ' ')} role can view fleet status but cannot send lockdown commands.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(12.dp))
                SecondaryActionButton(
                    text = "Open live map",
                    onClick = onOpenLiveMap,
                    icon = Icons.Rounded.LocationOn,
                )
            }

            if (lockdownDevices.isNotEmpty()) {
                SectionLabel("Active lockdowns")
                lockdownDevices.forEach { device ->
                    GuardianCard {
                        Text(
                            text = device.label.ifBlank { "Guard device" },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = device.userName?.takeIf { it.isNotBlank() } ?: device.userEmail ?: "Owner unavailable",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(10.dp))
                        GuardStatusPills(device)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryActionButton(
                                text = "Device",
                                onClick = { onOpenDevice(device.id) },
                                modifier = Modifier.weight(1f),
                            )
                            if (canCommand) {
                                SecondaryActionButton(
                                    text = "End lockdown",
                                    onClick = {
                                        viewModel.clearCommandFeedback()
                                        pendingCommand = PendingGuardCommand(
                                            deviceId = device.id,
                                            deviceLabel = device.label.ifBlank { "Guard device" },
                                            command = "end_lockdown",
                                        )
                                    },
                                    enabled = !ops.commandSubmitting,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (canCommand) {
                            Spacer(Modifier.height(8.dp))
                            SecondaryActionButton(
                                text = "Stop siren",
                                onClick = {
                                    viewModel.clearCommandFeedback()
                                    pendingCommand = PendingGuardCommand(
                                        deviceId = device.id,
                                        deviceLabel = device.label.ifBlank { "Guard device" },
                                        command = "stop_siren",
                                    )
                                },
                                enabled = !ops.commandSubmitting,
                            )
                        }
                    }
                }
            }

            if (canCommand && armedDevices.isNotEmpty()) {
                SectionLabel("Armed devices")
                armedDevices.forEach { device ->
                    GuardianCard {
                        Text(
                            text = device.label.ifBlank { "Guard device" },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = device.userName?.takeIf { it.isNotBlank() } ?: device.userEmail ?: "Owner unavailable",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(10.dp))
                        GuardStatusPills(device)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryActionButton(
                                text = "Device",
                                onClick = { onOpenDevice(device.id) },
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryActionButton(
                                text = "Engage lockdown",
                                onClick = {
                                    viewModel.clearCommandFeedback()
                                    pendingCommand = PendingGuardCommand(
                                        deviceId = device.id,
                                        deviceLabel = device.label.ifBlank { "Guard device" },
                                        command = "engage_lockdown",
                                    )
                                },
                                enabled = !ops.commandSubmitting,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (!ops.guardLoading && lockdownDevices.isEmpty() && armedDevices.isEmpty()) {
                GuardianCard {
                    Text(
                        text = if (ops.guardDevices.isEmpty()) "Fleet is empty" else "No lockdown-ready devices",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Only armed Guard devices can be placed under lockdown from this screen.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }
    }

    pendingCommand?.let { pending ->
        GuardCommandDialog(
            pending = pending,
            submitting = ops.commandSubmitting,
            onDismiss = { pendingCommand = null },
            onConfirm = { reason, phrase ->
                pendingCommand = null
                viewModel.submitGuardCommand(
                    deviceId = pending.deviceId,
                    command = pending.command,
                    reason = reason,
                    confirmationPhrase = phrase,
                    expiresInMinutes = 15,
                )
            },
        )
    }
}

@Composable
fun GuardDeviceDetailScreen(
    state: AdminUiState,
    session: AdminSession,
    deviceId: String,
    viewModel: AdminAppViewModel,
    onBack: () -> Unit,
) {
    val ops = state.operations
    val device = ops.guardDevices.firstOrNull { it.id == deviceId }
    var pendingCommand by remember { mutableStateOf<PendingGuardCommand?>(null) }

    LaunchedEffect(deviceId) {
        viewModel.loadDeviceDetail(deviceId)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        DetailTopBar(
            title = device?.label?.ifBlank { null } ?: "Guard device",
            subtitle = device?.userName?.takeIf { it.isNotBlank() } ?: device?.userEmail,
            onBack = onBack,
            onRefresh = { viewModel.refreshDeviceDetail(deviceId) },
            refreshing = ops.deviceDetailLoading,
        )

        when {
            device == null && ops.deviceDetailLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = SoftCharcoal)
                }
            }

            device == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ErrorBanner(ops.deviceDetailError ?: "Guard device not found.")
                    SecondaryActionButton(
                        text = "Retry",
                        onClick = { viewModel.refreshDeviceDetail(deviceId) },
                        icon = Icons.Rounded.Refresh,
                    )
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!ops.guardError.isNullOrBlank()) ErrorBanner(ops.guardError)
                    ErrorBanner(ops.commandError)
                    NoticeBanner(commandReceiptMessage(ops.commandReceipt))
                    if (!ops.deviceDetailError.isNullOrBlank()) ErrorBanner(ops.deviceDetailError)

                    GuardianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                SectionLabel("Guard device")
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = device.label.ifBlank { "Guard device" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "${device.brand.orEmpty()} ${device.model.orEmpty()}".trim().ifBlank { "Model unknown" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (device.lockdownActive) WarmCoralSoft else CreamFieldSurface,
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = if (device.lockdownActive) Icons.Rounded.Lock else Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (device.lockdownActive) WarmCoral else SoftCharcoal,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        GuardStatusPills(device)
                        Spacer(Modifier.height(12.dp))
                        LabeledRow(label = "Owner", value = device.userName?.takeIf { it.isNotBlank() } ?: "Not provided")
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Owner email", value = device.userEmail ?: "Not provided")
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Presence", value = presenceLabel(device.secondsSinceSeen))
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Last heartbeat", value = formatAlertTime(device.lastHeartbeatAt).ifBlank { "Unavailable" })
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Device ID", value = shortDeviceId(device.deviceFingerprint.ifBlank { device.id }))
                    }

                    GuardianCard {
                        SectionLabel("Telemetry")
                        Spacer(Modifier.height(10.dp))
                        LabeledRow(
                            label = "Battery",
                            value = device.batteryPercent?.let { "$it%" } ?: "Not reported",
                        )
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Network", value = device.networkType?.let(::humanLabel) ?: "Not reported")
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "SIM state", value = device.simState?.let(::humanLabel) ?: "Not reported")
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "App version", value = device.appVersion ?: "Not reported")
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Android", value = device.androidVersion ?: "Not reported")
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Security patch", value = device.securityPatch ?: "Not reported")
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(
                            label = "Push ready",
                            value = if (device.pushReady) "Yes" else "No",
                            valueColor = if (device.pushReady) TextPrimary else WarmCoral,
                        )
                    }

                    GuardianCard {
                        SectionLabel("Protection readiness")
                        Spacer(Modifier.height(10.dp))
                        val controls = listOf(
                            "Protection service" to device.protectionServiceRunning,
                            "Secure lock" to device.secureLock,
                            "Device admin" to device.deviceAdmin,
                            "Accessibility" to device.accessibilityEnabled,
                            "Overlay protection" to device.overlayEnabled,
                            "Notification listener" to device.notificationListener,
                        )
                        val activeCount = controls.count { it.second }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$activeCount of ${controls.size} controls active",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            StatusPill(
                                text = if (activeCount == controls.size) "Ready" else "$activeCount/${controls.size}",
                                background = if (activeCount == controls.size) SageGreenSoft else ButterYellow,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        controls.forEach { (label, enabled) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (enabled) Icons.Rounded.CheckCircle else Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = if (enabled) SoftCharcoal else WarmCoral,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (enabled) TextPrimary else TextSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = if (enabled) "Active" else "Inactive",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (enabled) TextSecondary else WarmCoral,
                                )
                            }
                        }
                        if (device.uninstallSuspectedAt != null) {
                            Spacer(Modifier.height(8.dp))
                            ErrorBanner(
                                "Uninstall suspected: ${device.uninstallSuspectedReason ?: "device stopped reporting"}",
                            )
                        }
                    }

                    GuardianCard {
                        SectionLabel("Location and emergency contact")
                        Spacer(Modifier.height(10.dp))
                        LabeledRow(
                            label = "Location sharing",
                            value = if (device.locationSharing) "Allowed" else "Off",
                            valueColor = if (device.locationSharing) TextPrimary else WarmCoral,
                        )
                        if (device.lastLatitude != null && device.lastLongitude != null) {
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(
                                label = "Last coordinates",
                                value = "%.5f, %.5f".format(Locale.US, device.lastLatitude, device.lastLongitude),
                            )
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(
                                label = "Location age",
                                value = device.locationAgeSeconds?.let(::presenceLabel)?.removePrefix("Last seen ") ?: "Unknown",
                            )
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(
                                label = "Location source",
                                value = device.lastLocationSource?.let(::humanLabel) ?: "Unknown",
                            )
                        } else {
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(label = "Last coordinates", value = "Not available")
                        }
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Location updated", value = formatAlertTime(device.lastLocationAt).ifBlank { "Unavailable" })
                        Spacer(Modifier.height(10.dp))
                        SoftDivider()
                        Spacer(Modifier.height(10.dp))
                        val contact = device.emergencyContact
                        if (contact == null) {
                            Text(
                                text = "No emergency contact on file.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        } else {
                            LabeledRow(label = "Name", value = contact.name.ifBlank { "Not provided" })
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(label = "Relationship", value = contact.relationshipLabel?.ifBlank { null } ?: "Not provided")
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(label = "Phone", value = contact.phoneMasked?.ifBlank { null } ?: "Masked")
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(
                                label = "Emergency consent",
                                value = if (contact.emergencyConsent) "Granted" else "Not granted",
                                valueColor = if (contact.emergencyConsent) TextPrimary else WarmCoral,
                            )
                        }
                    }

                    GuardianCard {
                        SectionLabel("Command center")
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (device.lockdownActive) {
                                "Lockdown is active. End it only after confirming the owner is safe."
                            } else {
                                "Commands are delivered on the device's next connection. Destructive commands need typed confirmation and biometric approval."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        if (!isFullAdminRole(session.role)) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Your ${session.role.replace('_', ' ')} role can send check-in requests only.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            eligibleGuardCommands(session.role, device).forEach { command ->
                                val locationBlocked = command == "request_location_ping" && !device.locationSharing
                                val destructive = command in setOf("engage_lockdown", "end_lockdown", "stop_siren")
                                if (destructive) {
                                    PrimaryActionButton(
                                        text = commandLabel(command),
                                        onClick = {
                                            viewModel.clearCommandFeedback()
                                            pendingCommand = PendingGuardCommand(
                                                deviceId = device.id,
                                                deviceLabel = device.label.ifBlank { "Guard device" },
                                                command = command,
                                            )
                                        },
                                        enabled = !ops.commandSubmitting,
                                    )
                                } else {
                                    SecondaryActionButton(
                                        text = commandLabel(command),
                                        onClick = {
                                            viewModel.clearCommandFeedback()
                                            pendingCommand = PendingGuardCommand(
                                                deviceId = device.id,
                                                deviceLabel = device.label.ifBlank { "Guard device" },
                                                command = command,
                                            )
                                        },
                                        enabled = !ops.commandSubmitting && !locationBlocked,
                                    )
                                }
                                if (locationBlocked) {
                                    Text(
                                        text = "Location sharing is off for this device. The owner must allow it before a ping can be requested.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                    )
                                }
                            }
                        }
                    }

                    GuardianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Recent commands", modifier = Modifier.weight(1f))
                            StatusPill(
                                text = ops.deviceCommands.size.toString(),
                                background = CreamFieldSurface,
                                contentColor = TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        when {
                            ops.deviceDetailLoading && ops.deviceCommands.isEmpty() -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = SoftCharcoal,
                                        strokeWidth = 2.dp,
                                    )
                                }
                            }

                            ops.deviceCommands.isEmpty() -> {
                                Text(
                                    text = "No commands have been issued for this device.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }

                            else -> {
                                ops.deviceCommands.take(15).forEachIndexed { index, command ->
                                    if (index > 0) {
                                        Spacer(Modifier.height(8.dp))
                                        SoftDivider()
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    GuardCommandRow(
                                        command = command,
                                        canCancel = isFullAdminRole(session.role) &&
                                            command.status in setOf("pending", "delivered"),
                                        cancelling = ops.cancellingCommandId == command.id,
                                        onCancel = {
                                            viewModel.cancelGuardCommand(command.id, device.id)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    GuardianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Device events", modifier = Modifier.weight(1f))
                            StatusPill(
                                text = ops.deviceEvents.size.toString(),
                                background = CreamFieldSurface,
                                contentColor = TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        when {
                            ops.deviceDetailLoading && ops.deviceEvents.isEmpty() -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = SoftCharcoal,
                                        strokeWidth = 2.dp,
                                    )
                                }
                            }

                            ops.deviceEvents.isEmpty() -> {
                                Text(
                                    text = "No Guard events reported by this device.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                            }

                            else -> {
                                ops.deviceEvents.take(15).forEachIndexed { index, event ->
                                    if (index > 0) {
                                        Spacer(Modifier.height(8.dp))
                                        SoftDivider()
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    GuardEventRow(event)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingCommand?.let { pending ->
        GuardCommandDialog(
            pending = pending,
            submitting = ops.commandSubmitting,
            onDismiss = { pendingCommand = null },
            onConfirm = { reason, phrase ->
                pendingCommand = null
                viewModel.submitGuardCommand(
                    deviceId = pending.deviceId,
                    command = pending.command,
                    reason = reason,
                    confirmationPhrase = phrase,
                    expiresInMinutes = 15,
                )
            },
        )
    }
}

@Composable
private fun GuardCommandRow(
    command: GuardCommandDto,
    canCancel: Boolean,
    cancelling: Boolean,
    onCancel: () -> Unit,
) {
    Row(verticalAlignment = Alignment.Top) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = commandLabel(command.command),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusPill(
                    text = humanLabel(command.status),
                    background = when (command.status) {
                        "acknowledged", "completed", "executed" -> SageGreenSoft
                        "cancelled", "expired", "failed" -> WarmCoralSoft
                        "pending", "delivered" -> PowderBlueSoft
                        else -> CreamFieldSurface
                    },
                    contentColor = if (command.status in setOf("failed", "expired")) WarmCoral else SoftCharcoal,
                )
            }
            command.reason?.takeIf { it.isNotBlank() }?.let { reason ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Reason: $reason",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            command.lastError?.takeIf { it.isNotBlank() }?.let { error ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmCoral,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = formatAlertTime(command.requestedAt),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
        if (canCancel) {
            TextButton(onClick = onCancel, enabled = !cancelling) {
                if (cancelling) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = SoftCharcoal,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text("Cancel", color = WarmCoral)
                }
            }
        }
    }
}

@Composable
private fun GuardEventRow(event: GuardEventDto) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SeverityPill(event.severity)
            Spacer(Modifier.width(8.dp))
            Text(
                text = humanLabel(event.eventType),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = formatAlertTime(event.occurredAt),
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
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (event.latitude != null && event.longitude != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "%.5f, %.5f".format(Locale.US, event.latitude, event.longitude),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}
