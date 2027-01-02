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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import com.aistudio.guardianai.admin.data.remote.AdminUserDetailDto
import com.aistudio.guardianai.admin.data.remote.AdminUserDto
import com.aistudio.guardianai.admin.data.remote.SessionInfo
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
import com.aistudio.guardianai.admin.ui.components.SoftDivider
import com.aistudio.guardianai.admin.ui.components.StatusPill
import com.aistudio.guardianai.admin.ui.components.formatAlertTime
import com.aistudio.guardianai.admin.ui.components.humanLabel
import com.aistudio.guardianai.admin.ui.components.isFullAdminRole
import com.aistudio.guardianai.admin.ui.components.isSuperAdminRole
import com.aistudio.guardianai.admin.ui.components.roleLabel
import com.aistudio.guardianai.admin.ui.components.shortDeviceId
import com.aistudio.guardianai.admin.ui.theme.ButterYellow
import com.aistudio.guardianai.admin.ui.theme.CreamFieldSurface
import com.aistudio.guardianai.admin.ui.theme.OnCharcoal
import com.aistudio.guardianai.admin.ui.theme.PowderBlueSoft
import com.aistudio.guardianai.admin.ui.theme.SageGreenSoft
import com.aistudio.guardianai.admin.ui.theme.SoftCharcoal
import com.aistudio.guardianai.admin.ui.theme.SoftCreamSurface
import com.aistudio.guardianai.admin.ui.theme.TextMuted
import com.aistudio.guardianai.admin.ui.theme.TextPrimary
import com.aistudio.guardianai.admin.ui.theme.TextSecondary
import com.aistudio.guardianai.admin.ui.theme.WarmCoral
import com.aistudio.guardianai.admin.ui.theme.WarmCoralSoft
import java.util.Locale

private val ROLE_OPTIONS = listOf("user", "reviewer", "operator", "admin", "super_admin")

private fun roleBadgeBackground(role: String): Color = when (role) {
    "super_admin" -> ButterYellow
    "admin" -> PowderBlueSoft
    "operator" -> SageGreenSoft
    "reviewer" -> CreamFieldSurface
    else -> CreamFieldSurface
}

private fun userStatusLabel(user: AdminUserDto): String = when {
    user.deletedAt != null -> "Deleted"
    !user.isActive && user.blockedAt != null -> "Blocked"
    !user.isActive -> "Inactive"
    else -> "Active"
}

private fun userStatusBackground(user: AdminUserDto): Color = when {
    user.deletedAt != null -> WarmCoralSoft
    !user.isActive -> WarmCoralSoft
    else -> SageGreenSoft
}

