package com.aistudio.guardianai.admin.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.aistudio.guardianai.admin.data.AdminSession
import com.aistudio.guardianai.admin.data.remote.AdminAlertDto
import com.aistudio.guardianai.admin.ui.AdminAppViewModel
import com.aistudio.guardianai.admin.ui.AdminUiState
import com.aistudio.guardianai.admin.ui.components.BrandMark
import com.aistudio.guardianai.admin.ui.components.DetailTopBar
import com.aistudio.guardianai.admin.ui.components.ErrorBanner
import com.aistudio.guardianai.admin.ui.components.GuardianCard
import com.aistudio.guardianai.admin.ui.components.LabeledRow
import com.aistudio.guardianai.admin.ui.components.MetricTile
import com.aistudio.guardianai.admin.ui.components.QuickActionTile
import com.aistudio.guardianai.admin.ui.components.SecondaryActionButton
import com.aistudio.guardianai.admin.ui.components.SectionLabel
import com.aistudio.guardianai.admin.ui.components.ScreenTitle
import com.aistudio.guardianai.admin.ui.components.SeverityPill
import com.aistudio.guardianai.admin.ui.components.SoftDivider
import com.aistudio.guardianai.admin.ui.components.StatusPill
import com.aistudio.guardianai.admin.ui.components.categoryLabel
import com.aistudio.guardianai.admin.ui.components.formatAlertTime
import com.aistudio.guardianai.admin.ui.components.humanLabel
import com.aistudio.guardianai.admin.ui.components.isFullAdminRole
import com.aistudio.guardianai.admin.ui.components.roleLabel
import com.aistudio.guardianai.admin.ui.components.shortDeviceId
import com.aistudio.guardianai.admin.ui.theme.ButterYellow
import com.aistudio.guardianai.admin.ui.theme.ButterYellowSoft
import com.aistudio.guardianai.admin.ui.theme.CreamFieldSurface
import com.aistudio.guardianai.admin.ui.theme.OnCharcoal
import com.aistudio.guardianai.admin.ui.theme.SageGreenSoft
import com.aistudio.guardianai.admin.ui.theme.SoftCharcoal
import com.aistudio.guardianai.admin.ui.theme.SoftCreamSurface
import com.aistudio.guardianai.admin.ui.theme.SoftOutline
import com.aistudio.guardianai.admin.ui.theme.TextMuted
import com.aistudio.guardianai.admin.ui.theme.TextPrimary
import com.aistudio.guardianai.admin.ui.theme.TextSecondary
import com.aistudio.guardianai.admin.ui.theme.WarmCoral
import com.aistudio.guardianai.admin.ui.theme.WarmCoralSoft
import com.aistudio.guardianai.admin.ui.theme.WarmIvory
import java.util.Calendar
import java.util.Locale

