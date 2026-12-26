package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.guard.GuardPermissions
import com.example.ui.theme.ButterYellow
import com.example.ui.theme.ButterYellowSoft
import com.example.ui.theme.DottedStroke
import com.example.ui.theme.SageGreen
import com.example.ui.theme.SageGreenSoft
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.SoftCreamSurface
import com.example.ui.theme.SoftOutline
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmCoral
import com.example.ui.theme.WarmCoralSoft
import com.example.ui.viewmodel.GuardArmResult
import com.example.ui.viewmodel.GuardViewModel

private enum class HomePinAction { DISARM, STOP_ALARM }

@Composable
fun GuardHomeSection(
    onOpenSetup: () -> Unit,
    onOpenGuard: () -> Unit,
    viewModel: GuardViewModel = viewModel(),
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val runtime by viewModel.runtime.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var showPinDialog by remember { mutableStateOf(false) }
    var pinAction by remember { mutableStateOf(HomePinAction.DISARM) }
    var pin by remember { mutableStateOf("") }
    var showLocationDialog by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissions()
    }

    val setupReady = settings.setupComplete && settings.hasPin
    val accessReady = permissions.coreReady && permissions.accessibility
    val locationReady = permissions.deviceLocationEnabled

    val toggleGuard: () -> Unit = {
        when {
            runtime.alarmActive -> {
                pinAction = HomePinAction.STOP_ALARM
                pin = ""
                showPinDialog = true
            }
            runtime.armed && !runtime.protectionRunning -> viewModel.restartProtection()
            runtime.armed -> {
                pinAction = HomePinAction.DISARM
                pin = ""
                showPinDialog = true
            }
            !setupReady || !accessReady -> onOpenSetup()
            !locationReady -> showLocationDialog = true
            else -> viewModel.arm { result ->
                when (result) {
                    GuardArmResult.NEEDS_SETUP,
                    GuardArmResult.NEEDS_PERMISSIONS,
                    GuardArmResult.NEEDS_SECURE_LOCK,
                    GuardArmResult.NEEDS_CONSENT -> onOpenSetup()
                    GuardArmResult.NEEDS_LOCATION_SERVICES -> showLocationDialog = true
                    GuardArmResult.SERVICE_FAILED -> onOpenGuard()
                    GuardArmResult.ARMED -> Unit
                }
            }
        }
    }

    if (showPinDialog) {
        GuardPinDialog(
            bn = false,
            title = if (pinAction == HomePinAction.STOP_ALARM) "Stop alarm" else "Turn off Guard",
            pin = pin,
            onPinChange = { pin = it.filter(Char::isDigit).take(4) },
            onDismiss = {
                showPinDialog = false
                pin = ""
                viewModel.dismissMessage()
            },
            errorText = message,
            onConfirm = {
                if (pin.length == 4) {
                    val onResult: (Boolean) -> Unit = { ok ->
                        if (ok) {
                            showPinDialog = false
                            pin = ""
                            viewModel.dismissMessage()
                        }
                    }
                    if (pinAction == HomePinAction.STOP_ALARM) {
                        viewModel.stopAlarm(pin, onResult)
                    } else {
                        viewModel.disarm(pin, onResult)
                    }
                }
            },
        )
    }

    if (showLocationDialog) {
        AlertDialog(
            onDismissRequest = { showLocationDialog = false },
            containerColor = SoftCreamSurface,
            shape = RoundedCornerShape(28.dp),
            icon = { Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = SoftCharcoal) },
            title = { Text("Turn on device location", style = MaterialTheme.typography.titleMedium, color = TextPrimary) },
            text = {
                Text(
                    "Turn on device location to arm Guard.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLocationDialog = false
                        try {
                            context.startActivity(GuardPermissions.locationSettingsIntent())
                        } catch (_: Exception) {
                        }
                    },
                ) {
                    Text("Open settings", color = SoftCharcoal, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLocationDialog = false }) {
                    Text("Not now", color = TextSecondary)
                }
            },
        )
    }

    GuardHomeHero(
        armed = runtime.armed,
        protectionRunning = runtime.protectionRunning,
        alarmActive = runtime.alarmActive,
        setupReady = setupReady,
        accessReady = accessReady,
        locationReady = locationReady,
        onToggle = toggleGuard,
    )
    if (setupReady && !permissions.messagingTriggerReady) {
        GuardMessagingWarningCard(
            bn = false,
            onOpenSettings = {
                try {
                    context.startActivity(
                        GuardPermissions.notificationListenerSettingsIntent(context),
                    )
                } catch (_: Exception) {
                    try {
                        context.startActivity(
                            GuardPermissions.notificationListenerListSettingsIntent(),
                        )
                    } catch (_: Exception) {
                    }
                }
            },
        )
    }
    if (setupReady && !permissions.accessibility) {
        GuardPowerShieldWarningCard(
            bn = false,
            onOpenSettings = {
                try {
                    context.startActivity(
                        GuardPermissions.accessibilitySettingsIntent(context),
                    )
                } catch (_: Exception) {
                    try {
                        context.startActivity(
                            GuardPermissions.accessibilityListSettingsIntent(),
                        )
                    } catch (_: Exception) {
                    }
                }
            },
        )
    }
    if (runtime.armed && !locationReady) {
        GuardLocationWarningCard(
            bn = false,
            permissionMissing = !permissions.fineLocation,
            onOpenSettings = {
                try {
                    context.startActivity(
                        if (permissions.fineLocation) {
                            GuardPermissions.locationSettingsIntent()
                        } else {
                            GuardPermissions.applicationDetailsSettingsIntent(context)
                        },
                    )
                } catch (_: Exception) {
                }
            },
        )
    }
    TextButton(
        onClick = if (setupReady && accessReady) onOpenGuard else onOpenSetup,
        modifier = Modifier.padding(top = 2.dp),
    ) {
        Text(
            text = if (setupReady && accessReady) "Guard settings" else "Finish Guard setup",
            style = MaterialTheme.typography.labelLarge,
            color = SoftCharcoal,
        )
    }
}

