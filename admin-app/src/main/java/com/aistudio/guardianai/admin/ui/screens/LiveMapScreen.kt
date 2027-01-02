package com.aistudio.guardianai.admin.ui.screens

import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aistudio.guardianai.admin.data.remote.LiveMapDeviceDto
import com.aistudio.guardianai.admin.data.remote.LiveMapEmergencyDto
import com.aistudio.guardianai.admin.data.remote.LiveMapResponseDto
import com.aistudio.guardianai.admin.data.remote.LiveMapShutdownAlertDto
import com.aistudio.guardianai.admin.ui.AdminAppViewModel
import com.aistudio.guardianai.admin.ui.AdminUiState
import com.aistudio.guardianai.admin.ui.components.DetailTopBar
import com.aistudio.guardianai.admin.ui.components.ErrorBanner
import com.aistudio.guardianai.admin.ui.components.GuardianCard
import com.aistudio.guardianai.admin.ui.components.LabeledRow
import com.aistudio.guardianai.admin.ui.components.PrimaryActionButton
import com.aistudio.guardianai.admin.ui.components.SecondaryActionButton
import com.aistudio.guardianai.admin.ui.components.SectionLabel
import com.aistudio.guardianai.admin.ui.components.SeverityPill
import com.aistudio.guardianai.admin.ui.components.SoftDivider
import com.aistudio.guardianai.admin.ui.components.StatusPill
import com.aistudio.guardianai.admin.ui.components.categoryLabel
import com.aistudio.guardianai.admin.ui.components.formatAlertTime
import com.aistudio.guardianai.admin.ui.components.humanLabel
import com.aistudio.guardianai.admin.ui.theme.ButterYellow
import com.aistudio.guardianai.admin.ui.theme.CreamFieldSurface
import com.aistudio.guardianai.admin.ui.theme.PowderBlueSoft
import com.aistudio.guardianai.admin.ui.theme.SageGreenSoft
import com.aistudio.guardianai.admin.ui.theme.SoftCharcoal
import com.aistudio.guardianai.admin.ui.theme.TextPrimary
import com.aistudio.guardianai.admin.ui.theme.TextSecondary
import com.aistudio.guardianai.admin.ui.theme.WarmCoral
import com.aistudio.guardianai.admin.ui.theme.WarmCoralSoft
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File
import java.util.Locale

private const val MAP_DEVICE_PREFIX = "device:"
private const val MAP_EMERGENCY_PREFIX = "emergency:"
private const val MAP_SHUTDOWN_PREFIX = "shutdown:"

private val MAP_DEVICE_COLOR = Color(0xFF6F8F4E)
private val MAP_DEVICE_OFFLINE_COLOR = Color(0xFF8A867E)
private val MAP_EMERGENCY_COLOR = WarmCoral
private val MAP_SHUTDOWN_COLOR = Color(0xFFD9B23A)

private fun colorToArgb(color: Color): Int = AndroidColor.argb(
    (color.alpha * 255).toInt(),
    (color.red * 255).toInt(),
    (color.green * 255).toInt(),
    (color.blue * 255).toInt(),
)

private fun markerDrawable(color: Color, density: Float): GradientDrawable {
    val size = (18f * density).toInt().coerceAtLeast(18)
    val stroke = (2f * density).toInt().coerceAtLeast(2)
    return GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(colorToArgb(color))
        setStroke(stroke, AndroidColor.WHITE)
        setBounds(0, 0, size, size)
    }
}

private fun MapView.addPointMarker(
    point: GeoPoint,
    markerTitle: String,
    markerSnippet: String,
    color: Color,
    key: String,
    onSelected: (String) -> Unit,
) {
    val marker = Marker(this).apply {
        position = point
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        title = markerTitle
        snippet = markerSnippet
        icon = markerDrawable(color, resources.displayMetrics.density)
        setOnMarkerClickListener { _, _ ->
            onSelected(key)
            true
        }
    }
    overlays.add(marker)
}