@Composable
fun AdminUnlockedApp(
    state: AdminUiState,
    session: AdminSession,
    viewModel: AdminAppViewModel,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_HOME
    val openDevice: (String) -> Unit = { deviceId ->
        navController.navigate("guard/$deviceId")
    }
    val openIncident: (String) -> Unit = { incidentId ->
        navController.navigate("incidents/$incidentId")
    }
    val openUser: (String) -> Unit = { userId ->
        navController.navigate("users/$userId")
    }
    val openLiveMap: () -> Unit = {
        navController.navigate(ROUTE_LIVE_MAP) { launchSingleTop = true }
    }

    LaunchedEffect(state.alertOpenRequests) {
        if (state.alertOpenRequests > 0) {
            navController.navigate(ROUTE_ALERTS) {
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = WarmIvory,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            FloatingDock(
                currentRoute = currentRoute,
                unreadAlerts = state.unreadAlerts,
                onSelect = { route ->
                    navController.navigate(route) {
                        popUpTo(ROUTE_HOME) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
            )
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = ROUTE_HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(ROUTE_HOME) {
                HomeScreen(
                    state = state,
                    session = session,
                    onOpenAlerts = {
                        navController.navigate(ROUTE_ALERTS) { launchSingleTop = true }
                    },
                    onOpenIncidents = {
                        navController.navigate(ROUTE_INCIDENTS) { launchSingleTop = true }
                    },
                    onOpenGuard = {
                        navController.navigate(ROUTE_GUARD) { launchSingleTop = true }
                    },
                    onOpenLockdown = {
                        navController.navigate(ROUTE_LOCKDOWN) { launchSingleTop = true }
                    },
                    onOpenLiveMap = openLiveMap,
                    onOpenUsers = {
                        navController.navigate(ROUTE_USERS) { launchSingleTop = true }
                    },
                    onRefreshDashboard = viewModel::refreshDashboard,
                    onLock = viewModel::lockNow,
                    onRefreshPush = viewModel::refreshPushStatus,
                )
            }
            composable(ROUTE_INCIDENTS) {
                IncidentsScreen(
                    state = state,
                    viewModel = viewModel,
                    onOpenIncident = openIncident,
                )
            }
            composable(
                route = ROUTE_INCIDENT_DETAIL,
                arguments = listOf(navArgument(ARG_INCIDENT_ID) { type = NavType.StringType }),
            ) { entry ->
                val incidentId = entry.arguments?.getString(ARG_INCIDENT_ID).orEmpty()
                IncidentDetailScreen(
                    state = state,
                    session = session,
                    incidentId = incidentId,
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(ROUTE_GUARD) {
                GuardFleetScreen(
                    state = state,
                    session = session,
                    viewModel = viewModel,
                    onOpenDevice = openDevice,
                    onOpenLockdown = {
                        navController.navigate(ROUTE_LOCKDOWN) { launchSingleTop = true }
                    },
                    onOpenLiveMap = openLiveMap,
                )
            }
            composable(
                route = ROUTE_GUARD_DEVICE,
                arguments = listOf(navArgument(ARG_DEVICE_ID) { type = NavType.StringType }),
            ) { entry ->
                val deviceId = entry.arguments?.getString(ARG_DEVICE_ID).orEmpty()
                GuardDeviceDetailScreen(
                    state = state,
                    session = session,
                    deviceId = deviceId,
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(ROUTE_LOCKDOWN) {
                GuardLockdownCenterScreen(
                    state = state,
                    session = session,
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onOpenDevice = openDevice,
                    onOpenLiveMap = openLiveMap,
                )
            }
            composable(ROUTE_LIVE_MAP) {
                LiveMapScreen(
                    state = state,
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onOpenDevice = openDevice,
                    onOpenIncident = openIncident,
                )
            }
            composable(ROUTE_USERS) {
                if (isFullAdminRole(session.role)) {
                    UsersScreen(
                        state = state,
                        session = session,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenUser = openUser,
                    )
                } else {
                    RoleRestrictedScreen(
                        title = "Users",
                        message = "User management requires an administrator or super admin role.",
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(
                route = ROUTE_USER_DETAIL,
                arguments = listOf(navArgument(ARG_USER_ID) { type = NavType.StringType }),
            ) { entry ->
                val userId = entry.arguments?.getString(ARG_USER_ID).orEmpty()
                if (isFullAdminRole(session.role)) {
                    UserDetailScreen(
                        state = state,
                        session = session,
                        userId = userId,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onOpenDevice = openDevice,
                    )
                } else {
                    RoleRestrictedScreen(
                        title = "User detail",
                        message = "User management requires an administrator or super admin role.",
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(ROUTE_MORE) {
                MoreScreen(
                    state = state,
                    session = session,
                    onOpenAlerts = {
                        navController.navigate(ROUTE_ALERTS) { launchSingleTop = true }
                    },
                    onOpenUsers = {
                        navController.navigate(ROUTE_USERS) { launchSingleTop = true }
                    },
                    onOpenLiveMap = openLiveMap,
                    onOpenLockdown = {
                        navController.navigate(ROUTE_LOCKDOWN) { launchSingleTop = true }
                    },
                    onOpenSettings = {
                        navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                    },
                    onLock = viewModel::lockNow,
                )
            }
            composable(ROUTE_ALERTS) {
                AlertsScreen(
                    state = state,
                    onRefresh = viewModel::refreshAlerts,
                    onMarkRead = viewModel::markAlertRead,
                    onMarkAllRead = viewModel::markAllAlertsRead,
                    onConsumePendingAlert = viewModel::consumePendingAlert,
                )
            }
            composable(ROUTE_SETTINGS) {
                SettingsScreen(
                    state = state,
                    session = session,
                    viewModel = viewModel,
                )
            }
        }
    }
}

@Composable
private fun RoleRestrictedScreen(
    title: String,
    message: String,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DetailTopBar(
            title = title,
            subtitle = "Role restricted",
            onBack = onBack,
        )
        ErrorBanner(message)
    }
}

@Composable
private fun FloatingDock(
    currentRoute: String,
    unreadAlerts: Int,
    onSelect: (String) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            color = SoftCharcoal,
            shadowElevation = 8.dp,
        ) {
            Row(
                modifier = Modifier.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DockItem(
                    label = "Home",
                    icon = Icons.Rounded.Home,
                    selected = isDockRouteSelected(currentRoute, ROUTE_HOME),
                    badgeCount = 0,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(ROUTE_HOME) },
                )
                DockItem(
                    label = "Incidents",
                    icon = Icons.Rounded.Warning,
                    selected = isDockRouteSelected(currentRoute, ROUTE_INCIDENTS),
                    badgeCount = 0,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(ROUTE_INCIDENTS) },
                )
                DockItem(
                    label = "Guard",
                    icon = Icons.Rounded.Shield,
                    selected = isDockRouteSelected(currentRoute, ROUTE_GUARD),
                    badgeCount = 0,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(ROUTE_GUARD) },
                )
                DockItem(
                    label = "More",
                    icon = Icons.Rounded.MoreHoriz,
                    selected = isDockRouteSelected(currentRoute, ROUTE_MORE),
                    badgeCount = unreadAlerts,
                    modifier = Modifier.weight(1f),
                    onClick = { onSelect(ROUTE_MORE) },
                )
            }
        }
    }
}

private fun isDockRouteSelected(currentRoute: String, dockRoute: String): Boolean = when (dockRoute) {
    ROUTE_HOME -> currentRoute == ROUTE_HOME
    ROUTE_INCIDENTS -> currentRoute == ROUTE_INCIDENTS || currentRoute == ROUTE_INCIDENT_DETAIL
    ROUTE_GUARD -> currentRoute == ROUTE_GUARD ||
        currentRoute == ROUTE_GUARD_DEVICE ||
        currentRoute == ROUTE_LOCKDOWN

    ROUTE_MORE -> currentRoute == ROUTE_MORE ||
        currentRoute == ROUTE_ALERTS ||
        currentRoute == ROUTE_USERS ||
        currentRoute == ROUTE_USER_DETAIL ||
        currentRoute == ROUTE_LIVE_MAP ||
        currentRoute == ROUTE_SETTINGS

    else -> false
}

@Composable
private fun DockItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val background = if (selected) ButterYellow else Color.Transparent
    val contentColor = if (selected) SoftCharcoal else OnCharcoal.copy(alpha = 0.82f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(background)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp),
            )
            if (badgeCount > 0) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = WarmCoral,
                    modifier = Modifier.padding(start = 14.dp),
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = OnCharcoal,
                    )
                }
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun HomeScreen(
    state: AdminUiState,
    session: AdminSession,
    onOpenAlerts: () -> Unit,
    onOpenIncidents: () -> Unit,
    onOpenGuard: () -> Unit,
    onOpenLockdown: () -> Unit,
    onOpenLiveMap: () -> Unit,
    onOpenUsers: () -> Unit,
    onRefreshDashboard: () -> Unit,
    onLock: () -> Unit,
    onRefreshPush: () -> Unit,
) {
    val hour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val greeting = when {
        hour < 12 -> "Good morning"
        hour < 18 -> "Good afternoon"
        else -> "Good evening"
    }
    val firstName = session.fullName.trim().substringBefore(' ')
        .takeIf { it.isNotBlank() && it != session.email }
    val keySummary = state.keySummary
    val ops = state.operations
    val dashboard = ops.dashboard
    val metrics = dashboard?.metrics
    val fullAdmin = isFullAdminRole(session.role)

    LaunchedEffect(Unit) {
        if (ops.dashboard == null && !ops.dashboardLoading) {
            onRefreshDashboard()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandMark(size = 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Guardian Admin Control",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = roleLabel(session.role),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
            }
            Box(contentAlignment = Alignment.TopEnd) {
                Surface(
                    shape = CircleShape,
                    color = SoftCreamSurface,
                    border = BorderStroke(1.dp, SoftOutline),
                ) {
                    IconButton(onClick = onOpenAlerts) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = "Open alerts",
                            tint = SoftCharcoal,
                        )
                    }
                }
                if (state.unreadAlerts > 0) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = WarmCoral,
                    ) {
                        Text(
                            text = if (state.unreadAlerts > 99) "99+" else state.unreadAlerts.toString(),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = OnCharcoal,
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = CircleShape,
                color = SoftCreamSurface,
                border = BorderStroke(1.dp, SoftOutline),
            ) {
                IconButton(onClick = onLock) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Lock app",
                        tint = SoftCharcoal,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel("Command center")
            Text(
                text = "$greeting${firstName?.let { ", $it" } ?: ""}",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Text(
                text = session.email,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }

        GuardianCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = SoftCharcoal,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Security status",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = "Protected",
                    background = SageGreenSoft,
                )
            }
            Spacer(Modifier.height(14.dp))
            LabeledRow(
                label = "Biometric key",
                value = keySummary?.securityLevelLabel ?: "Enrolled",
            )
            Spacer(Modifier.height(8.dp))
            LabeledRow(
                label = "Trusted device",
                value = "Active · ${shortDeviceId(session.deviceRecordId)}",
            )
            Spacer(Modifier.height(8.dp))
            LabeledRow(
                label = "Push notifications",
                value = state.pushStatus,
            )
            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = onRefreshPush,
                enabled = !state.pushBusy,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Refresh push registration", color = SoftCharcoal)
            }
        }

        GuardianCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionLabel("Alerts")
                        Text(
                            text = if (state.unreadAlerts > 0) {
                                "${state.unreadAlerts} unread alert${if (state.unreadAlerts == 1) "" else "s"}"
                            } else {
                                "All caught up"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CreamFieldSurface,
                ) {
                    IconButton(onClick = onOpenAlerts) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = "Open alerts",
                            tint = SoftCharcoal,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (state.alertsError != null) {
                    "Alert sync needs attention. Open alerts to retry."
                } else if (state.alertsLoading && state.alerts.isEmpty()) {
                    "Checking for the latest admin alerts…"
                } else {
                    "Emergency, guard, user and AI alerts appear in your inbox with private lock-screen notifications."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(12.dp))
            SecondaryActionButton(
                text = "Open alerts inbox",
                onClick = onOpenAlerts,
                icon = Icons.Rounded.Notifications,
            )
        }

        GuardianCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("Command center", modifier = Modifier.weight(1f))
                if (ops.dashboardLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = SoftCharcoal,
                        strokeWidth = 2.dp,
                    )
                } else {
                    TextButton(
                        onClick = onRefreshDashboard,
                        enabled = !ops.dashboardLoading,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh", color = SoftCharcoal)
                    }
                }
            }
            ErrorBanner(ops.dashboardError)
            if (metrics != null) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile(
                        label = "Active incidents",
                        value = metrics.activeIncidents.toString(),
                        hint = "${metrics.awaitingReview} awaiting review",
                        modifier = Modifier.weight(1f),
                        containerColor = if (metrics.activeIncidents > 0) WarmCoralSoft else CreamFieldSurface,
                    )
                    MetricTile(
                        label = "Lockdowns",
                        value = metrics.guardLockdownsActive.toString(),
                        hint = if (metrics.guardLockdownsActive > 0) "Needs attention" else "All clear",
                        modifier = Modifier.weight(1f),
                        containerColor = if (metrics.guardLockdownsActive > 0) WarmCoralSoft else CreamFieldSurface,
                    )
                    MetricTile(
                        label = "Guard online",
                        value = "${metrics.guardDevicesOnline}/${metrics.guardDevices}",
                        hint = "${metrics.guardDevices - metrics.guardDevicesOnline} offline",
                        modifier = Modifier.weight(1f),
                    )
                }
            } else if (ops.dashboardLoading) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Loading live metrics from the Guardian backend…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            } else if (ops.dashboardError == null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Refresh to load live metrics from the Guardian backend.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.height(14.dp))
            SectionLabel("Workspaces")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickActionTile(
                    icon = Icons.Rounded.Warning,
                    title = "Incidents",
                    subtitle = metrics?.let { "${it.activeIncidents} active · ${it.totalIncidents} total" }
                        ?: "Reports and review queue",
                    onClick = onOpenIncidents,
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    icon = Icons.Rounded.Shield,
                    title = "Guard fleet",
                    subtitle = metrics?.let { "${it.guardDevicesOnline}/${it.guardDevices} online" }
                        ?: "Fleet status and commands",
                    onClick = onOpenGuard,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickActionTile(
                    icon = Icons.Rounded.Lock,
                    title = "Lockdown center",
                    subtitle = metrics?.let {
                        if (it.guardLockdownsActive > 0) {
                            "${it.guardLockdownsActive} active lockdown${if (it.guardLockdownsActive == 1) "" else "s"}"
                        } else {
                            "No active lockdowns"
                        }
                    } ?: "Review and release lockdowns",
                    onClick = onOpenLockdown,
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    icon = Icons.Rounded.LocationOn,
                    title = "Live map",
                    subtitle = "Locations, emergencies and alerts",
                    onClick = onOpenLiveMap,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            if (fullAdmin) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickActionTile(
                        icon = Icons.Rounded.Security,
                        title = "Users",
                        subtitle = "Roles, sessions and lifecycle",
                        onClick = onOpenUsers,
                        modifier = Modifier.weight(1f),
                    )
                    QuickActionTile(
                        icon = Icons.Rounded.Notifications,
                        title = "Alerts",
                        subtitle = if (state.unreadAlerts > 0) {
                            "${state.unreadAlerts} unread alert${if (state.unreadAlerts == 1) "" else "s"}"
                        } else {
                            "Inbox up to date"
                        },
                        onClick = onOpenAlerts,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickActionTile(
                        icon = Icons.Rounded.Notifications,
                        title = "Alerts",
                        subtitle = if (state.unreadAlerts > 0) {
                            "${state.unreadAlerts} unread alert${if (state.unreadAlerts == 1) "" else "s"}"
                        } else {
                            "Inbox up to date"
                        },
                        onClick = onOpenAlerts,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (dashboard != null && dashboard.recentActivity.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                SoftDivider()
                Spacer(Modifier.height(12.dp))
                SectionLabel("Recent activity")
                Spacer(Modifier.height(6.dp))
                dashboard.recentActivity.take(3).forEachIndexed { index, activity ->
                    if (index > 0) {
                        Spacer(Modifier.height(6.dp))
                        SoftDivider()
                        Spacer(Modifier.height(6.dp))
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = humanLabel(activity.eventType),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                            )
                            if (activity.note.isNotBlank()) {
                                Text(
                                    text = activity.note,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = formatAlertTime(activity.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                }
            }
        }

        Text(
            text = "Signed in as ${session.email}",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AlertsScreen(
    state: AdminUiState,
    onRefresh: () -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onConsumePendingAlert: () -> Unit,
) {
    var highlightId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.pendingAlertId) {
        val pending = state.pendingAlertId
        if (!pending.isNullOrBlank()) {
            highlightId = pending
            onConsumePendingAlert()
        }
    }
    LaunchedEffect(highlightId, state.alerts) {
        val target = highlightId ?: return@LaunchedEffect
        val index = state.alerts.indexOfFirst { it.id == target }
        if (index >= 0) {
            listState.scrollToItem(index)
        }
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
                title = "Alerts",
                subtitle = if (state.unreadAlerts > 0) {
                    "${state.unreadAlerts} unread · ${state.alerts.size} loaded"
                } else {
                    "${state.alerts.size} loaded"
                },
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onRefresh,
                enabled = !state.alertsLoading,
            ) {
                if (state.alertsLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = SoftCharcoal,
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh alerts",
                        tint = SoftCharcoal,
                    )
                }
            }
        }
        if (state.unreadAlerts > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onMarkAllRead,
                    enabled = !state.alertsLoading,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Mark all read", color = SoftCharcoal)
                }
            }
        }
        if (!state.alertsError.isNullOrBlank()) {
            Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                ErrorBanner(state.alertsError)
            }
        }
        when {
            state.alertsLoading && state.alerts.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = SoftCharcoal)
                }
            }

            state.alerts.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    GuardianCard(contentPadding = PaddingValues(24.dp)) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = CreamFieldSurface,
                                modifier = Modifier.size(56.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Notifications,
                                        contentDescription = null,
                                        tint = SoftCharcoal,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            Text(
                                text = "You're all caught up",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "New Guardian alerts will appear here. Refresh to check for recent activity.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(2.dp))
                            SecondaryActionButton(
                                text = "Refresh alerts",
                                onClick = onRefresh,
                                enabled = !state.alertsLoading,
                                icon = Icons.Rounded.Refresh,
                            )
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 8.dp,
                        bottom = 20.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(items = state.alerts, key = { it.id }) { alert ->
                        AlertCard(
                            alert = alert,
                            highlighted = alert.id == highlightId,
                            onMarkRead = { onMarkRead(alert.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertCard(
    alert: AdminAlertDto,
    highlighted: Boolean,
    onMarkRead: () -> Unit,
) {
    val container = if (highlighted) ButterYellowSoft else SoftCreamSurface
    val border = when {
        highlighted -> ButterYellow
        !alert.isRead -> SoftCharcoal.copy(alpha = 0.35f)
        else -> SoftOutline
    }
    GuardianCard(
        containerColor = container,
        borderColor = border,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SeverityPill(alert.severity)
            Spacer(Modifier.width(8.dp))
            StatusPill(
                text = categoryLabel(alert.category),
                background = CreamFieldSurface,
                contentColor = TextSecondary,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!alert.isRead) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(WarmCoral, CircleShape),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = formatAlertTime(alert.createdAt),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = alert.title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
        )
        if (alert.message.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = alert.message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val resourceText = listOfNotNull(
            alert.resourceType?.takeIf { it.isNotBlank() },
            alert.resourceId?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (resourceText.isNotBlank() || !alert.isRead) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (resourceText.isNotBlank()) {
                    Text(
                        text = resourceText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                if (!alert.isRead) {
                    TextButton(onClick = onMarkRead) {
                        Text("Mark read", color = SoftCharcoal)
                    }
                } else {
                    Text(
                        text = "Read",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    state: AdminUiState,
    session: AdminSession,
    viewModel: AdminAppViewModel,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var notificationsEnabled by remember { mutableStateOf(viewModel.notificationsEnabled()) }
    var emergencyChannelHigh by remember { mutableStateOf(viewModel.emergencyChannelHigh()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsEnabled = viewModel.notificationsEnabled()
        emergencyChannelHigh = viewModel.emergencyChannelHigh()
        if (granted) {
            viewModel.refreshPushStatus()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = viewModel.notificationsEnabled()
                emergencyChannelHigh = viewModel.emergencyChannelHigh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val requestNotifications: () -> Unit = {
        val needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsRuntimePermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}"),
                )
            }
            runCatching { context.startActivity(intent) }
        }
    }

    val keySummary = state.keySummary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ScreenTitle(
            title = "Settings",
            subtitle = "Account, device security and notifications.",
        )

        GuardianCard {
            SectionLabel("Account")
            Spacer(Modifier.height(10.dp))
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
            Spacer(Modifier.height(10.dp))
            StatusPill(
                text = roleLabel(session.role),
                background = ButterYellow,
            )
            Spacer(Modifier.height(12.dp))
            LabeledRow(
                label = "Preferred language",
                value = session.preferredLanguage.uppercase(Locale.getDefault()),
            )
        }

        GuardianCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.PhoneAndroid,
                    contentDescription = null,
                    tint = SoftCharcoal,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                SectionLabel("Device security")
            }
            Spacer(Modifier.height(12.dp))
            LabeledRow(
                label = "Biometric key",
                value = keySummary?.securityLevelLabel ?: "Hardware-protected",
            )
            Spacer(Modifier.height(8.dp))
            LabeledRow(
                label = "Hardware backed",
                value = if (keySummary?.hardwareBacked == true) "Yes" else "KeyStore",
            )
            Spacer(Modifier.height(8.dp))
            LabeledRow(
                label = "Trusted device",
                value = if (session.deviceEnrolled) {
                    "Active · ${shortDeviceId(session.deviceRecordId)}"
                } else {
                    "Enrollment pending"
                },
                valueColor = if (session.deviceEnrolled) TextPrimary else WarmCoral,
            )
            Spacer(Modifier.height(14.dp))
            SoftDivider()
            Spacer(Modifier.height(14.dp))
            SecondaryActionButton(
                text = "Lock now",
                onClick = viewModel::lockNow,
                icon = Icons.Rounded.Lock,
            )
            Spacer(Modifier.height(10.dp))
            SecondaryActionButton(
                text = "Sign out",
                onClick = viewModel::signOut,
                enabled = !state.busy,
                icon = Icons.Rounded.Logout,
            )
        }

        GuardianCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Notifications,
                    contentDescription = null,
                    tint = SoftCharcoal,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                SectionLabel("Notifications")
            }
            Spacer(Modifier.height(12.dp))
            LabeledRow(
                label = "System permission",
                value = if (notificationsEnabled) "Allowed" else "Blocked",
                valueColor = if (notificationsEnabled) TextPrimary else WarmCoral,
            )
            Spacer(Modifier.height(8.dp))
            LabeledRow(
                label = "Emergency channel",
                value = if (emergencyChannelHigh) "High importance" else "Needs attention",
                valueColor = if (emergencyChannelHigh) TextPrimary else WarmCoral,
            )
            Spacer(Modifier.height(8.dp))
            LabeledRow(
                label = "Push registration",
                value = state.pushStatus,
            )
            Spacer(Modifier.height(14.dp))
            if (!notificationsEnabled) {
                SecondaryActionButton(
                    text = "Allow notifications",
                    onClick = requestNotifications,
                    icon = Icons.Rounded.NotificationsActive,
                )
                Spacer(Modifier.height(10.dp))
            }
            SecondaryActionButton(
                text = "Send test notification",
                onClick = viewModel::sendTestNotification,
                enabled = notificationsEnabled,
                icon = Icons.Rounded.NotificationsActive,
            )
            if (!state.testNotificationStatus.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = state.testNotificationStatus,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.height(10.dp))
            SecondaryActionButton(
                text = "Retry push registration",
                onClick = viewModel::refreshPushStatus,
                enabled = !state.pushBusy,
                icon = Icons.Rounded.Refresh,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Notifications show generic details on the lock screen. Unlock the app to read alert content.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
        }

        GuardianCard {
            SectionLabel("Session")
            Spacer(Modifier.height(10.dp))
            LabeledRow(
                label = "Session ID",
                value = shortDeviceId(session.sessionId),
            )
            Spacer(Modifier.height(8.dp))
            LabeledRow(
                label = "Access token",
                value = "Refreshes automatically",
            )
            Spacer(Modifier.height(8.dp))
            LabeledRow(
                label = "Background lock",
                value = "After 2 minutes",
            )
        }

        Text(
            text = "Guardian Admin Control ${com.aistudio.guardianai.admin.BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            textAlign = TextAlign.Center,
        )
    }
}

private const val ROUTE_HOME = "home"
private const val ROUTE_ALERTS = "alerts"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_INCIDENTS = "incidents"
private const val ROUTE_INCIDENT_DETAIL = "incidents/{incidentId}"
private const val ROUTE_GUARD = "guard"
private const val ROUTE_GUARD_DEVICE = "guard/{deviceId}"
private const val ROUTE_LOCKDOWN = "lockdown"
private const val ROUTE_LIVE_MAP = "live-map"
private const val ROUTE_USERS = "users"
private const val ROUTE_USER_DETAIL = "users/{userId}"
private const val ROUTE_MORE = "more"
private const val ARG_INCIDENT_ID = "incidentId"
private const val ARG_DEVICE_ID = "deviceId"
private const val ARG_USER_ID = "userId"