@Composable
internal fun GuardMessagingWarningCard(
    bn: Boolean,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = RoundedCornerShape(22.dp),
        color = WarmCoralSoft,
        border = BorderStroke(1.dp, WarmCoral),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = WarmCoral,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = if (bn) "চ্যাট কীওয়ার্ড বন্ধ" else "Chat keyword access is off",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                )
            }
            Text(
                text = if (bn) {
                    "Guard WhatsApp বা Telegram-এর মেসেজ দেখতে পারছে না, তাই \"where are you\" লিখলেও অ্যালার্ম চালু হবে না। " +
                        "Message notifications অথবা accessibility fallback চালু করুন।"
                } else {
                    "Guard cannot see WhatsApp or Telegram messages, so sending \"where are you\" will not start the alarm. " +
                        "Turn on Message notifications or the accessibility fallback."
                },
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    text = if (bn) "অ্যাক্সেস ঠিক করুন" else "Fix access",
                    color = SoftCharcoal,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun GuardPowerShieldWarningCard(
    bn: Boolean,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = RoundedCornerShape(22.dp),
        color = WarmCoralSoft,
        border = BorderStroke(1.dp, WarmCoral),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = WarmCoral,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = if (bn) "পাওয়ার-অফ সুরক্ষা বন্ধ" else "Power-off protection is off",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                )
            }
            Text(
                text = if (bn) {
                    "গার্ড অ্যাক্সেসিবিলিটি চালু না থাকলে ইমার্জেন্সি মোডে ফোন পাওয়ার-অফ করা যাবে। " +
                        "এটি চালু না করা পর্যন্ত গার্ড সশস্ত্র হবে না।"
                } else {
                    "Without Guardian accessibility the phone can be powered off during an emergency. " +
                        "Guard will not arm until it is enabled."
                },
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    text = if (bn) "সুরক্ষা চালু করুন" else "Enable protection",
                    color = SoftCharcoal,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
internal fun GuardLocationWarningCard(
    bn: Boolean,
    permissionMissing: Boolean,
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = RoundedCornerShape(22.dp),
        color = ButterYellowSoft,
        border = BorderStroke(1.dp, ButterYellow),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = WarmCoral,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = when {
                        permissionMissing && bn -> "লোকেশন অনুমতি বন্ধ"
                        permissionMissing -> "Location permission is off"
                        bn -> "ডিভাইস লোকেশন বন্ধ"
                        else -> "Device location is off"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                )
            }
            Text(
                text = when {
                    permissionMissing && bn ->
                        "গার্ড সক্রিয়, কিন্তু এই ডিভাইসের লোকেশন পড়তে পারছে না। জরুরি অবস্থায় লোকেশন শেয়ার করতে অনুমতি দিন।"
                    permissionMissing ->
                        "Guard is armed but cannot read this device's location. Allow location access so an emergency can share where the device is."
                    bn ->
                        "গার্ড সক্রিয়, কিন্তু ডিভাইসের লোকেশন বন্ধ। জরুরি অবস্থায় লোকেশন শেয়ার করতে এটি চালু করুন।"
                    else ->
                        "Guard is armed but device location is disabled. Turn it on so an emergency can share where the device is."
                },
                modifier = Modifier.padding(top = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            TextButton(
                onClick = onOpenSettings,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    text = when {
                        permissionMissing && bn -> "অনুমতি দিন"
                        permissionMissing -> "Allow location"
                        bn -> "লোকেশন চালু করুন"
                        else -> "Turn on location"
                    },
                    color = SoftCharcoal,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun GuardHomeHero(
    armed: Boolean,
    protectionRunning: Boolean,
    alarmActive: Boolean,
    setupReady: Boolean,
    accessReady: Boolean,
    locationReady: Boolean,
    onToggle: () -> Unit,
) {
    val serviceOffline = armed && !protectionRunning

    val surfaceColor = when {
        alarmActive -> WarmCoralSoft
        serviceOffline -> ButterYellowSoft
        armed -> SageGreenSoft
        !setupReady || !accessReady || !locationReady -> ButterYellowSoft
        else -> SoftCreamSurface
    }
    val borderColor = when {
        alarmActive -> WarmCoral
        serviceOffline -> ButterYellow
        armed -> SageGreen
        !setupReady || !accessReady || !locationReady -> ButterYellow
        else -> SoftOutline
    }
    val status = when {
        alarmActive -> "ALARM ACTIVE"
        serviceOffline -> "SERVICE OFFLINE"
        armed -> "PROTECTED"
        !setupReady -> "SET UP GUARD"
        !accessReady -> "ACCESS NEEDED"
        !locationReady -> "LOCATION OFF"
        else -> "GUARD OFF"
    }
    val action = when {
        alarmActive -> "Tap to stop with PIN"
        serviceOffline -> "Tap to restart protection"
        armed -> "Tap to turn off"
        !setupReady || !accessReady -> "Tap to finish setup"
        !locationReady -> "Tap to turn on location"
        else -> "Tap to turn on"
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(296.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(296.dp)) {
                val orbitRadius = size.minDimension / 2f - 3.dp.toPx()
                drawCircle(
                    color = DottedStroke,
                    radius = orbitRadius,
                    style = Stroke(
                        width = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 9f)),
                    ),
                )
                drawCircle(
                    color = when {
                        alarmActive -> WarmCoralSoft.copy(alpha = 0.7f)
                        serviceOffline -> ButterYellowSoft.copy(alpha = 0.65f)
                        armed -> SageGreenSoft.copy(alpha = 0.75f)
                        else -> ButterYellowSoft.copy(alpha = 0.55f)
                    },
                    radius = orbitRadius * 0.92f,
                )
            }
            Surface(
                onClick = onToggle,
                modifier = Modifier
                    .size(218.dp)
                    .testTag("home_guard_power"),
                shape = CircleShape,
                color = surfaceColor,
                border = BorderStroke(2.dp, borderColor),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = if (alarmActive) Icons.Outlined.WarningAmber else Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = if (alarmActive) WarmCoral else SoftCharcoal,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = status,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = action,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GuardReadinessItem(label = "Setup", ready = setupReady)
            GuardReadinessItem(label = "Access", ready = accessReady)
            GuardReadinessItem(label = "Location", ready = locationReady)
            GuardReadinessItem(label = "Service", ready = !armed || protectionRunning)
        }
    }
}

@Composable
private fun GuardReadinessItem(
    label: String,
    ready: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = if (ready) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
            contentDescription = null,
            tint = if (ready) SageGreen else WarmCoral,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
        )
    }
}
