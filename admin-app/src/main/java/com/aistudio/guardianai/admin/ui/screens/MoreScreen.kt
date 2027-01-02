package com.aistudio.guardianai.admin.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.aistudio.guardianai.admin.data.AdminSession
import com.aistudio.guardianai.admin.ui.AdminUiState
import com.aistudio.guardianai.admin.ui.components.GuardianCard
import com.aistudio.guardianai.admin.ui.components.ScreenTitle
import com.aistudio.guardianai.admin.ui.components.SectionLabel
import com.aistudio.guardianai.admin.ui.components.StatusPill
import com.aistudio.guardianai.admin.ui.components.isFullAdminRole
import com.aistudio.guardianai.admin.ui.components.roleLabel
import com.aistudio.guardianai.admin.ui.components.shortDeviceId
import com.aistudio.guardianai.admin.ui.theme.ButterYellow
import com.aistudio.guardianai.admin.ui.theme.CreamFieldSurface
import com.aistudio.guardianai.admin.ui.theme.SageGreenSoft
import com.aistudio.guardianai.admin.ui.theme.SoftCharcoal
import com.aistudio.guardianai.admin.ui.theme.TextPrimary
import com.aistudio.guardianai.admin.ui.theme.TextSecondary
import com.aistudio.guardianai.admin.ui.theme.WarmCoral
import com.aistudio.guardianai.admin.ui.theme.WarmCoralSoft

@Composable
fun MoreScreen(
    state: AdminUiState,
    session: AdminSession,
    onOpenAlerts: () -> Unit,
    onOpenUsers: () -> Unit,
    onOpenLiveMap: () -> Unit,
    onOpenLockdown: () -> Unit,
    onOpenSettings: () -> Unit,
    onLock: () -> Unit,
) {
    val ops = state.operations
    val dashboard = ops.dashboard
    val fullAdmin = isFullAdminRole(session.role)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle(
            title = "More",
            subtitle = "${roleLabel(session.role)} workspace and shortcuts",
        )

        GuardianCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CreamFieldSurface,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = SoftCharcoal,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = session.fullName.ifBlank { session.email },
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = session.email,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                StatusPill(
                    text = roleLabel(session.role),
                    background = if (fullAdmin) ButterYellow else SageGreenSoft,
                )
            }
            Spacer(Modifier.height(10.dp))
            StatusPill(
                text = "Trusted device ${shortDeviceId(session.deviceRecordId)}",
                background = CreamFieldSurface,
                contentColor = TextSecondary,
            )
        }

        GuardianCard {
            SectionLabel("Operational snapshot")
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoreMetric(
                    label = "Active incidents",
                    value = dashboard?.metrics?.activeIncidents?.toString() ?: "—",
                    tone = if ((dashboard?.metrics?.activeIncidents ?: 0) > 0) WarmCoralSoft else CreamFieldSurface,
                    modifier = Modifier.weight(1f),
                )
                MoreMetric(
                    label = "Lockdowns",
                    value = dashboard?.metrics?.guardLockdownsActive?.toString() ?: "—",
                    tone = if ((dashboard?.metrics?.guardLockdownsActive ?: 0) > 0) WarmCoralSoft else CreamFieldSurface,
                    modifier = Modifier.weight(1f),
                )
                MoreMetric(
                    label = "Guard online",
                    value = dashboard?.metrics?.let { "${it.guardDevicesOnline}/${it.guardDevices}" } ?: "—",
                    tone = CreamFieldSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        GuardianCard {
            SectionLabel("Workspaces")
            Spacer(Modifier.height(6.dp))
            MoreMenuRow(
                icon = Icons.Rounded.Notifications,
                title = "Alerts",
                subtitle = if (state.unreadAlerts > 0) {
                    "${state.unreadAlerts} unread · ${state.alerts.size} loaded"
                } else {
                    "${state.alerts.size} loaded · inbox up to date"
                },
                badge = state.unreadAlerts.takeIf { it > 0 },
                onClick = onOpenAlerts,
            )
            MoreMenuRow(
                icon = Icons.Rounded.LocationOn,
                title = "Live map",
                subtitle = if (dashboard != null) {
                    "${dashboard.metrics.guardDevices} Guard devices · emergencies and shutdown alerts"
                } else {
                    "Devices, active emergencies and shutdown alerts"
                },
                onClick = onOpenLiveMap,
            )
            MoreMenuRow(
                icon = Icons.Rounded.Lock,
                title = "Lockdown center",
                subtitle = if ((dashboard?.metrics?.guardLockdownsActive ?: 0) > 0) {
                    "${dashboard?.metrics?.guardLockdownsActive} active lockdown${if (dashboard?.metrics?.guardLockdownsActive == 1) "" else "s"}"
                } else {
                    "Review lockdowns and send Guard commands"
                },
                badge = dashboard?.metrics?.guardLockdownsActive?.takeIf { it > 0 },
                onClick = onOpenLockdown,
            )
            if (fullAdmin) {
                MoreMenuRow(
                    icon = Icons.Rounded.Shield,
                    title = "Users",
                    subtitle = "Accounts, roles, sessions, login history and purge",
                    onClick = onOpenUsers,
                )
            }
            MoreMenuRow(
                icon = Icons.Rounded.Settings,
                title = "Settings",
                subtitle = "Account, device security and notifications",
                onClick = onOpenSettings,
                showDivider = false,
            )
        }

        if (!fullAdmin) {
            GuardianCard(containerColor = CreamFieldSurface, borderColor = CreamFieldSurface) {
                SectionLabel("Role limits")
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (session.role == "operator") {
                        "Operators can view fleet operations and send safe Guard check-in commands. Users, admin devices and lockdown controls stay hidden."
                    } else {
                        "Reviewers have read-only access. Commands, user management and admin settings stay hidden."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }

        GuardianCard {
            SectionLabel("Quick lock")
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Lock the console immediately without signing out. Your trusted device stays enrolled.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onLock),
                shape = RoundedCornerShape(22.dp),
                color = SoftCharcoal,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = ButterYellow,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Lock app now",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFFFFCF7),
                    )
                }
            }
        }

        Text(
            text = "Guardian Admin Control ${com.aistudio.guardianai.admin.BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        )
    }
}

@Composable
private fun MoreMetric(
    label: String,
    value: String,
    tone: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.height(84.dp),
        shape = RoundedCornerShape(18.dp),
        color = tone,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 2,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = if (tone == WarmCoralSoft) WarmCoral else TextPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MoreMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    badge: Int? = null,
    showDivider: Boolean = true,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CreamFieldSurface,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SoftCharcoal,
                    modifier = Modifier.padding(10.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
            }
            if (badge != null && badge > 0) {
                StatusPill(
                    text = if (badge > 99) "99+" else badge.toString(),
                    background = WarmCoralSoft,
                    contentColor = WarmCoral,
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = "Open",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
        }
        if (showDivider) {
            androidx.compose.material3.HorizontalDivider(color = androidx.compose.ui.graphics.Color(0x1E242322))
        }
    }
}