private fun MapView.populateMarkers(
    response: LiveMapResponseDto?,
    onSelected: (String) -> Unit,
) {
    overlays.clear()
    if (response == null) return
    response.devices.forEach { device ->
        val lat = device.latitude ?: return@forEach
        val lon = device.longitude ?: return@forEach
        val color = when {
            device.lockdownActive -> MAP_EMERGENCY_COLOR
            device.online -> MAP_DEVICE_COLOR
            else -> MAP_DEVICE_OFFLINE_COLOR
        }
        addPointMarker(
            point = GeoPoint(lat, lon),
            markerTitle = device.label.ifBlank { "Guard device" },
            markerSnippet = device.userEmail ?: device.userName ?: "Guard device",
            color = color,
            key = "$MAP_DEVICE_PREFIX${device.id}",
            onSelected = onSelected,
        )
    }
    response.emergencies.forEachIndexed { index, emergency ->
        val lat = emergency.latitude ?: return@forEachIndexed
        val lon = emergency.longitude ?: return@forEachIndexed
        addPointMarker(
            point = GeoPoint(lat, lon),
            markerTitle = emergency.title.ifBlank { "Emergency incident" },
            markerSnippet = emergency.deviceLabel ?: categoryLabel(emergency.category),
            color = MAP_EMERGENCY_COLOR,
            key = "$MAP_EMERGENCY_PREFIX$index",
            onSelected = onSelected,
        )
    }
    response.shutdownAlerts.forEach { alert ->
        val lat = alert.latitude ?: return@forEach
        val lon = alert.longitude ?: return@forEach
        addPointMarker(
            point = GeoPoint(lat, lon),
            markerTitle = alert.title.ifBlank { "Shutdown alert" },
            markerSnippet = alert.deviceLabel ?: alert.ownerLabel ?: "Shutdown alert",
            color = MAP_SHUTDOWN_COLOR,
            key = "$MAP_SHUTDOWN_PREFIX${alert.id}",
            onSelected = onSelected,
        )
    }
}

