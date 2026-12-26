package com.example.ui.screens

import android.os.Build
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.GuardEventEntity
import com.example.guard.GuardOemCompat
import com.example.guard.GuardPermissions
import com.example.guard.GuardRemoteLogger
import com.example.guard.GuardSettings
import com.example.ui.theme.ButterYellow
import com.example.ui.theme.ButterYellowSoft
import com.example.ui.theme.CreamFieldSurface
import com.example.ui.theme.GuardianCard
import com.example.ui.theme.OliveTrack
import com.example.ui.theme.OnCharcoal
import com.example.ui.theme.OrganicEditorialCard
import com.example.ui.theme.PastelPink
import com.example.ui.theme.PowderBlue
import com.example.ui.theme.SageGreen
import com.example.ui.theme.SageGreenSoft
import com.example.ui.theme.SectionHeader
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.SoftCreamSurface
import com.example.ui.theme.SoftOutline
import com.example.ui.theme.StatusPill
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TimelineStepRow
import com.example.ui.theme.WarmCoral
import com.example.ui.theme.WarmCoralSoft
import com.example.ui.theme.WarmIvory
import com.example.ui.viewmodel.GuardViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class GuardPinTarget { DISARM, STOP_ALARM }

@Composable
fun GuardScreen(
    bn: Boolean,
    onBack: () -> Unit,
    onOpenSetup: () -> Unit,
    viewModel: GuardViewModel = viewModel(),
) {
    val context = LocalContext.current
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) viewModel.setPhotoCaptureEnabled(true)
    }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val runtime by viewModel.runtime.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val diagnosticsStatus by viewModel.diagnosticsStatus.collectAsStateWithLifecycle()
    var pinTarget by remember { mutableStateOf(GuardPinTarget.DISARM) }
    var showPinDialog by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    var keyword by remember { mutableStateOf("") }
    var testerName by remember { mutableStateOf("") }
    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val accessReady = permissions.coreReady &&
        permissions.accessibility &&
        permissions.deviceLocationEnabled &&
        permissions.secureLock
    val missingAccess = listOf(
        permissions.smsReceive,
        permissions.smsSend,
        permissions.readPhoneState,
        permissions.fineLocation,
        permissions.notifications,
        permissions.deviceLocationEnabled,
        permissions.secureLock,
        permissions.accessibility,
    ).count { !it }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshPermissions() }
    LaunchedEffect(settings.triggerKeyword) {
        if (keyword.isBlank()) keyword = settings.triggerKeyword
    }
    LaunchedEffect(settings.testerName) {
        if (testerName.isBlank()) testerName = settings.testerName
    }
    LaunchedEffect(message) {
        if (message != null) {
            delay(3_500)
            viewModel.dismissMessage()
        }
    }

    if (showPinDialog) {
        GuardPinDialog(
            bn = bn,
            title = if (pinTarget == GuardPinTarget.STOP_ALARM) {
                if (bn) "অ্যালার্ম বন্ধ করুন" else "Stop alarm"
            } else {
                if (bn) "গার্ড বন্ধ করুন" else "Disarm Guard"
            },
            pin = pin,
            onPinChange = { pin = it.filter(Char::isDigit).take(4) },
            onDismiss = {
                showPinDialog = false
                pin = ""
            },
            errorText = message,
            onConfirm = {
                if (pin.length == 4) {
                    if (pinTarget == GuardPinTarget.STOP_ALARM) {
                        viewModel.stopAlarm(pin) { ok ->
                            if (ok) {
                                showPinDialog = false
                                pin = ""
                            }
                        }
                    } else {
                        viewModel.disarm(pin) { ok ->
                            if (ok) {
                                showPinDialog = false
                                pin = ""
                            }
                        }
                    }
                }
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .imePadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            GuardHeader(
                bn = bn,
                title = GuardCopy.title(bn),
                eyebrow = GuardCopy.eyebrow(bn),
                onBack = onBack,
            )
        }

        if (message != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SoftCharcoal,
                ) {
                    Text(
                        text = message.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnCharcoal,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }

        item {
            GuardHeroCard(
                bn = bn,
                settings = settings,
                armed = runtime.armed,
                alarmActive = runtime.alarmActive,
                onSetup = onOpenSetup,
                onArm = { viewModel.arm() },
                onDisarm = {
                    pinTarget = GuardPinTarget.DISARM
                    pin = ""
                    showPinDialog = true
                },
                onStopAlarm = {
                    pinTarget = GuardPinTarget.STOP_ALARM
                    pin = ""
                    showPinDialog = true
                },
            )
        }

        if (runtime.armed && (!permissions.fineLocation || !permissions.deviceLocationEnabled)) {
            item {
                GuardLocationWarningCard(
                    bn = bn,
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
        }

        if (!permissions.messagingTriggerReady) {
            item {
                GuardMessagingWarningCard(
                    bn = bn,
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
        }

        item {
            GuardianCard(containerColor = SoftCreamSurface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onOpenSetup),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = CircleShape,
                        color = if (accessReady) SageGreenSoft else WarmCoralSoft,
                        border = BorderStroke(1.dp, SoftOutline),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = SoftCharcoal,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (bn) "অ্যাপ অ্যাক্সেস" else "App access",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        Text(
                            text = if (accessReady) {
                                if (bn) "সব আবশ্যক অনুমতি প্রস্তুত" else "All essentials ready"
                            } else {
                                if (bn) "$missingAccess টি আবশ্যক বাকি" else "$missingAccess essential${if (missingAccess == 1) "" else "s"} missing"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                    StatusPill(
                        text = if (accessReady) (if (bn) "প্রস্তুত" else "Ready") else (if (bn) "ঠিক করুন" else "Fix"),
                        color = if (accessReady) SageGreen else WarmCoral,
                        backgroundColor = if (accessReady) SageGreenSoft else WarmCoralSoft,
                    )
                }
            }
        }

        item {
            val lockdownReady = permissions.lockdownReady
            GuardianCard(containerColor = SoftCreamSurface) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (bn) "লকডাউন সুরক্ষা" else "Lockdown readiness",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        text = when {
                            lockdownReady -> if (bn) "প্রস্তুত" else "Ready"
                            permissions.secureLock -> if (bn) "সীমিত" else "Limited"
                            else -> if (bn) "প্রয়োজন" else "Needed"
                        },
                        color = when {
                            lockdownReady -> SageGreen
                            permissions.secureLock -> ButterYellow
                            else -> WarmCoral
                        },
                        backgroundColor = when {
                            lockdownReady -> SageGreenSoft
                            permissions.secureLock -> ButterYellowSoft
                            else -> WarmCoralSoft
                        },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (bn) {
                        "সাইরেন চললে পাওয়ার মেনু এলেই সাথে সাথে বন্ধ হয় ও হার্ডওয়্যার বাটনগুলো ব্লক থাকে; থামাতে অ্যাপে PIN দিন।"
                    } else {
                        "The power menu is dismissed the moment it appears and hardware buttons are blocked while the alarm is active; stop it with your in-app PIN."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                GuardLockdownRow(
                    label = if (bn) "সুরক্ষিত স্ক্রিন লক" else "Secure screen lock",
                    ready = permissions.secureLock,
                    required = true,
                    bn = bn,
                )
                GuardLockdownRow(
                    label = if (bn) "পাওয়ার-অফ সুরক্ষা (অ্যাক্সেসিবিলিটি)" else "Power-off protection (accessibility)",
                    ready = permissions.accessibility,
                    required = true,
                    bn = bn,
                )
                GuardLockdownRow(
                    label = if (bn) "ফুল-স্ক্রিন ও ওভারলে" else "Full-screen & overlay",
                    ready = permissions.overlay && permissions.fullScreenIntent,
                    required = false,
                    bn = bn,
                )
                if (!lockdownReady) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onOpenSetup,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                    ) {
                        Text(if (bn) "লকডাউন সেট করুন" else "Set up lockdown", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        item {
            val context = LocalContext.current
            GuardianCard(containerColor = SoftCreamSurface) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = SoftCharcoal,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (bn) "ডিভাইস সামঞ্জস্য" else "Device compatibility",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        text = "Android ${Build.VERSION.RELEASE}",
                        color = SoftCharcoal,
                        backgroundColor = ButterYellowSoft,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = GuardOemCompat.guidance(bn),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { GuardOemCompat.openAutostartSettings(context) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                ) {
                    Text(
                        text = GuardOemCompat.settingsButtonLabel(bn),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        item {
            GuardianCard(containerColor = SoftCreamSurface) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Sms, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (bn) "ট্রিগার কীওয়ার্ড" else "Trigger keyword",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (bn) {
                        "যেকোনো নম্বর থেকে এই কীওয়ার্ডসহ SMS এলে সাইরেন ও লোকেশন রিপ্লাই চালু হবে।"
                    } else {
                        "Any sender who texts this keyword triggers the siren and gets a location reply."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    label = { Text(if (bn) "কীওয়ার্ড" else "Keyword") },
                    colors = guardFieldColors(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.setTriggerKeyword(keyword) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                ) {
                    Text(if (bn) "কীওয়ার্ড সংরক্ষণ" else "Save keyword", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (bn) {
                        "একাধিক কীওয়ার্ড কমা দিয়ে লিখুন (যেমন: where are you, help me)। WhatsApp/Telegram বন্ধ থাকলে ট্রিগার হবে না।"
                    } else {
                        "Separate multiple keywords with commas (for example: where are you, help me). Chat apps only trigger while their notifications are allowed."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
        }

        if (GuardRemoteLogger.ENABLED) {
        item {
            GuardianCard(containerColor = SoftCreamSurface) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.BugReport, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (bn) "লাইভ ডায়াগনস্টিকস" else "Live diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        text = if (settings.testerName.isBlank()) {
                            if (bn) "নাম দিন" else "Set name"
                        } else {
                            if (bn) "চালু" else "Live"
                        },
                        color = if (settings.testerName.isBlank()) WarmCoral else SageGreen,
                        backgroundColor = if (settings.testerName.isBlank()) WarmCoralSoft else SageGreenSoft,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (bn) {
                        "এই ফোনের লগ স্বয়ংক্রিয়ভাবে Guardian টিমের কাছে পাঠানো হয়, যাতে তারা দূর থেকে সমস্যা দেখে ঠিক করতে পারে। এই ডিভাইস চিনতে টেস্টারের নাম দিন।"
                    } else {
                        "This phone's logs are sent automatically to the Guardian team so they can see and fix problems remotely. Add a tester name so this device is easy to identify."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = testerName,
                    onValueChange = { testerName = it.take(60) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    label = { Text(if (bn) "টেস্টারের নাম" else "Tester name") },
                    colors = guardFieldColors(),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        viewModel.setTesterName(testerName)
                        viewModel.refreshDiagnosticsStatus()
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                ) {
                    Text(if (bn) "টেস্টারের নাম সংরক্ষণ" else "Save tester name", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${if (bn) "সর্বশেষ আপলোড" else "Last upload"}: $diagnosticsStatus",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                TextButton(
                    onClick = { viewModel.sendDiagnosticsNow() },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(
                        text = if (bn) "এখনই লগ পাঠান" else "Send logs now",
                        color = SoftCharcoal,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        }

        item {
            GuardianCard(containerColor = SoftCreamSurface) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Sensors, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (bn) "সেন্সর ও অটো-স্টার্ট" else "Sensors & auto-start",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                GuardSwitchRow(
                    label = if (bn) "সিম পরিবর্তন সতর্কতা" else "SIM change detection",
                    checked = settings.sensorSim,
                    onCheckedChange = viewModel::setSensorSim,
                )
                GuardSwitchRow(
                    label = if (bn) "রিবুটের পর গার্ড চালু" else "Restart Guard after reboot",
                    checked = settings.autoStart,
                    onCheckedChange = viewModel::setAutoStart,
                )
                GuardSwitchRow(
                    label = if (bn) "লোকেশন রিপ্লাই পাঠান" else "Send location reply",
                    checked = settings.locationReplyEnabled,
                    onCheckedChange = viewModel::setLocationReplyEnabled,
                )
                GuardSwitchRow(
                    label = if (bn) "ট্রিগারে ছবি তুলুন" else "Capture intruder photos",
                    subtitle = if (bn) {
                        "অ্যালার্মের সময় পেছনের ও সামনের ক্যামেরা থেকে ১টি করে ছবি তুলে অ্যালার্ট চ্যাটে (যেমন WhatsApp) নিরাপদ ভিউ লিংক পাঠানো হবে।"
                    } else {
                        "On an alert, captures rear and front photos and sends a private view link in the alert chat (for example WhatsApp)."
                    },
                    checked = settings.photoCaptureEnabled,
                    onCheckedChange = { enabled ->
                        if (!enabled) {
                            viewModel.setPhotoCaptureEnabled(false)
                        } else if (GuardPermissions.hasPermission(context, Manifest.permission.CAMERA)) {
                            viewModel.setPhotoCaptureEnabled(true)
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                )
            }
        }

        item {
            GuardianCard(containerColor = SoftCreamSurface) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (bn) "সেফ জোন" else "Safe zone",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (bn) {
                        "এই জোনে সেন্সর অ্যালার্ম বাজবে না, শুধু লগ হবে।"
                    } else {
                        "Sensor alerts here are logged, not sounded."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                GuardSwitchRow(
                    label = if (bn) "সেফ জোন চালু" else "Enable safe zone",
                    subtitle = if (settings.safeZoneLat != 0.0 || settings.safeZoneLng != 0.0) {
                        if (bn) "লোকেশন সংরক্ষিত" else "Location saved"
                    } else {
                        if (bn) "এখনো সেট করা হয়নি" else "Not configured yet"
                    },
                    checked = settings.safeZoneEnabled,
                    onCheckedChange = viewModel::setSafeZoneEnabled,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (bn) "ব্যাসার্ধ" else "Radius",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(100f, 250f, 500f, 1000f).forEach { radius ->
                        FilterChip(
                            selected = settings.safeZoneRadiusMeters == radius,
                            onClick = { viewModel.setSafeZoneRadius(radius) },
                            label = { Text("${radius.toInt()}m") },
                            shape = RoundedCornerShape(50),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SoftCharcoal,
                                selectedLabelColor = OnCharcoal,
                                containerColor = CreamFieldSurface,
                                labelColor = TextSecondary,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = settings.safeZoneRadiusMeters == radius,
                                borderColor = SoftOutline,
                                selectedBorderColor = SoftCharcoal,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { viewModel.updateSafeZoneToCurrentLocation() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = PowderBlue, contentColor = SoftCharcoal),
                ) {
                    Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (bn) "বর্তমান লোকেশন ব্যবহার করুন" else "Use current location", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        item {
            GuardianCard(containerColor = SoftCreamSurface) {
                SectionHeader(
                    title = if (bn) "গার্ড ইতিহাস" else "Guard history",
                    subtitle = if (bn) "শুধু এই ডিভাইসে সংরক্ষিত" else "Stored only on this device",
                    actionLabel = if (events.isNotEmpty()) (if (bn) "মুছুন" else "Clear") else null,
                    onActionClick = if (events.isNotEmpty()) ({ viewModel.clearHistory() }) else null,
                )
                Spacer(Modifier.height(12.dp))
                if (events.isEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Outlined.History, contentDescription = null, tint = TextMuted)
                        Text(
                            text = if (bn) "এখনো কোনো গার্ড ইভেন্ট নেই।" else "No Guard events yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                } else {
                    events.take(8).forEachIndexed { index, event ->
                        GuardEventRow(event = event, bn = bn, timeFmt = timeFmt, isLast = index == events.take(8).lastIndex)
                    }
                }
            }
        }

        item {
            GuardianCard(containerColor = WarmCoralSoft, dottedBorder = true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = WarmCoral)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (bn) "সাইরেন পরীক্ষা" else "Test the siren",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        Text(
                            text = if (bn) "১০ সেকেন্ডের অ্যালার্ম" else "10-second alarm",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                    Button(
                        onClick = { viewModel.testSiren() },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = WarmCoral, contentColor = OnCharcoal),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(if (bn) "টেস্ট" else "Test", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        item {
            Text(
                text = if (bn) {
                    "অফলাইনে কাজ করে। জরুরি অবস্থায় ৯৯৯ কল করুন।"
                } else {
                    "Works offline. In a real emergency call 999."
                },
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

private enum class GuardSetupStage { ACCESS, PIN, CONTACT }

@Composable
fun GuardSetupScreen(
    bn: Boolean,
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModel: GuardViewModel = viewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val locationConsent by viewModel.locationConsent.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val primaryContact by viewModel.primaryEmergencyContact.collectAsStateWithLifecycle()
    var stage by rememberSaveable { mutableStateOf(GuardSetupStage.ACCESS) }
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var pinSaved by remember { mutableStateOf(false) }
    var pinError by remember { mutableStateOf<String?>(null) }
    var editingPin by remember { mutableStateOf(false) }
    var contactName by rememberSaveable { mutableStateOf("") }
    var contactRelation by rememberSaveable { mutableStateOf("") }
    var contactPhone by rememberSaveable { mutableStateOf("") }
    var contactLanguage by rememberSaveable { mutableStateOf("en") }
    var contactConsent by rememberSaveable { mutableStateOf(false) }
    var contactEditing by rememberSaveable { mutableStateOf(false) }
    var contactSaved by remember { mutableStateOf(false) }
    var contactError by remember { mutableStateOf<String?>(null) }
    val accessReady = permissions.coreReady &&
        permissions.accessibility &&
        permissions.deviceLocationEnabled &&
        permissions.secureLock
    val pinReady = settings.hasPin || pinSaved
    val contactReady = primaryContact?.emergencyConsent == true || contactSaved

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshPermissions() }
    LaunchedEffect(message) {
        if (message != null) {
            delay(3_500)
            viewModel.dismissMessage()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .imePadding()
            .testTag("guard_setup_screen"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            GuardHeader(
                bn = bn,
                title = GuardCopy.setup(bn),
                eyebrow = if (bn) "সেটআপ" else "SETUP",
                onBack = onBack,
            )
        }

        if (message != null) {
            item {
                Surface(shape = RoundedCornerShape(20.dp), color = SoftCharcoal) {
                    Text(
                        text = message.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnCharcoal,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GuardStageChip(
                    label = if (bn) "১. অ্যাক্সেস" else "1. Access",
                    active = stage == GuardSetupStage.ACCESS,
                    done = accessReady,
                    onClick = { stage = GuardSetupStage.ACCESS },
                    modifier = Modifier.weight(1f),
                )
                GuardStageChip(
                    label = if (bn) "২. পিন" else "2. PIN",
                    active = stage == GuardSetupStage.PIN,
                    done = pinReady,
                    enabled = accessReady,
                    onClick = { if (accessReady) stage = GuardSetupStage.PIN },
                    modifier = Modifier.weight(1f),
                )
                GuardStageChip(
                    label = if (bn) "৩. পরিচিতি" else "3. Contact",
                    active = stage == GuardSetupStage.CONTACT,
                    done = contactReady,
                    enabled = accessReady && pinReady,
                    onClick = { if (accessReady && pinReady) stage = GuardSetupStage.CONTACT },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        when (stage) {
            GuardSetupStage.ACCESS -> item {
                GuardPermissionWizard(
                    bn = bn,
                    permissions = permissions,
                    onRefresh = { viewModel.refreshPermissions() },
                    onContinue = { if (accessReady) stage = GuardSetupStage.PIN },
                    continueEnabled = accessReady,
                )
            }

            GuardSetupStage.PIN -> item {
                GuardianCard(containerColor = SoftCreamSurface) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (bn) "২. ৪ ডিজিটের পিন" else "2. Your 4-digit PIN",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (bn) {
                            "সাইরেন বন্ধ বা গার্ড ডিসআর্ম করতে লাগবে। পিন কোথাও পাঠানো হয় না।"
                        } else {
                            "Silences the siren and disarms Guard. Never leaves this device."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (pinReady && !editingPin) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = SageGreen,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = if (bn) "পিন সংরক্ষিত" else "PIN saved",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    pin = ""
                                    confirmPin = ""
                                    pinError = null
                                    editingPin = true
                                },
                            ) {
                                Text(if (bn) "পরিবর্তন" else "Change", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    } else {
                        GuardPinField(
                            value = pin,
                            onValueChange = {
                                pin = it.filter(Char::isDigit).take(4)
                                pinSaved = false
                                pinError = null
                            },
                            label = if (bn) "নতুন পিন" else "New PIN",
                        )
                        Spacer(Modifier.height(8.dp))
                        GuardPinField(
                            value = confirmPin,
                            onValueChange = {
                                confirmPin = it.filter(Char::isDigit).take(4)
                                pinSaved = false
                                pinError = null
                            },
                            label = if (bn) "পিন নিশ্চিত করুন" else "Confirm PIN",
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (pin != confirmPin) {
                                    pinError = if (bn) "পিন দুটি মেলেনি" else "PINs do not match"
                                } else {
                                    viewModel.savePin(pin) { ok ->
                                        pinSaved = ok
                                        editingPin = false
                                        pinError = if (ok) null else if (bn) "পিন সংরক্ষণ ব্যর্থ" else "Could not save PIN"
                                        if (ok) {
                                            pin = ""
                                            confirmPin = ""
                                            stage = GuardSetupStage.CONTACT
                                        }
                                    }
                                }
                            },
                            enabled = pin.length == 4 && confirmPin.length == 4,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                        ) {
                            Text(if (bn) "পিন সংরক্ষণ" else "Save PIN", style = MaterialTheme.typography.labelLarge)
                        }
                        if (!pinError.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(text = pinError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = WarmCoral)
                        }
                    }
                }
            }

            GuardSetupStage.CONTACT -> item {
                GuardianCard(containerColor = SoftCreamSurface) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Sms, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                        Text(
                            text = if (bn) "৩. ইমার্জেন্সি পরিচিতি" else "3. Emergency contact",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (bn) {
                            "গার্ড ট্রিগার হলে এই ব্যক্তিকে স্বয়ংক্রিয় কল, এসএমএস ও খসড়া কেস ফাইল পাঠানো হবে। শুধু জিডি খসড়া, অফিসিয়াল জিডি নয়।"
                        } else {
                            "Guard can auto-call and SMS this person with an expiring draft case file. This is never an official GD."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    val savedContact = primaryContact
                    if (savedContact != null && !contactEditing) {
                        Text(savedContact.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = TextPrimary)
                        Text(
                            "${savedContact.relationshipLabel} • ${savedContact.phoneMasked}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (savedContact.preferredLanguage == "bn") "ভাষা: বাংলা" else "Language: English",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        val syncText = when (savedContact.syncStatus) {
                            "synced" -> if (bn) "অ্যাডমিনে সিঙ্ক হয়েছে" else "Admin synced"
                            "pending" -> if (bn) "অ্যাডমিন সিঙ্ক বাকি" else "Admin sync pending"
                            "failed" -> if (bn) "অ্যাডমিন সিঙ্ক ব্যর্থ" else "Admin sync failed; will retry"
                            else -> if (bn) "শুধু ডিভাইসে সংরক্ষিত" else "Saved on device"
                        }
                        val syncColor = when (savedContact.syncStatus) {
                            "synced" -> SageGreen
                            "failed" -> WarmCoral
                            else -> ButterYellow
                        }
                        StatusPill(text = syncText, color = syncColor)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (savedContact.emergencyConsent) {
                                    if (bn) "কল, এসএমএস ও খসড়া পিডিএফের সম্মতি সংরক্ষিত।" else "Call, SMS, and draft-PDF consent saved."
                                } else {
                                    if (bn) "সম্মতি প্রয়োজন।" else "Consent required."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    contactName = savedContact.name
                                    contactRelation = savedContact.relationshipLabel
                                    contactPhone = viewModel.decryptContactPhone(savedContact.phoneEncrypted)
                                    contactLanguage = savedContact.preferredLanguage
                                    contactConsent = true
                                    contactError = null
                                    contactEditing = true
                                },
                            ) {
                                Text(if (bn) "পরিবর্তন" else "Change", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = contactName,
                            onValueChange = { contactName = it; contactError = null },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(if (bn) "পূর্ণ নাম" else "Full name") },
                            shape = RoundedCornerShape(18.dp),
                            colors = guardFieldColors(),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = contactRelation,
                            onValueChange = { contactRelation = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(if (bn) "সম্পর্ক (যেমন বোন)" else "Relationship (e.g. Sister)") },
                            shape = RoundedCornerShape(18.dp),
                            colors = guardFieldColors(),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = contactPhone,
                            onValueChange = {
                                contactPhone = it
                                contactError = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(if (bn) "মোবাইল (017... বা +880...)" else "Phone (017... or +880...)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = RoundedCornerShape(18.dp),
                            colors = guardFieldColors(),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (bn) "পছন্দের ভাষা" else "Preferred language",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = contactLanguage == "en",
                                onClick = { contactLanguage = "en" },
                                label = { Text("English") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftCharcoal,
                                    selectedLabelColor = OnCharcoal,
                                ),
                            )
                            FilterChip(
                                selected = contactLanguage == "bn",
                                onClick = { contactLanguage = "bn" },
                                label = { Text("বাংলা") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftCharcoal,
                                    selectedLabelColor = OnCharcoal,
                                ),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.Top) {
                            Checkbox(
                                checked = contactConsent,
                                onCheckedChange = {
                                    contactConsent = it
                                    contactError = null
                                },
                                colors = CheckboxDefaults.colors(checkedColor = SoftCharcoal, checkmarkColor = OnCharcoal),
                            )
                            Text(
                                text = if (bn) {
                                    "আমি সম্মতি দিচ্ছি যে গার্ড ট্রিগার হলে আমাকে স্বয়ংক্রিয় কল, এসএমএস ও খসড়া কেস পিডিএফ পাঠানো হবে।"
                                } else {
                                    "I consent to automated calls, SMS, and a draft case-file PDF if Guard triggers."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                        if (!contactError.isNullOrBlank()) {
                            Text(contactError.orEmpty(), style = MaterialTheme.typography.labelSmall, color = WarmCoral)
                        }
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                viewModel.saveEmergencyContact(
                                    name = contactName,
                                    relation = contactRelation,
                                    phone = contactPhone,
                                    preferredLanguage = contactLanguage,
                                    consent = contactConsent,
                                ) { result ->
                                    contactSaved = result.saved
                                    contactError = if (result.saved) null else result.message
                                    if (result.saved) contactEditing = false
                                }
                            },
                            enabled = contactName.trim().length >= 2 && contactPhone.isNotBlank() && contactConsent,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                        ) {
                            Text(if (bn) "পরিচিতি সংরক্ষণ" else "Save emergency contact", style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (bn) {
                                "অফলাইনে থাকলে পরিচিতি ডিভাইসে সংরক্ষিত হবে এবং অ্যাডমিন সিঙ্ক বাকি দেখাবে।"
                            } else {
                                "If offline, this saves on-device and shows admin sync pending until retry."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                }
            }
        }

        item {
            GuardianCard(containerColor = SoftCreamSurface) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                    Text(
                        text = if (bn) "লোকেশন শেয়ারিং সম্মতি" else "Location-sharing consent",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = GuardCopy.locationSharingDisclosure(bn),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Checkbox(
                        checked = locationConsent,
                        onCheckedChange = { checked ->
                            if (checked != locationConsent) viewModel.setLocationConsent(checked)
                        },
                        modifier = Modifier.testTag("guard_setup_location_consent"),
                        colors = CheckboxDefaults.colors(checkedColor = SoftCharcoal, checkmarkColor = OnCharcoal),
                    )
                    Text(
                        text = if (bn) {
                            "আমি বুঝেছি এবং সশস্ত্র অবস্থায় এই লোকেশন শেয়ারিংয়ে সম্মত।"
                        } else {
                            "I understand and consent to this location sharing while Guard is armed."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                }
            }
        }

        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Button(
                    onClick = { viewModel.completeSetup(onDone) },
                    enabled = pinReady && accessReady && contactReady && locationConsent,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("guard_setup_finish"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (bn) "গার্ড সেটআপ সম্পন্ন করুন" else "Finish Guard setup",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (!pinReady || !accessReady || !contactReady || !locationConsent) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when {
                            !accessReady && bn -> "আগে ১. অ্যাক্সেস সম্পূর্ণ করুন।"
                            !accessReady -> "Finish 1. Access first."
                            !pinReady && bn -> "২. পিন সংরক্ষণ করুন।"
                            !pinReady -> "Save your PIN in 2."
                            !contactReady && bn -> "৩. সম্মতিসহ ইমার্জেন্সি পরিচিতি যোগ করুন।"
                            !contactReady -> "Add a consented emergency contact in 3."
                            bn -> "লোকেশন শেয়ারিং সম্মতি নিশ্চিত করুন।"
                            else -> "Confirm location-sharing consent."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun GuardStageChip(
    label: String,
    active: Boolean,
    done: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(50),
        color = when {
            active -> SoftCharcoal
            done -> SageGreenSoft
            else -> SoftCreamSurface
        },
        border = BorderStroke(1.dp, if (active) SoftCharcoal else SoftOutline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (done) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = if (active) OnCharcoal else SageGreen,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = when {
                    active -> OnCharcoal
                    enabled -> TextPrimary
                    else -> TextMuted
                },
            )
        }
    }
}

@Composable
internal fun GuardHeader(
    bn: Boolean,
    title: String,
    eyebrow: String,
    onBack: () -> Unit,
    subtitle: String = GuardCopy.subtitle(bn),
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(42.dp).clip(CircleShape).clickable(onClick = onBack),
                shape = CircleShape,
                color = SoftCreamSurface,
                border = BorderStroke(1.dp, SoftOutline),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = SoftCharcoal, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(text = eyebrow, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                )
            }
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.padding(start = 54.dp, top = 2.dp),
        )
    }
}

@Composable
private fun GuardHeroCard(
    bn: Boolean,
    settings: GuardSettings,
    armed: Boolean,
    alarmActive: Boolean,
    onSetup: () -> Unit,
    onArm: () -> Unit,
    onDisarm: () -> Unit,
    onStopAlarm: () -> Unit,
) {
    val timeFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    OrganicEditorialCard(
        containerColor = when {
            alarmActive -> WarmCoralSoft
            armed -> SageGreenSoft
            else -> ButterYellowSoft
        },
        blobColor = when {
            alarmActive -> WarmCoral
            armed -> SageGreen
            else -> ButterYellow
        },
        accentShapeColor = if (armed) PowderBlue else PastelPink,
        dottedBorder = alarmActive,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                text = when {
                    alarmActive -> if (bn) "অ্যালার্ম চলছে" else "ALARM ACTIVE"
                    armed -> GuardCopy.armed(bn)
                    else -> GuardCopy.disarmed(bn)
                },
                color = if (alarmActive) WarmCoral else SoftCharcoal,
                backgroundColor = if (alarmActive) SoftCreamSurface else SoftCreamSurface,
            )
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                tint = SoftCharcoal,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = when {
                !settings.setupComplete || !settings.hasPin -> if (bn) "সেটআপ অসম্পূর্ণ" else "Setup incomplete"
                alarmActive -> if (bn) "সম্ভাব্য অননুমোদিত ব্যবহার" else "Possible unauthorized use"
                armed -> if (bn) "ফোন পাহারা দিচ্ছে" else "Your phone is being watched"
                else -> if (bn) "গার্ড নিষ্ক্রিয়" else "Guard is standing down"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = when {
                !settings.setupComplete || !settings.hasPin ->
                    if (bn) "সেটআপ শেষ করুন।" else "Finish Guard setup."
                alarmActive ->
                    if (bn) "সাইরেন বন্ধ করতে পিন দিন।" else "Enter your PIN to silence the siren."
                armed -> if (bn) {
                    "শেষ চালু: ${timeFmt.format(Date(if (settings.lastArmedAtMillis > 0L) settings.lastArmedAtMillis else System.currentTimeMillis()))}"
                } else {
                    "Armed since ${timeFmt.format(Date(if (settings.lastArmedAtMillis > 0L) settings.lastArmedAtMillis else System.currentTimeMillis()))}"
                }
                else -> if (bn) "এক ট্যাপে চালু করুন।" else "Arm in one tap."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(16.dp))
        when {
            !settings.setupComplete || !settings.hasPin -> {
                Button(
                    onClick = onSetup,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("guard_open_setup"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                ) {
                    Text(GuardCopy.setup(bn), style = MaterialTheme.typography.labelLarge)
                }
            }
            alarmActive -> {
                Button(
                    onClick = onStopAlarm,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("guard_stop_alarm"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = WarmCoral, contentColor = OnCharcoal),
                ) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (bn) "পিন দিয়ে অ্যালার্ম বন্ধ" else "Stop alarm with PIN", style = MaterialTheme.typography.labelLarge)
                }
            }
            armed -> {
                Button(
                    onClick = onDisarm,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("guard_disarm_btn"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                ) {
                    Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(GuardCopy.disarm(bn), style = MaterialTheme.typography.labelLarge)
                }
            }
            else -> {
                Button(
                    onClick = onArm,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("guard_arm_btn"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                ) {
                    Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(GuardCopy.arm(bn), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun GuardSwitchRow(
    label: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = SoftCharcoal,
                checkedTrackColor = ButterYellow,
                uncheckedThumbColor = SoftCharcoal,
                uncheckedTrackColor = OliveTrack,
                uncheckedBorderColor = SoftOutline,
            ),
        )
    }
}

@Composable
private fun GuardLockdownRow(
    label: String,
    ready: Boolean,
    required: Boolean,
    bn: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        StatusPill(
            text = when {
                ready -> if (bn) "প্রস্তুত" else "Ready"
                required -> if (bn) "প্রয়োজন" else "Needed"
                else -> if (bn) "ঐচ্ছিক" else "Optional"
            },
            color = when {
                ready -> SageGreen
                required -> WarmCoral
                else -> TextMuted
            },
            backgroundColor = when {
                ready -> SageGreenSoft
                required -> WarmCoralSoft
                else -> CreamFieldSurface
            },
        )
    }
}

@Composable
internal fun GuardPinField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        shape = RoundedCornerShape(18.dp),
        colors = guardFieldColors(),
    )
}

@Composable
internal fun guardFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = SoftCharcoal,
    unfocusedBorderColor = SoftOutline,
    focusedContainerColor = CreamFieldSurface,
    unfocusedContainerColor = CreamFieldSurface,
    focusedLabelColor = SoftCharcoal,
    unfocusedLabelColor = TextSecondary,
    cursorColor = SoftCharcoal,
)

@Composable
internal fun GuardPinDialog(
    bn: Boolean,
    title: String,
    pin: String,
    onPinChange: (String) -> Unit,
    errorText: String?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SoftCreamSurface,
        shape = RoundedCornerShape(28.dp),
        title = { Text(text = title, style = MaterialTheme.typography.titleMedium, color = TextPrimary) },
        text = {
            Column {
                Text(
                    text = if (bn) "আপনার ৪ ডিজিটের গার্ড পিন দিন।" else "Enter your 4-digit Guard PIN.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = onPinChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(if (bn) "পিন" else "PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(18.dp),
                    colors = guardFieldColors(),
                )
                if (!errorText.isNullOrBlank() && errorText.contains("PIN", ignoreCase = true)) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmCoral,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = pin.length == 4) {
                Text(
                    text = if (bn) "নিশ্চিত করুন" else "Confirm",
                    color = if (pin.length == 4) SoftCharcoal else TextMuted,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (bn) "বাতিল" else "Cancel", color = TextSecondary) }
        },
    )
}

@Composable
private fun GuardEventRow(
    event: GuardEventEntity,
    bn: Boolean,
    timeFmt: SimpleDateFormat,
    isLast: Boolean,
) {
    val accent = when {
        event.eventType.contains("trigger") || event.eventType.contains("siren") -> WarmCoral
        event.eventType.contains("armed") || event.eventType.contains("boot") -> SageGreen
        else -> ButterYellow
    }
    TimelineStepRow(
        title = GuardCopy.eventLabel(event.eventType, bn),
        subtitle = event.note,
        timestamp = timeFmt.format(Date(event.timestampMillis)),
        isLast = isLast,
        accentColor = accent,
    )
}