@Composable
fun UsersScreen(
    state: AdminUiState,
    session: AdminSession,
    viewModel: AdminAppViewModel,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
) {
    val ops = state.operations
    var query by remember { mutableStateOf("") }
    var roleFilter by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        viewModel.ensureUsersLoaded()
    }

    val filtered = ops.users.filter { user ->
        val matchesQuery = query.isBlank() || listOf(user.email, user.fullName, user.id)
            .any { it.contains(query.trim(), ignoreCase = true) }
        val matchesRole = roleFilter == null || user.role == roleFilter
        matchesQuery && matchesRole
    }
    val adminCount = ops.users.count { isFullAdminRole(it.role) }
    val blockedCount = ops.users.count { !it.isActive && it.deletedAt == null }
    val deletedCount = ops.users.count { it.deletedAt != null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        DetailTopBar(
            title = "Users",
            subtitle = "${ops.users.size} loaded · $adminCount admin${if (adminCount == 1) "" else "s"} · $blockedCount blocked",
            onBack = onBack,
            onRefresh = viewModel::refreshUsers,
            refreshing = ops.usersLoading,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!ops.usersError.isNullOrBlank()) {
                item { ErrorBanner(ops.usersError) }
            }
            item {
                GuardianCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricTile(
                            label = "Loaded",
                            value = ops.users.size.toString(),
                            hint = if (ops.usersIncludeDeleted) "includes deleted" else "active accounts",
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "Admins",
                            value = adminCount.toString(),
                            hint = "admin + super",
                            modifier = Modifier.weight(1f),
                        )
                        MetricTile(
                            label = "Blocked",
                            value = blockedCount.toString(),
                            hint = "$deletedCount deleted",
                            modifier = Modifier.weight(1f),
                            containerColor = if (blockedCount > 0) WarmCoralSoft else CreamFieldSurface,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectablePill(
                            text = "Active view",
                            selected = !ops.usersIncludeDeleted,
                            onClick = { viewModel.setUsersIncludeDeleted(false) },
                        )
                        SelectablePill(
                            text = "Include deleted",
                            selected = ops.usersIncludeDeleted,
                            onClick = { viewModel.setUsersIncludeDeleted(true) },
                        )
                    }
                }
            }
            item {
                AdminTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = "Search users",
                    placeholder = "Name, email or user ID",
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
                    SelectablePill("All roles", roleFilter == null, onClick = { roleFilter = null })
                    ROLE_OPTIONS.forEach { role ->
                        SelectablePill(
                            text = roleLabel(role),
                            selected = roleFilter == role,
                            onClick = { roleFilter = role },
                        )
                    }
                }
            }
            when {
                ops.usersLoading && ops.users.isEmpty() -> {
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
                                text = if (ops.users.isEmpty()) "No users to show" else "No users match this view",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Adjust the search, role filter, or deleted-account toggle.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                else -> {
                    items(items = filtered, key = { it.id }) { user ->
                        GuardianCard(modifier = Modifier.clickable { onOpenUser(user.id) }) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = user.fullName.ifBlank { user.email },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = user.email,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                StatusPill(
                                    text = userStatusLabel(user),
                                    background = userStatusBackground(user),
                                    contentColor = if (user.deletedAt != null || !user.isActive) WarmCoral else SoftCharcoal,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(
                                    text = roleLabel(user.role),
                                    background = roleBadgeBackground(user.role),
                                )
                                if (user.id == session.userId) {
                                    StatusPill("You", CreamFieldSurface, TextSecondary)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            LabeledRow(
                                label = "Last login",
                                value = formatAlertTime(user.lastLoginAt).ifBlank { "Never" },
                            )
                            if (user.deletedAt != null && user.purgeAfter != null) {
                                Spacer(Modifier.height(4.dp))
                                LabeledRow(
                                    label = "Purge after",
                                    value = formatAlertTime(user.purgeAfter),
                                    valueColor = WarmCoral,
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
fun UserDetailScreen(
    state: AdminUiState,
    session: AdminSession,
    userId: String,
    viewModel: AdminAppViewModel,
    onBack: () -> Unit,
    onOpenDevice: (String) -> Unit,
) {
    val ops = state.operations
    val detail = ops.userDetail
    var selectedRole by remember(userId) { mutableStateOf("user") }
    var showBlockDialog by remember(userId) { mutableStateOf(false) }
    var pendingRole by remember(userId) { mutableStateOf<String?>(null) }
    var pendingSessionRevoke by remember(userId) { mutableStateOf<SessionInfo?>(null) }
    var confirmAction by remember(userId) { mutableStateOf<String?>(null) }
    var purgePhrase by remember(userId) { mutableStateOf("") }
    var requested by remember(userId) { mutableStateOf(false) }

    LaunchedEffect(userId) {
        requested = true
        viewModel.loadUserDetail(userId)
    }
    LaunchedEffect(detail?.role) {
        detail?.role?.let { selectedRole = it }
        purgePhrase = ""
    }

    val purged = requested &&
        detail == null &&
        ops.userDetailUserId == null &&
        !ops.userDetailLoading &&
        !ops.userActionMessage.isNullOrBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        DetailTopBar(
            title = detail?.fullName?.ifBlank { null } ?: detail?.email ?: "User",
            subtitle = detail?.email,
            onBack = onBack,
            onRefresh = if (detail != null) {
                { viewModel.refreshUserDetail(userId) }
            } else {
                null
            },
            refreshing = ops.userDetailLoading,
        )

        when {
            purged -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NoticeBanner(ops.userActionMessage)
                    SecondaryActionButton(
                        text = "Back to users",
                        onClick = onBack,
                    )
                }
            }

            detail == null && ops.userDetailLoading -> {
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
                    ErrorBanner(ops.userDetailError ?: "User not found.")
                    SecondaryActionButton(
                        text = "Retry",
                        onClick = { viewModel.refreshUserDetail(userId) },
                    )
                }
            }

            else -> {
                val isSelf = detail.id == session.userId
                val isDeleted = detail.deletedAt != null
                val superAdmin = isSuperAdminRole(session.role)
                val canManageTarget = superAdmin || !isFullAdminRole(detail.role)
                val selectedAssignable = superAdmin || !isFullAdminRole(selectedRole)
                val canEditRole = !isSelf && !isDeleted && selectedAssignable && canManageTarget
                val canBlock = !isSelf && !isDeleted && canManageTarget
                val activeSessions = ops.userSessions.filter { it.isActive && it.revokedAt == null }
                val expectedPurgePhrase = "PURGE ${detail.email}"

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!ops.userDetailError.isNullOrBlank()) ErrorBanner(ops.userDetailError)
                    ErrorBanner(ops.userActionError)
                    NoticeBanner(ops.userActionMessage)
                    if (ops.userDetailLoading) {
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

                    GuardianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                SectionLabel("Account")
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = detail.fullName.ifBlank { detail.email },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                            }
                            StatusPill(
                                text = when {
                                    isDeleted -> "Deleted"
                                    !detail.isActive -> "Blocked"
                                    else -> "Active"
                                },
                                background = if (isDeleted || !detail.isActive) WarmCoralSoft else SageGreenSoft,
                                contentColor = if (isDeleted || !detail.isActive) WarmCoral else SoftCharcoal,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                text = roleLabel(detail.role),
                                background = roleBadgeBackground(detail.role),
                            )
                            if (isSelf) {
                                StatusPill("Your account", CreamFieldSurface, TextSecondary)
                            }
                            if (detail.mustChangePassword) {
                                StatusPill("Password change due", ButterYellow, SoftCharcoal)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        LabeledRow(label = "Email", value = detail.email)
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "User ID", value = shortDeviceId(detail.id))
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Preferred language", value = detail.preferredLanguage.uppercase(Locale.getDefault()))
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Created", value = formatAlertTime(detail.createdAt).ifBlank { "Unknown" })
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Last login", value = formatAlertTime(detail.lastLoginAt).ifBlank { "Never" })
                        Spacer(Modifier.height(6.dp))
                        LabeledRow(label = "Auth epoch", value = detail.authEpoch.toString())
                        if (detail.blockedAt != null) {
                            Spacer(Modifier.height(10.dp))
                            SoftDivider()
                            Spacer(Modifier.height(10.dp))
                            LabeledRow(label = "Blocked at", value = formatAlertTime(detail.blockedAt))
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(label = "Block reason", value = detail.blockedReason ?: "Not provided", valueColor = WarmCoral)
                        }
                        if (isDeleted) {
                            Spacer(Modifier.height(10.dp))
                            SoftDivider()
                            Spacer(Modifier.height(10.dp))
                            LabeledRow(label = "Deleted at", value = formatAlertTime(detail.deletedAt))
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(
                                label = "Restore before",
                                value = formatAlertTime(detail.purgeAfter).ifBlank { "Not set" },
                                valueColor = WarmCoral,
                            )
                        }
                    }

                    GuardianCard {
                        SectionLabel("Activity snapshot")
                        Spacer(Modifier.height(10.dp))
                        val stats = detail.stats
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                label = "Total incidents",
                                value = stats.totalIncidents.toString(),
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "Active incidents",
                                value = stats.activeIncidents.toString(),
                                modifier = Modifier.weight(1f),
                                containerColor = if (stats.activeIncidents > 0) WarmCoralSoft else CreamFieldSurface,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                label = "Guard devices",
                                value = stats.guardDevices.toString(),
                                hint = "${stats.guardDevicesOnline} online",
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "Active lockdowns",
                                value = stats.lockdownsActive.toString(),
                                modifier = Modifier.weight(1f),
                                containerColor = if (stats.lockdownsActive > 0) WarmCoralSoft else CreamFieldSurface,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MetricTile(
                                label = "Active sessions",
                                value = stats.activeSessions.toString(),
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "Admin devices",
                                value = stats.adminDevicesActive.toString(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    GuardianCard {
                        SectionLabel("Role and access")
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (isSelf) {
                                "You cannot change your own role. Ask another super admin if this is needed."
                            } else if (!canManageTarget) {
                                "Only a super admin can change another administrator account."
                            } else {
                                "Changing or downgrading a role revokes active sessions for this account."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ROLE_OPTIONS.forEach { role ->
                                SelectablePill(
                                    text = roleLabel(role),
                                    selected = selectedRole == role,
                                    onClick = {
                                        if (!isSelf && !isDeleted) selectedRole = role
                                    },
                                )
                            }
                        }
                        if (!selectedAssignable) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Only a super admin can assign administrator or super admin roles.",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmCoral,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        SecondaryActionButton(
                            text = "Update role",
                            onClick = { pendingRole = selectedRole },
                            enabled = canEditRole && selectedRole != detail.role && !ops.userActionBusy,
                        )
                    }

                    GuardianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Guard devices", modifier = Modifier.weight(1f))
                            StatusPill(
                                text = detail.guardDevices.size.toString(),
                                background = CreamFieldSurface,
                                contentColor = TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        if (detail.guardDevices.isEmpty()) {
                            Text(
                                text = "No Guard devices are linked to this account.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        } else {
                            detail.guardDevices.forEachIndexed { index, device ->
                                if (index > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    SoftDivider()
                                    Spacer(Modifier.height(8.dp))
                                }
                                UserGuardDeviceRow(device, onOpenDevice)
                            }
                        }
                    }

                    GuardianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Active sessions", modifier = Modifier.weight(1f))
                            StatusPill(
                                text = activeSessions.size.toString(),
                                background = if (activeSessions.isEmpty()) CreamFieldSurface else SageGreenSoft,
                                contentColor = TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        if (ops.userSessions.isEmpty()) {
                            Text(
                                text = "No admin-app sessions are recorded for this user.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        } else {
                            ops.userSessions.forEachIndexed { index, info ->
                                if (index > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    SoftDivider()
                                    Spacer(Modifier.height(8.dp))
                                }
                                UserSessionRow(
                                    info = info,
                                    isCurrent = info.isCurrent || info.id == session.sessionId,
                                    busy = ops.userActionBusy,
                                    onRevoke = { pendingSessionRevoke = info },
                                )
                            }
                        }
                        if (activeSessions.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            SecondaryActionButton(
                                text = "Revoke all sessions",
                                onClick = { confirmAction = "revoke_all_sessions" },
                                enabled = !ops.userActionBusy,
                            )
                        }
                    }

                    GuardianCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionLabel("Admin devices", modifier = Modifier.weight(1f))
                            StatusPill(
                                text = detail.adminDevices.size.toString(),
                                background = CreamFieldSurface,
                                contentColor = TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        if (detail.adminDevices.isEmpty()) {
                            Text(
                                text = "No enrolled admin devices.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        } else {
                            detail.adminDevices.forEachIndexed { index, device ->
                                if (index > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    SoftDivider()
                                    Spacer(Modifier.height(8.dp))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.label?.ifBlank { null } ?: "Admin device",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                        )
                                        Text(
                                            text = "${device.platform ?: "android"} · ${shortDeviceId(device.deviceId)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                        )
                                    }
                                    StatusPill(
                                        text = humanLabel(device.status),
                                        background = if (device.status == "active") SageGreenSoft else CreamFieldSurface,
                                        contentColor = if (device.status == "active") SoftCharcoal else TextSecondary,
                                    )
                                }
                            }
                        }
                    }

                    GuardianCard {
                        SectionLabel("Login and auth history")
                        Spacer(Modifier.height(8.dp))
                        if (ops.userLoginHistory.isEmpty()) {
                            Text(
                                text = "No login or authentication events recorded.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        } else {
                            ops.userLoginHistory.take(25).forEachIndexed { index, event ->
                                if (index > 0) {
                                    Spacer(Modifier.height(8.dp))
                                    SoftDivider()
                                    Spacer(Modifier.height(8.dp))
                                }
                                Row(verticalAlignment = Alignment.Top) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = humanLabel(event.action),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                        )
                                        Text(
                                            text = "Actor: ${roleLabel(event.actorRole)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                        )
                                    }
                                    Text(
                                        text = formatAlertTime(event.createdAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted,
                                    )
                                }
                            }
                        }
                    }

                    GuardianCard {
                        SectionLabel("App usage")
                        Spacer(Modifier.height(8.dp))
                        val usage = ops.userUsage
                        if (usage == null) {
                            Text(
                                text = "Usage data is unavailable for deleted, blocked or otherwise restricted accounts.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        } else {
                            LabeledRow(label = "Window", value = "${usage.windowDays} days")
                            Spacer(Modifier.height(6.dp))
                            LabeledRow(label = "Sessions", value = usage.sessions.toString())
                            if (usage.topScreens.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                SectionLabel("Top screens")
                                Spacer(Modifier.height(6.dp))
                                usage.topScreens.take(5).forEach { screen ->
                                    LabeledRow(
                                        label = humanLabel(screen.screen),
                                        value = "${screen.count} view${if (screen.count == 1) "" else "s"}",
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                            if (usage.devices.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                SectionLabel("App devices")
                                Spacer(Modifier.height(6.dp))
                                usage.devices.forEach { device ->
                                    LabeledRow(
                                        label = device.label?.ifBlank { null } ?: "Guardian device",
                                        value = listOfNotNull(
                                            device.appVersion,
                                            if (device.armed) "armed" else null,
                                            if (device.pushReady) "push ready" else null,
                                        ).joinToString(" · ").ifBlank { "No details" },
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }

                    GuardianCard {
                        SectionLabel("Account actions")
                        Spacer(Modifier.height(8.dp))
                        if (isSelf) {
                            Text(
                                text = "Account protection blocks blocking, deleting, or purging your own account from this app.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                        if (isDeleted) {
                            if (!isSelf && canManageTarget) {
                                SecondaryActionButton(
                                    text = "Restore account",
                                    onClick = { confirmAction = "restore" },
                                    enabled = !ops.userActionBusy && !isSelf,
                                )
                            }
                            if (superAdmin && !isSelf) {
                                Spacer(Modifier.height(8.dp))
                                PrimaryActionButton(
                                    text = "Permanently purge account",
                                    onClick = {
                                        purgePhrase = ""
                                        confirmAction = "purge"
                                    },
                                    enabled = !ops.userActionBusy,
                                )
                            }
                        } else {
                            if (detail.isActive) {
                                SecondaryActionButton(
                                    text = "Block account",
                                    onClick = {
                                        showBlockDialog = true
                                    },
                                    enabled = canBlock && !ops.userActionBusy,
                                )
                            } else if (canBlock) {
                                SecondaryActionButton(
                                    text = "Unblock account",
                                    onClick = { confirmAction = "unblock" },
                                    enabled = canBlock && !ops.userActionBusy,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            SecondaryActionButton(
                                text = "Soft-delete account",
                                onClick = { confirmAction = "delete" },
                                enabled = canBlock && !ops.userActionBusy,
                            )
                        }
                        if (!isSelf && !canManageTarget) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Only a super admin can block, delete, or restore another administrator account.",
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmCoral,
                            )
                        }
                    }
                }

                if (showBlockDialog) {
                    BlockUserDialog(
                        email = detail.email,
                        busy = ops.userActionBusy,
                        onDismiss = { showBlockDialog = false },
                        onConfirm = { reason ->
                            showBlockDialog = false
                            viewModel.blockUser(detail.id, reason)
                        },
                    )
                }

                pendingRole?.let { newRole ->
                    ConfirmDialog(
                        title = "Change role?",
                        body = "Change ${detail.email} from ${roleLabel(detail.role)} to ${roleLabel(newRole)}. Downgrading a role revokes active sessions.",
                        confirmLabel = "Update role",
                        destructive = isFullAdminRole(detail.role) && !isFullAdminRole(newRole),
                        busy = ops.userActionBusy,
                        onDismiss = { pendingRole = null },
                        onConfirm = {
                            pendingRole = null
                            viewModel.updateUserRole(detail.id, newRole)
                        },
                    )
                }

                pendingSessionRevoke?.let { info ->
                    ConfirmDialog(
                        title = "Revoke session?",
                        body = "This immediately signs out session ${shortDeviceId(info.id)} for ${detail.email}.",
                        confirmLabel = "Revoke session",
                        destructive = true,
                        busy = ops.userActionBusy,
                        onDismiss = { pendingSessionRevoke = null },
                        onConfirm = {
                            pendingSessionRevoke = null
                            viewModel.revokeUserSession(detail.id, info.id)
                        },
                    )
                }

                when (confirmAction) {
                    "delete" -> ConfirmDialog(
                        title = "Soft-delete account?",
                        body = "The account is disabled immediately and scheduled for permanent purge after 30 days. You can restore it before then.",
                        confirmLabel = "Soft-delete",
                        destructive = true,
                        busy = ops.userActionBusy,
                        onDismiss = { confirmAction = null },
                        onConfirm = {
                            confirmAction = null
                            viewModel.deleteUser(detail.id)
                        },
                    )

                    "restore" -> ConfirmDialog(
                        title = "Restore account?",
                        body = "The account becomes active again and its scheduled purge is cancelled.",
                        confirmLabel = "Restore",
                        destructive = false,
                        busy = ops.userActionBusy,
                        onDismiss = { confirmAction = null },
                        onConfirm = {
                            confirmAction = null
                            viewModel.restoreUser(detail.id)
                        },
                    )

                    "unblock" -> ConfirmDialog(
                        title = "Unblock account?",
                        body = "The user will be able to sign in again. Blocked sessions remain revoked until a new sign-in.",
                        confirmLabel = "Unblock",
                        destructive = false,
                        busy = ops.userActionBusy,
                        onDismiss = { confirmAction = null },
                        onConfirm = {
                            confirmAction = null
                            viewModel.unblockUser(detail.id)
                        },
                    )

                    "revoke_all_sessions" -> ConfirmDialog(
                        title = "Revoke all sessions?",
                        body = if (isSelf) {
                            "This revokes every active session for ${detail.email}, including this device. You will be signed out and must authenticate again."
                        } else {
                            "This revokes all ${activeSessions.size} active session${if (activeSessions.size == 1) "" else "s"} for ${detail.email} and rotates the account auth epoch."
                        },
                        confirmLabel = "Revoke all",
                        destructive = true,
                        busy = ops.userActionBusy,
                        onDismiss = { confirmAction = null },
                        onConfirm = {
                            confirmAction = null
                            viewModel.revokeAllUserSessions(detail.id)
                        },
                    )

                    "purge" -> AlertDialog(
                        onDismissRequest = { if (!ops.userActionBusy) confirmAction = null },
                        title = {
                            Text(
                                text = "Permanently purge account?",
                                style = MaterialTheme.typography.headlineSmall,
                                color = TextPrimary,
                            )
                        },
                        text = {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "This permanently deletes ${detail.email}, devices, incidents, and associated records without restore. This cannot be undone.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                )
                                Text(
                                    text = "Type $expectedPurgePhrase to confirm",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = TextPrimary,
                                )
                                AdminTextField(
                                    value = purgePhrase,
                                    onValueChange = { purgePhrase = it },
                                    label = "Confirmation phrase",
                                    enabled = !ops.userActionBusy,
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    confirmAction = null
                                    purgePhrase = ""
                                    viewModel.purgeUser(detail.id)
                                },
                                enabled = purgePhrase.trim() == expectedPurgePhrase && !ops.userActionBusy,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = WarmCoral,
                                    contentColor = OnCharcoal,
                                    disabledContainerColor = WarmCoral.copy(alpha = 0.4f),
                                    disabledContentColor = OnCharcoal.copy(alpha = 0.75f),
                                ),
                            ) {
                                Text("Purge permanently")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmAction = null }, enabled = !ops.userActionBusy) {
                                Text("Cancel", color = SoftCharcoal)
                            }
                        },
                        containerColor = SoftCreamSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun UserGuardDeviceRow(
    device: AdminGuardDeviceDto,
    onOpenDevice: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenDevice(device.id) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.label.ifBlank { "Guard device" },
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
            )
            Text(
                text = "${device.brand.orEmpty()} ${device.model.orEmpty()}".trim().ifBlank { shortDeviceId(device.id) },
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            StatusPill(
                text = if (device.online) "Online" else "Offline",
                background = if (device.online) SageGreenSoft else CreamFieldSurface,
                contentColor = if (device.online) SoftCharcoal else TextSecondary,
            )
            if (device.lockdownActive) {
                Spacer(Modifier.height(4.dp))
                StatusPill("Lockdown", WarmCoralSoft, WarmCoral)
            }
        }
    }
}

@Composable
private fun UserSessionRow(
    info: SessionInfo,
    isCurrent: Boolean,
    busy: Boolean,
    onRevoke: () -> Unit,
) {
    val active = info.isActive && info.revokedAt == null
    Row(verticalAlignment = Alignment.Top) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    text = if (active) "Active" else "Revoked",
                    background = if (active) SageGreenSoft else CreamFieldSurface,
                    contentColor = if (active) SoftCharcoal else TextSecondary,
                )
                if (isCurrent) {
                    Spacer(Modifier.width(6.dp))
                    StatusPill("This device", ButterYellow, SoftCharcoal)
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Session ${shortDeviceId(info.id)}",
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
            )
            Text(
                text = "Created ${formatAlertTime(info.createdAt).ifBlank { "unknown" }}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            Text(
                text = "Last used ${formatAlertTime(info.lastUsedAt).ifBlank { "never" }}",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
            info.ip?.takeIf { it.isNotBlank() }?.let { ip ->
                Text(
                    text = "IP $ip",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
            if (!active && !info.revokedReason.isNullOrBlank()) {
                Text(
                    text = humanLabel(info.revokedReason),
                    style = MaterialTheme.typography.labelSmall,
                    color = WarmCoral,
                )
            }
        }
        if (active && !isCurrent) {
            TextButton(onClick = onRevoke, enabled = !busy) {
                Text("Revoke", color = WarmCoral)
            }
        }
    }
}

@Composable
private fun BlockUserDialog(
    email: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Text(
                text = "Block account?",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "$email will be signed out of all sessions and cannot sign in until unblocked.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                AdminTextArea(
                    value = reason,
                    onValueChange = { reason = it },
                    label = "Block reason (required)",
                    placeholder = "Explain why this account is blocked",
                    enabled = !busy,
                    minLines = 2,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(reason.trim()) },
                enabled = reason.trim().length >= 3 && !busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = WarmCoral,
                    contentColor = OnCharcoal,
                    disabledContainerColor = WarmCoral.copy(alpha = 0.4f),
                    disabledContentColor = OnCharcoal.copy(alpha = 0.75f),
                ),
            ) {
                Text(if (busy) "Blocking…" else "Block account")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Cancel", color = SoftCharcoal)
            }
        },
        containerColor = SoftCreamSurface,
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    destructive: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
        },
        text = {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (destructive) WarmCoral else SoftCharcoal,
                    contentColor = OnCharcoal,
                    disabledContainerColor = SoftCharcoal.copy(alpha = 0.4f),
                    disabledContentColor = OnCharcoal.copy(alpha = 0.75f),
                ),
            ) {
                Text(if (busy) "Please wait…" else confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Cancel", color = SoftCharcoal)
            }
        },
        containerColor = SoftCreamSurface,
    )
}