@Composable
fun LiveMapScreen(
    state: AdminUiState,
    viewModel: AdminAppViewModel,
    onBack: () -> Unit,
    onOpenDevice: (String) -> Unit,
    onOpenIncident: (String) -> Unit,
) {
    val ops = state.operations
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val response = ops.liveMap
    var selectedKey by remember { mutableStateOf<String?>(null) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshLiveMap()
    }

    val selectedDevice = selectedKey
        ?.takeIf { it.startsWith(MAP_DEVICE_PREFIX) }
        ?.removePrefix(MAP_DEVICE_PREFIX)
        ?.let { id -> response?.devices?.firstOrNull { it.id == id } }
    val selectedEmergencyIndex = selectedKey
        ?.takeIf { it.startsWith(MAP_EMERGENCY_PREFIX) }
        ?.removePrefix(MAP_EMERGENCY_PREFIX)
        ?.toIntOrNull()
    val selectedEmergency = selectedEmergencyIndex?.let { index ->
        response?.emergencies?.getOrNull(index)
    }
    val selectedShutdown = selectedKey
        ?.takeIf { it.startsWith(MAP_SHUTDOWN_PREFIX) }
        ?.removePrefix(MAP_SHUTDOWN_PREFIX)
        ?.let { id -> response?.shutdownAlerts?.firstOrNull { it.id == id } }

    LaunchedEffect(selectedKey) {
        val mapView = mapViewRef ?: return@LaunchedEffect
        val point = when {
            selectedDevice?.latitude != null && selectedDevice.longitude != null ->
                GeoPoint(selectedDevice.latitude, selectedDevice.longitude)

            selectedEmergency?.latitude != null && selectedEmergency.longitude != null ->
                GeoPoint(selectedEmergency.latitude, selectedEmergency.longitude)

            selectedShutdown?.latitude != null && selectedShutdown.longitude != null ->
                GeoPoint(selectedShutdown.latitude, selectedShutdown.longitude)

            else -> null
        }
        if (point != null) {
            if (mapView.zoomLevel < 11.5) {
                mapView.controller.setZoom(11.5)
            }
            mapView.controller.animateTo(point)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapViewRef?.onDetach()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        DetailTopBar(
            title = "Live map",
            subtitle = buildString {
                append("${response?.devices?.size ?: 0} devices · ${response?.emergencies?.size ?: 0} emergencies")
                response?.generatedAt?.takeIf { it.isNotBlank() }?.let {
                    append(" · ${formatAlertTime(it)}")
                }
            },
            onBack = onBack,
            onRefresh = viewModel::refreshLiveMap,
            refreshing = ops.liveMapLoading,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1.05f),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { viewContext ->
                    Configuration.getInstance().apply {
                        userAgentValue = viewContext.packageName
                        val base = File(viewContext.cacheDir, "osmdroid")
                        osmdroidBasePath = base
                        osmdroidTileCache = File(base, "tiles")
                    }
                    MapView(viewContext).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        setMultiTouchControls(true)
                        setBuiltInZoomControls(false)
                        setMinZoomLevel(3.0)
                        setMaxZoomLevel(19.0)
                        controller.setZoom(10.8)
                        controller.setCenter(GeoPoint(23.8103, 90.4125))
                        onResume()
                        mapViewRef = this
                    }
                },
                update = { mapView ->
                    mapView.populateMarkers(response) { key ->
                        selectedKey = key
                    }
                },
            )
            if (ops.liveMapLoading && response == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CreamFieldSurface.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = SoftCharcoal)
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.95f)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!ops.liveMapError.isNullOrBlank()) {
                ErrorBanner(ops.liveMapError)
            }

            when {
                selectedDevice != null -> {
                    MapDevicePanel(
                        device = selectedDevice,
                        onOpenDevice = { onOpenDevice(selectedDevice.id) },
                    )
                }

                selectedEmergency != null -> {
                    MapEmergencyPanel(
                        emergency = selectedEmergency,
                        onOpenIncident = selectedEmergency.incidentId
                            .takeIf { it.isNotBlank() }
                            ?.let { id -> { onOpenIncident(id) } },
                    )
                }

                selectedShutdown != null -> {
                    MapShutdownPanel(
                        alert = selectedShutdown,
                        onOpenIncident = selectedShutdown.incidentId
                            ?.takeIf { it.isNotBlank() }
                            ?.let { id -> { onOpenIncident(id) } },
                    )
                }

                else -> {
                    GuardianCard {
                        SectionLabel("Map overview")
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MapLegendDot(MAP_DEVICE_COLOR, "Guard device")
                            MapLegendDot(MAP_EMERGENCY_COLOR, "Lockdown / emergency")
                            MapLegendDot(MAP_SHUTDOWN_COLOR, "Shutdown alert")
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Tap a marker or an item below to preview it. Locations are only shown when the owner has enabled sharing under Guardian policy.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }

            val mappedItems = buildList {
                response?.devices?.forEach { device ->
                    if (device.latitude != null && device.longitude != null) {
                        add(
                            MappedItem(
                                key = "$MAP_DEVICE_PREFIX${device.id}",
                                title = device.label.ifBlank { "Guard device" },
                                subtitle = listOfNotNull(
                                    device.userEmail ?: device.userName,
                                    if (device.lockdownActive) "Lockdown" else if (device.online) "Online" else "Offline",
                                ).joinToString(" · "),
                                color = when {
                                    device.lockdownActive -> MAP_EMERGENCY_COLOR
                                    device.online -> MAP_DEVICE_COLOR
                                    else -> MAP_DEVICE_OFFLINE_COLOR
                                },
                            ),
                        )
                    }
                }
                response?.emergencies?.forEachIndexed { index, emergency ->
                    if (emergency.latitude != null && emergency.longitude != null) {
                        add(
                            MappedItem(
                                key = "$MAP_EMERGENCY_PREFIX$index",
                                title = emergency.title.ifBlank { "Emergency incident" },
                                subtitle = listOfNotNull(
                                    categoryLabel(emergency.category),
                                    emergency.deviceLabel,
                                    incidentStatusLabelFallback(emergency.status),
                                ).joinToString(" · "),
                                color = MAP_EMERGENCY_COLOR,
                            ),
                        )
                    }
                }
                response?.shutdownAlerts?.forEach { alert ->
                    if (alert.latitude != null && alert.longitude != null) {
                        add(
                            MappedItem(
                                key = "$MAP_SHUTDOWN_PREFIX${alert.id}",
                                title = alert.title.ifBlank { "Shutdown alert" },
                                subtitle = listOfNotNull(
                                    alert.deviceLabel,
                                    alert.ownerLabel,
                                    humanLabel(alert.eventType),
                                ).joinToString(" · "),
                                color = MAP_SHUTDOWN_COLOR,
                            ),
                        )
                    }
                }
            }
            if (mappedItems.isNotEmpty()) {
                GuardianCard {
                    SectionLabel("On the map")
                    Spacer(Modifier.height(8.dp))
                    mappedItems.forEachIndexed { index, item ->
                        if (index > 0) {
                            Spacer(Modifier.height(8.dp))
                            SoftDivider()
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedKey = item.key },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(item.color, CircleShape),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                if (item.subtitle.isNotBlank()) {
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                    )
                                }
                            }
                            Text(
                                text = if (selectedKey == item.key) "Selected" else "View",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selectedKey == item.key) WarmCoral else TextSecondary,
                            )
                        }
                    }
                }
            } else if (response != null && !ops.liveMapLoading) {
                GuardianCard {
                    Text(
                        text = "No mapped locations yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Devices with location sharing, active incidents and shutdown alerts appear on the map once they report coordinates.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

private data class MappedItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val color: Color,
)

private fun incidentStatusLabelFallback(status: String): String =
    status.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }

@Composable
private fun MapLegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
        )
    }
}

