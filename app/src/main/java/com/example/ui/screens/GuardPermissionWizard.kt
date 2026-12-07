package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.guard.GuardOemCompat
import com.example.guard.GuardPermissionState
import com.example.guard.GuardPermissions
import com.example.ui.theme.ButterYellowSoft
import com.example.ui.theme.CreamFieldSurface
import com.example.ui.theme.GuardianCard
import com.example.ui.theme.OliveTrack
import com.example.ui.theme.OnCharcoal
import com.example.ui.theme.SageGreen
import com.example.ui.theme.SageGreenSoft
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.SoftCreamSurface
import com.example.ui.theme.SoftOutline
import com.example.ui.theme.StatusPill
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmCoral
import com.example.ui.theme.WarmCoralSoft
import kotlinx.coroutines.delay

private enum class GuardPermissionTier { REQUIRED, RECOMMENDED, OPTIONAL }

private data class GuardPermissionStep(
    val icon: ImageVector,
    val title: String,
    val why: String,
    val tier: GuardPermissionTier,
    val disclosure: String? = null,
    val granted: Boolean,
    val usesRuntimeDialog: Boolean = false,
    val isSmsPermission: Boolean = false,
    val action: () -> Unit,
)

@Composable
internal fun GuardPermissionWizard(
    bn: Boolean,
    permissions: GuardPermissionState,
    onRefresh: () -> Unit,
    onContinue: () -> Unit,
    continueEnabled: Boolean,
) {
    val context = LocalContext.current
    var deniedOnce by remember { mutableStateOf(false) }
    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        onRefresh()
        deniedOnce = result.values.any { granted -> !granted }
    }
    val requestRuntime: (Array<String>) -> Unit = { wanted ->
        deniedOnce = false
        runtimeLauncher.launch(wanted)
    }
    val openAppSettings: () -> Unit = {
        context.startGuardSettings(GuardPermissions.applicationDetailsSettingsIntent(context))
    }

    LaunchedEffect(Unit) {
        while (true) {
            onRefresh()
            delay(1_500L)
        }
    }

    val steps = buildList {
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.Sms,
                title = if (bn) "SMS গ্রহণ" else "Receive SMS",
                why = if (bn) "আসা SMS-এ গোপন কীওয়ার্ড খোঁজে।" else "Checks incoming SMS for your secret keyword.",
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.smsReceive,
                usesRuntimeDialog = true,
                isSmsPermission = true,
                action = { requestRuntime(arrayOf(Manifest.permission.RECEIVE_SMS)) },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.Sms,
                title = if (bn) "SMS পাঠানো" else "Send SMS",
                why = if (bn) "জরুরি পরিচিতদের লোকেশন SMS পাঠায়।" else "Sends your location to emergency contacts.",
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.smsSend,
                usesRuntimeDialog = true,
                isSmsPermission = true,
                action = { requestRuntime(arrayOf(Manifest.permission.SEND_SMS)) },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.Phone,
                title = if (bn) "ফোন নম্বর অ্যাক্সেস" else "Phone number access",
                why = if (bn) "নিজের নম্বরে জরুরি SMS পাঠানো এড়াতে সহায়তা করে।" else "Lets Guardian avoid sending emergency SMS to your own number.",
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.readPhoneState,
                usesRuntimeDialog = true,
                action = { requestRuntime(arrayOf(Manifest.permission.READ_PHONE_STATE)) },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.LocationOn,
                title = if (bn) "সঠিক লোকেশন" else "Precise location",
                why = if (bn) {
                    "গার্ড সক্রিয় থাকলে প্রতি ৩ মিনিটে অবস্থান আপডেট এবং জরুরি অবস্থায় দ্রুত শেয়ারিংয়ের জন্য।"
                } else {
                    "Used for mandatory 3-minute location updates while armed and fast emergency sharing."
                },
                disclosure = GuardCopy.locationSharingDisclosure(bn),
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.fineLocation,
                usesRuntimeDialog = true,
                action = {
                    requestRuntime(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.Notifications,
                title = if (bn) "নোটিফিকেশন" else "Notifications",
                why = when {
                    permissions.notificationsPermissionGranted && !permissions.notificationsEnabled ->
                        if (bn) {
                            "অনুমতি দেওয়া হয়েছে, কিন্তু Guardian-এর নোটিফিকেশন বন্ধ আছে। অ্যালার্ম দেখাতে Allow notifications চালু করুন।"
                        } else {
                            "Permission is granted, but Guardian notifications are turned off. Turn on Allow notifications so alarms can appear."
                        }
                    bn -> "অ্যালার্ম ও সতর্কতা দেখায়।"
                    else -> "Shows the alarm and protection alerts."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.notificationsEnabled,
                usesRuntimeDialog = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                action = {
                    if (
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !GuardPermissions.hasNotificationPermission(context)
                    ) {
                        requestRuntime(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    } else {
                        context.startGuardSettings(
                            GuardPermissions.appNotificationSettingsIntent(context),
                            GuardPermissions.applicationDetailsSettingsIntent(context),
                        )
                    }
                },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.LocationOn,
                title = if (bn) "লোকেশন সার্ভিস" else "Location services",
                why = if (bn) "লোকেশন পাঠাতে Android লোকেশন চালু থাকতে হবে।" else "Android location must be on to send location.",
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.deviceLocationEnabled,
                action = {
                    context.startGuardSettings(GuardPermissions.locationSettingsIntent())
                },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.Lock,
                title = if (bn) "সুরক্ষিত স্ক্রিন লক" else "Secure screen lock",
                why = if (bn) {
                    "পিন দেওয়ার পর ফোন লক থাকবে। এটি ছাড়া গার্ড চালু করা যাবে না।"
                } else {
                    "Keeps the phone locked after the Guard PIN. Required before arming."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.secureLock,
                action = {
                    context.startGuardSettings(
                        GuardPermissions.deviceSecuritySettingsIntent(),
                        GuardPermissions.applicationDetailsSettingsIntent(context),
                    )
                },
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(
                GuardPermissionStep(
                    icon = Icons.Outlined.LocationOn,
                    title = if (bn) "ব্যাকগ্রাউন্ড লোকেশন" else "Background location",
                    why = if (bn) "অ্যাপ বন্ধ থাকলেও লোকেশন পাঠায়।" else "Sends location even when the app is closed.",
                    tier = GuardPermissionTier.RECOMMENDED,
                    granted = permissions.backgroundLocation,
                    action = {
                        context.startGuardSettings(GuardPermissions.applicationDetailsSettingsIntent(context))
                    },
                ),
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(
                GuardPermissionStep(
                    icon = Icons.Outlined.NotificationsActive,
                    title = if (bn) "ফুল-স্ক্রিন অ্যালার্ম" else "Full-screen alarm",
                    why = if (bn) "লক স্ক্রিনেও অ্যালার্ম দেখায়।" else "Shows the alarm over the lock screen.",
                    tier = GuardPermissionTier.RECOMMENDED,
                    granted = permissions.fullScreenIntent,
                    action = {
                        context.startGuardSettings(
                            GuardPermissions.fullScreenIntentSettingsIntent(context),
                            GuardPermissions.applicationDetailsSettingsIntent(context),
                        )
                    },
                ),
            )
        }
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.Layers,
                title = if (bn) "অন্য অ্যাপের ওপর দেখানো" else "Display over other apps",
                why = if (bn) "অন্য অ্যাপের ওপরেও অ্যালার্ম দেখায়।" else "Keeps the alarm above other apps.",
                tier = GuardPermissionTier.RECOMMENDED,
                granted = permissions.overlay,
                action = {
                    context.startGuardSettings(
                        GuardPermissions.overlaySettingsIntent(context),
                        GuardPermissions.applicationDetailsSettingsIntent(context),
                    )
                },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.BatteryChargingFull,
                title = if (bn) "ব্যাটারি অপটিমাইজেশন" else "Battery optimisation",
                why = if (bn) "স্ক্রিন বন্ধ থাকলেও গার্ড চালু রাখে।" else "Keeps Guard running when the screen is off.",
                tier = GuardPermissionTier.RECOMMENDED,
                granted = permissions.batteryOptimizationIgnored,
                action = {
                    context.startGuardSettings(
                        GuardPermissions.batteryOptimizationSettingsIntent(context),
                        GuardPermissions.applicationDetailsSettingsIntent(context),
                    )
                },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.NotificationsActive,
                title = if (bn) "চ্যাট কীওয়ার্ড অ্যাক্সেস" else "Chat keyword access",
                why = if (bn) {
                    "WhatsApp, Telegram ও অন্য মেসেজিং অ্যাপের নোটিফিকেশন পড়ে কীওয়ার্ড শনাক্ত করে। " +
                        "সমর্থিত হলে Message notifications দিন; না পারলে নিচের accessibility fallback চালু করুন। " +
                        "Android 13+-এ টগল ধূসর থাকলে App info → ⋮ → Allow restricted settings খুলুন।"
                } else {
                    "Reads chat notifications from WhatsApp, Telegram and other messaging apps so the keyword can trigger Guard. " +
                        "Enable Message notifications where possible; if Android blocks it, turn on the accessibility fallback below. " +
                        "If the toggle is greyed out on Android 13+, open App info → ⋮ → Allow restricted settings."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.messagingTriggerReady,
                action = {
                    context.startGuardSettings(
                        GuardPermissions.notificationListenerSettingsIntent(context),
                        GuardPermissions.notificationListenerListSettingsIntent(),
                    )
                },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.AccessibilityNew,
                title = if (bn) "পাওয়ার-অফ সুরক্ষা (আবশ্যক)" else "Power-off protection (required)",
                why = if (bn) {
                    "ইমার্জেন্সিতে পাওয়ার বাটন ব্লক করে এবং পাওয়ার মেনু সাথে সাথে বন্ধ করে। " +
                        "এটি চালু না থাকলে গার্ড সশস্ত্র হবে না। " +
                        "Message notifications না পেলে এই সার্ভিস চ্যাট কীওয়ার্ডও পড়তে পারে। " +
                        "Android 13+-এ টগল ধূসর থাকলে App info থেকে restricted settings অনুমতি দিন।"
                } else {
                    "Blocks the power button and dismisses the power menu during an emergency. " +
                        "Guard will not arm without it. It also serves as the chat-notification fallback when Message notifications cannot be enabled. " +
                        "If the toggle is greyed out on Android 13+, allow restricted settings from App info."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.accessibility,
                action = {
                    context.startGuardSettings(
                        GuardPermissions.accessibilitySettingsIntent(context),
                        GuardPermissions.accessibilityListSettingsIntent(),
                    )
                },
            ),
        )
        add(
            GuardPermissionStep(
                icon = Icons.Outlined.AdminPanelSettings,
                title = if (bn) "ডিভাইস অ্যাডমিন" else "Device admin",
                why = if (bn) "গার্ড মুছে ফেলা কঠিন করে। ডেটা মুছতে পারে না।" else "Makes removing Guard harder. Cannot erase data.",
                tier = GuardPermissionTier.OPTIONAL,
                granted = permissions.deviceAdmin,
                action = {
                    context.startGuardSettings(
                        GuardPermissions.deviceAdminIntent(context),
                        GuardPermissions.applicationDetailsSettingsIntent(context),
                    )
                },
            ),
        )
    }

    var index by rememberSaveable {
        val firstMissing = steps.indexOfFirst { !it.granted }
        mutableIntStateOf(if (firstMissing >= 0) firstMissing else steps.lastIndex)
    }
    val safeIndex = index.coerceIn(0, steps.lastIndex)
    val current = steps[safeIndex]
    val grantedCount = steps.count { it.granted }
    val missingRequired = steps.count { it.tier == GuardPermissionTier.REQUIRED && !it.granted }

    LaunchedEffect(safeIndex) { deniedOnce = false }

    GuardianCard(containerColor = SoftCreamSurface) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (bn) "১. অ্যাক্সেস" else "1. Access",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
            )
            StatusPill(
                text = "$grantedCount / ${steps.size}",
                color = SoftCharcoal,
                backgroundColor = ButterYellowSoft,
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(OliveTrack),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(if (steps.isEmpty()) 0f else grantedCount.toFloat() / steps.size)
                    .clip(RoundedCornerShape(50))
                    .background(SageGreen),
            )
        }
        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = if (current.granted) SageGreenSoft else CreamFieldSurface,
            border = BorderStroke(1.dp, if (current.granted) SageGreen.copy(alpha = 0.35f) else SoftOutline),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = CircleShape,
                        color = if (current.granted) SageGreen else ButterYellowSoft,
                        border = BorderStroke(1.dp, SoftOutline),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = current.icon,
                                contentDescription = null,
                                tint = SoftCharcoal,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = (if (bn) "ধাপ ${safeIndex + 1}/${steps.size}" else "STEP ${safeIndex + 1} OF ${steps.size}") +
                                " · " + tierLabel(bn, current.tier),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                        Text(
                            text = current.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                    }
                    StatusPill(
                        text = when {
                            current.granted -> if (bn) "প্রস্তুত" else "Ready"
                            current.tier == GuardPermissionTier.OPTIONAL -> if (bn) "ঐচ্ছিক" else "Optional"
                            else -> if (bn) "প্রয়োজন" else "Needed"
                        },
                        color = when {
                            current.granted -> SageGreen
                            current.tier == GuardPermissionTier.OPTIONAL -> TextMuted
                            else -> WarmCoral
                        },
                        backgroundColor = when {
                            current.granted -> SageGreenSoft
                            current.tier == GuardPermissionTier.OPTIONAL -> CreamFieldSurface
                            else -> WarmCoralSoft
                        },
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = current.why,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                current.disclosure?.let { disclosure ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = disclosure,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                Spacer(Modifier.height(12.dp))
                when {
                    current.granted && !isLastStep(safeIndex, steps) -> Button(
                        onClick = { index = (safeIndex + 1).coerceAtMost(steps.lastIndex) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SoftCharcoal,
                            contentColor = OnCharcoal,
                        ),
                    ) {
                        Text(if (bn) "পরের অনুমতি" else "Next", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    current.granted -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = SageGreen,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (bn) "সব অ্যাক্সেস দেখা শেষ" else "All access reviewed",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                    }
                    else -> Button(
                        onClick = current.action,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SoftCharcoal,
                            contentColor = OnCharcoal,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (bn) "অনুমতি দিন" else "Give Permission", style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (
                    !current.granted &&
                    deniedOnce &&
                    current.isSmsPermission &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                ) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = ButterYellowSoft,
                        border = BorderStroke(1.dp, SoftOutline),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (bn) "Android SMS ব্লক করেছে?" else "Android blocked SMS?",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (bn) {
                                    "Android 15+ Play Store-এর বাইরে ইনস্টল করা অ্যাপের SMS ব্লক করে। " +
                                        "App info খুলে More (⋮) → Allow restricted settings চাপুন, " +
                                        "তারপর Permissions → SMS → Allow both করুন।"
                                } else {
                                    "Android 15+ blocks SMS for apps installed outside the Play Store. " +
                                        "Open App info, tap More (⋮) → Allow restricted settings, " +
                                        "then Permissions → SMS → Allow both."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            TextButton(onClick = openAppSettings) {
                                Text(
                                    text = if (bn) "App info খুলুন" else "Open App info",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
                if (
                    !current.granted &&
                    deniedOnce &&
                    current.usesRuntimeDialog &&
                    !current.isSmsPermission
                ) {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (bn) "ডায়ালগ না এলে" else "No dialog?",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                        TextButton(onClick = openAppSettings) {
                            Text(
                                text = if (bn) "অ্যাপ সেটিংস" else "App settings",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { index = (safeIndex - 1).coerceAtLeast(0) },
                        enabled = safeIndex > 0,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (bn) "পেছনে" else "Back", style = MaterialTheme.typography.labelLarge)
                    }
                    if (!current.granted && !isLastStep(safeIndex, steps)) {
                        TextButton(onClick = { index = (safeIndex + 1).coerceAtMost(steps.lastIndex) }) {
                            Text(
                                text = if (bn) "পরে" else "Skip",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onContinue,
            enabled = continueEnabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = SoftCharcoal,
                contentColor = OnCharcoal,
            ),
        ) {
            Text(if (bn) "পিন সেট করুন" else "Continue to PIN", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        if (!continueEnabled) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (bn) {
                    "$missingRequired টি আবশ্যক অনুমতি বাকি।"
                } else {
                    "$missingRequired required permission${if (missingRequired == 1) "" else "s"} left."
                },
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = ButterYellowSoft,
            border = BorderStroke(1.dp, SoftOutline),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BatteryChargingFull,
                        contentDescription = null,
                        tint = SoftCharcoal,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (bn) "ব্যাকগ্রাউন্ড নির্ভরযোগ্যতা" else "Background reliability",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = GuardOemCompat.guidance(bn),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                TextButton(onClick = { GuardOemCompat.openAutostartSettings(context) }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = GuardOemCompat.settingsButtonLabel(bn),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

private fun isLastStep(index: Int, steps: List<GuardPermissionStep>): Boolean = index == steps.lastIndex

private fun tierLabel(bn: Boolean, tier: GuardPermissionTier): String = when (tier) {
    GuardPermissionTier.REQUIRED -> if (bn) "আবশ্যক" else "REQUIRED"
    GuardPermissionTier.RECOMMENDED -> if (bn) "প্রস্তাবিত" else "RECOMMENDED"
    GuardPermissionTier.OPTIONAL -> if (bn) "ঐচ্ছিক" else "OPTIONAL"
}

private fun Context.startGuardSettings(primary: Intent, fallback: Intent? = null) {
    try {
        startActivity(primary)
    } catch (_: Exception) {
        if (fallback != null) {
            try {
                startActivity(fallback)
            } catch (_: Exception) {
            }
        }
    }
}