@Composable
private fun MapDevicePanel(
    device: LiveMapDeviceDto,
    onOpenDevice: () -> Unit,
) {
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
                    text = device.userName?.takeIf { it.isNotBlank() } ?: device.userEmail ?: "Owner unavailable",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            if (device.lockdownActive) {
                StatusPill("Lockdown", WarmCoralSoft, WarmCoral)
            } else {
                StatusPill(
                    text = if (device.online) "Online" else "Offline",
                    background = if (device.online) SageGreenSoft else CreamFieldSurface,
                    contentColor = if (device.online) SoftCharcoal else TextSecondary,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (device.armed) StatusPill("Armed", ButterYellow, SoftCharcoal)
            if (device.locationSharing) StatusPill("Location sharing", PowderBlueSoft, SoftCharcoal)
        }
        Spacer(Modifier.height(10.dp))
        LabeledRow(
            label = "Latitude",
            value = device.latitude?.let { "%.5f".format(Locale.US, it) } ?: "Unavailable",
        )
        Spacer(Modifier.height(6.dp))
        LabeledRow(
            label = "Longitude",
            value = device.longitude?.let { "%.5f".format(Locale.US, it) } ?: "Unavailable",
        )
        device.accuracyMeters?.let { accuracy ->
            Spacer(Modifier.height(6.dp))
            LabeledRow(label = "Accuracy", value = "%.0f m".format(Locale.US, accuracy))
        }
        Spacer(Modifier.height(6.dp))
        LabeledRow(
            label = "Location age",
            value = device.locationAgeSeconds?.let(::ageLabel) ?: "Unknown",
        )
        Spacer(Modifier.height(6.dp))
        LabeledRow(label = "Last location update", value = formatAlertTime(device.lastLocationAt).ifBlank { "Unknown" })
        device.locationSource?.takeIf { it.isNotBlank() }?.let { source ->
            Spacer(Modifier.height(6.dp))
            LabeledRow(label = "Source", value = humanLabel(source))
        }
        Spacer(Modifier.height(6.dp))
        LabeledRow(
            label = "Battery · network",
            value = listOfNotNull(
                device.batteryPercent?.let { "$it%" },
                device.networkType?.takeIf { it.isNotBlank() }?.let(::humanLabel),
            ).joinToString(" · ").ifBlank { "Not reported" },
        )
        Spacer(Modifier.height(12.dp))
        PrimaryActionButton(
            text = "Open device details",
            onClick = onOpenDevice,
        )
    }
}

private fun ageLabel(seconds: Long): String = when {
    seconds < 60 -> "${seconds}s ago"
    seconds < 3600 -> "${seconds / 60}m ago"
    seconds < 86400 -> "${seconds / 3600}h ago"
    else -> "${seconds / 86400}d ago"
}

@Composable
private fun MapEmergencyPanel(
    emergency: LiveMapEmergencyDto,
    onOpenIncident: (() -> Unit)?,
) {
    GuardianCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                SectionLabel("Emergency incident")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = emergency.title.ifBlank { "Emergency incident" },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
            }
            SeverityPill(emergency.severity)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusPill(
                text = humanLabel(emergency.status.ifBlank { "active" }),
                background = WarmCoralSoft,
                contentColor = WarmCoral,
            )
            StatusPill(categoryLabel(emergency.category), CreamFieldSurface, TextSecondary)
        }
        Spacer(Modifier.height(10.dp))
        LabeledRow(label = "Device", value = emergency.deviceLabel?.ifBlank { null } ?: "Unassigned")
        Spacer(Modifier.height(6.dp))
        LabeledRow(label = "Occurred", value = formatAlertTime(emergency.occurredAt).ifBlank { "Unknown" })
        Spacer(Modifier.height(6.dp))
        LabeledRow(
            label = "Latitude",
            value = emergency.latitude?.let { "%.5f".format(Locale.US, it) } ?: "Unavailable",
        )
        Spacer(Modifier.height(6.dp))
        LabeledRow(
            label = "Longitude",
            value = emergency.longitude?.let { "%.5f".format(Locale.US, it) } ?: "Unavailable",
        )
        emergency.source?.takeIf { it.isNotBlank() }?.let { source ->
            Spacer(Modifier.height(6.dp))
            LabeledRow(label = "Source", value = humanLabel(source))
        }
        emergency.note.takeIf { it.isNotBlank() }?.let { note ->
            Spacer(Modifier.height(10.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
        emergency.emergencyContact?.let { contact ->
            Spacer(Modifier.height(10.dp))
            SoftDivider()
            Spacer(Modifier.height(10.dp))
            LabeledRow(label = "Emergency contact", value = contact.name.ifBlank { "Not provided" })
            Spacer(Modifier.height(6.dp))
            LabeledRow(
                label = "Consent",
                value = if (contact.emergencyConsent) "Granted" else "Not granted",
            )
        }
        if (onOpenIncident != null) {
            Spacer(Modifier.height(12.dp))
            PrimaryActionButton(
                text = "Open incident",
                onClick = onOpenIncident,
            )
        }
    }
}

@Composable
private fun MapShutdownPanel(
    alert: LiveMapShutdownAlertDto,
    onOpenIncident: (() -> Unit)?,
) {
    GuardianCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                SectionLabel("Shutdown alert")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = alert.title.ifBlank { "Shutdown alert" },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
            }
            SeverityPill(alert.severity)
        }
        Spacer(Modifier.height(10.dp))
        StatusPill(humanLabel(alert.eventType), ButterYellow, SoftCharcoal)
        Spacer(Modifier.height(10.dp))
        LabeledRow(label = "Device", value = alert.deviceLabel?.ifBlank { null } ?: "Unknown device")
        Spacer(Modifier.height(6.dp))
        LabeledRow(label = "Owner", value = alert.ownerLabel?.ifBlank { null } ?: "Unknown owner")
        Spacer(Modifier.height(6.dp))
        LabeledRow(label = "Occurred", value = formatAlertTime(alert.occurredAt).ifBlank { "Unknown" })
        Spacer(Modifier.height(6.dp))
        LabeledRow(
            label = "Latitude",
            value = alert.latitude?.let { "%.5f".format(Locale.US, it) } ?: "Unavailable",
        )
        Spacer(Modifier.height(6.dp))
        LabeledRow(
            label = "Longitude",
            value = alert.longitude?.let { "%.5f".format(Locale.US, it) } ?: "Unavailable",
        )
        alert.detectedBy?.takeIf { it.isNotBlank() }?.let { detectedBy ->
            Spacer(Modifier.height(6.dp))
            LabeledRow(label = "Detected by", value = humanLabel(detectedBy))
        }
        alert.note.takeIf { it.isNotBlank() }?.let { note ->
            Spacer(Modifier.height(10.dp))
            Text(
                text = note,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
        if (onOpenIncident != null) {
            Spacer(Modifier.height(12.dp))
            PrimaryActionButton(
                text = "Open linked incident",
                onClick = onOpenIncident,
            )
        }
    }
}
