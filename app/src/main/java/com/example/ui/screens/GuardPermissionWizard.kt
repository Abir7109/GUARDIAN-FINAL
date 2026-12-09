package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.guard.GuardOemCompat
import com.example.guard.GuardPermissionState
import com.example.guard.GuardPermissions
import com.example.ui.theme.ButterYellowSoft
import com.example.ui.theme.GuardianCard
import com.example.ui.theme.OliveTrack
import com.example.ui.theme.OnCharcoal
import com.example.ui.theme.PastelPinkSoft
import com.example.ui.theme.PowderBlueSoft
import com.example.ui.theme.SageGreen
import com.example.ui.theme.SageGreenSoft
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.SoftCreamSurface
import com.example.ui.theme.SoftOutline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

private enum class GuardPermissionTier { REQUIRED, RECOMMENDED, OPTIONAL }

private data class GuardPermissionStep(
    val stickerRes: Int,
    val title: String,
    val line: String,
    val tier: GuardPermissionTier,
    val granted: Boolean,
    val usesRuntimeDialog: Boolean = false,
    val actionLabel: String,
    val secondaryActionLabel: String? = null,
    val secondaryAction: (() -> Unit)? = null,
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
    var showRestrictedSettingsHelp by remember { mutableStateOf(false) }
    var restrictedSettingsOpened by remember { mutableStateOf(false) }
    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        onRefresh()
        if (result.values.any { granted -> !granted }) {
            showRestrictedSettingsHelp = true
        }
    }
    val requestRuntime: (Array<String>) -> Unit = { wanted ->
        runtimeLauncher.launch(wanted)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefresh()
        if (restrictedSettingsOpened) {
            restrictedSettingsOpened = false
            showRestrictedSettingsHelp = false
        }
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
                stickerRes = R.drawable.permission_receive_sms,
                title = if (bn) "SMS গ্রহণ" else "Receive SMS",
                line = if (bn) {
                    "আসা SMS-এ আপনার কীওয়ার্ড খোঁজে।"
                } else {
                    "Checks incoming SMS for your keyword."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.smsReceive,
                usesRuntimeDialog = true,
                actionLabel = if (bn) "SMS অনুমতি দিন" else "Allow SMS",
                action = { requestRuntime(arrayOf(Manifest.permission.RECEIVE_SMS)) },
            ),
        )
        add(
            GuardPermissionStep(
                stickerRes = R.drawable.permission_send_sms,
                title = if (bn) "জরুরি SMS পাঠানো" else "Send emergency SMS",
                line = if (bn) {
                    "অ্যালার্ম শুরু হলে বেছে নেওয়া পরিচিতদের SMS পাঠায়।"
                } else {
                    "Texts chosen contacts when an alarm starts."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.smsSend,
                usesRuntimeDialog = true,
                actionLabel = if (bn) "SMS পাঠানোর অনুমতি দিন" else "Allow sending SMS",
                action = { requestRuntime(arrayOf(Manifest.permission.SEND_SMS)) },
            ),
        )
        add(
            GuardPermissionStep(
                stickerRes = R.drawable.permission_phone_sim,
                title = if (bn) "ফোন ও সিম স্টেট" else "Phone & SIM state",
                line = if (bn) {
                    "সিম পরিবর্তন ও নিজের নম্বর শনাক্ত করে।"
                } else {
                    "Detects SIM changes and your own number."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.readPhoneState,
                usesRuntimeDialog = true,
                actionLabel = if (bn) "ফোন স্টেট অনুমতি দিন" else "Allow phone state",
                action = { requestRuntime(arrayOf(Manifest.permission.READ_PHONE_STATE)) },
            ),
        )
        add(
            GuardPermissionStep(
                stickerRes = R.drawable.permission_precise_location,
                title = if (bn) "সঠিক লোকেশন" else "Precise location",
                line = if (bn) {
                    "সশস্ত্র থাকলে ও জরুরি অবস্থায় লোকেশন শেয়ার করে।"
                } else {
                    "Shares location while armed and in an emergency."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.fineLocation,
                usesRuntimeDialog = true,
                actionLabel = if (bn) "সঠিক লোকেশন দিন" else "Allow precise location",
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
                stickerRes = R.drawable.permission_notifications,
                title = if (bn) "নোটিফিকেশন" else "Notifications",
                line = if (bn) {
                    "অ্যালার্ম ও সুরক্ষার অবস্থা দেখায়।"
                } else {
                    "Shows the alarm and protection status."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.notificationsEnabled,
                usesRuntimeDialog = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !GuardPermissions.hasNotificationPermission(context),
                actionLabel = if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !GuardPermissions.hasNotificationPermission(context)
                ) {
                    if (bn) "নোটিফিকেশন দিন" else "Allow notifications"
                } else {
                    if (bn) "নোটিফিকেশন সেটিংস" else "Open notification settings"
                },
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
                stickerRes = R.drawable.ic_guard_shield,
                title = if (bn) "ঐচ্ছিক: ট্রিগার ছবি" else "Optional: alert photos",
                line = if (bn) {
                    "অ্যালার্মের সময় পেছনের ও সামনের ক্যামেরা থেকে ছবি তুলে ট্রিগারকারীকে পাঠাতে দেয়।"
                } else {
                    "Lets Guard capture rear and front photos during an alert."
                },
                tier = GuardPermissionTier.OPTIONAL,
                granted = permissions.camera,
                usesRuntimeDialog = true,
                actionLabel = if (bn) "ক্যামেরা অনুমতি দিন" else "Allow camera",
                action = { requestRuntime(arrayOf(Manifest.permission.CAMERA)) },
            ),
        )
        add(
            GuardPermissionStep(
                stickerRes = R.drawable.permission_location_services,
                title = if (bn) "লোকেশন সার্ভিস" else "Location services",
                line = if (bn) {
                    "লোকেশন পাঠাতে Android লোকেশন চালু থাকতে হবে।"
                } else {
                    "Android location must be on to send it."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.deviceLocationEnabled,
                actionLabel = if (bn) "লোকেশন সেটিংস" else "Open location settings",
                action = {
                    context.startGuardSettings(GuardPermissions.locationSettingsIntent())
                },
            ),
        )
        add(
            GuardPermissionStep(
                stickerRes = R.drawable.permission_secure_lock,
                title = if (bn) "সুরক্ষিত স্ক্রিন লক" else "Secure screen lock",
                line = if (bn) {
                    "PIN দরকার এবং অ্যালার্মের পরে স্ক্রিন লক করে।"
                } else {
                    "Requires a PIN and locks the screen after an alarm."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.secureLock,
                actionLabel = if (bn) "স্ক্রিন লক সেটিংস" else "Open screen lock settings",
                action = {
                    context.startGuardSettings(
                        GuardPermissions.deviceSecuritySettingsIntent(),
                        GuardPermissions.applicationDetailsSettingsIntent(context),
                    )
                },
            ),
        )
        add(
            GuardPermissionStep(
                stickerRes = R.drawable.permission_accessibility,
                title = if (bn) "পাওয়ার-অফ শিল্ড" else "Power-off shield",
                line = if (bn) {
                    "সর্বোচ্চ চেষ্টায় পাওয়ার-অফ সুরক্ষা; Android এখনও বন্ধ করতে পারে।"
                } else {
                    "Best-effort power-off shield; Android can still power off."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.accessibility,
                actionLabel = if (bn) "অ্যাক্সেসিবিলিটি সেটিংস" else "Open accessibility settings",
                action = {
                    context.startGuardSettings(
                        GuardPermissions.accessibilitySettingsIntent(context),
                        GuardPermissions.accessibilityListSettingsIntent(),
                    )
                },
            ),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(
                GuardPermissionStep(
                    stickerRes = R.drawable.permission_background_location,
                    title = if (bn) "ব্যাকগ্রাউন্ড লোকেশন" else "Background location",
                    line = if (bn) {
                        "অ্যাপ বন্ধ থাকলেও লোকেশন আপডেট চালু রাখে।"
                    } else {
                        "Keeps location updates working when closed."
                    },
                    tier = GuardPermissionTier.RECOMMENDED,
                    granted = permissions.backgroundLocation,
                    actionLabel = if (bn) "অ্যাপ সেটিংস" else "Open app settings",
                    action = {
                        context.startGuardSettings(GuardPermissions.applicationDetailsSettingsIntent(context))
                    },
                ),
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(
                GuardPermissionStep(
                    stickerRes = R.drawable.permission_full_screen_alarm,
                    title = if (bn) "ফুল-স্ক্রিন অ্যালার্ম" else "Full-screen alarm",
                    line = if (bn) {
                        "লক স্ক্রিনের ওপরে অ্যালার্ম দেখায়।"
                    } else {
                        "Shows the alarm over the lock screen."
                    },
                    tier = GuardPermissionTier.RECOMMENDED,
                    granted = permissions.fullScreenIntent,
                    actionLabel = if (bn) "অ্যালার্ম সেটিংস" else "Open alarm settings",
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
                stickerRes = R.drawable.permission_overlay,
                title = if (bn) "অন্য অ্যাপের ওপর দেখানো" else "Display over other apps",
                line = if (bn) {
                    "অ্যালার্ম অন্য অ্যাপের ওপরে রাখে।"
                } else {
                    "Keeps the alarm above other apps."
                },
                tier = GuardPermissionTier.RECOMMENDED,
                granted = permissions.overlay,
                actionLabel = if (bn) "ওভারলে অনুমতি দিন" else "Allow display over apps",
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
                stickerRes = R.drawable.permission_battery,
                title = if (bn) "ব্যাটারি অপ্টিমাইজেশন" else "Battery optimisation",
                line = if (bn) {
                    "স্ক্রিন বন্ধ থাকলেও Guard চালু রাখে; OEM সীমা থাকতে পারে।"
                } else {
                    "Helps Guard run with the screen off; OEM limits may apply."
                },
                tier = GuardPermissionTier.RECOMMENDED,
                granted = permissions.batteryOptimizationIgnored,
                actionLabel = if (bn) "ব্যাটারি সেটিংস" else "Open battery settings",
                secondaryActionLabel = GuardOemCompat.settingsButtonLabel(bn),
                secondaryAction = { GuardOemCompat.openAutostartSettings(context) },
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
                stickerRes = R.drawable.permission_chat_keywords,
                title = if (bn) "চ্যাট নোটিফিকেশন অ্যাক্সেস" else "Chat notification access",
                line = if (bn) {
                    "কীওয়ার্ডের জন্য সমর্থিত চ্যাট পড়ে।"
                } else {
                    "Reads supported chats for your keyword."
                },
                tier = GuardPermissionTier.RECOMMENDED,
                granted = permissions.notificationListener,
                actionLabel = if (bn) "নোটিফিকেশন অ্যাক্সেস" else "Open notification access",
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
                stickerRes = R.drawable.permission_device_admin,
                title = if (bn) "ডিভাইস অ্যাডমিন" else "Device admin",
                line = if (bn) {
                    "Guard মুছে ফেলা কঠিন করে।"
                } else {
                    "Makes Guard harder to remove."
                },
                tier = GuardPermissionTier.OPTIONAL,
                granted = permissions.deviceAdmin,
                actionLabel = if (bn) "ডিভাইস অ্যাডমিন চালু করুন" else "Activate device admin",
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
        val firstMissingRequired = steps.indexOfFirst {
            it.tier == GuardPermissionTier.REQUIRED && !it.granted
        }
        val firstMissing = steps.indexOfFirst { !it.granted }
        val initial = when {
            firstMissingRequired >= 0 -> firstMissingRequired
            firstMissing >= 0 -> firstMissing
            else -> steps.lastIndex
        }
        mutableIntStateOf(initial.coerceAtLeast(0))
    }
    val safeIndex = index.coerceIn(0, steps.lastIndex)
    val current = steps[safeIndex]
    val requiredSteps = steps.filter { it.tier == GuardPermissionTier.REQUIRED }
    val grantedRequired = requiredSteps.count { it.granted }
    val requiredProgress = if (requiredSteps.isEmpty()) 0f else {
        grantedRequired.toFloat() / requiredSteps.size.toFloat()
    }
    val stickerTint = when {
        current.granted -> SageGreenSoft
        current.tier == GuardPermissionTier.REQUIRED -> ButterYellowSoft
        current.tier == GuardPermissionTier.RECOMMENDED -> PowderBlueSoft
        else -> PastelPinkSoft
    }
    val primaryLabel = when {
        current.granted && safeIndex < steps.lastIndex -> if (bn) "পরের চেক" else "Next check"
        current.granted -> ""
        else -> current.actionLabel
    }
    val primaryAction: () -> Unit = when {
        current.granted && safeIndex < steps.lastIndex -> {
            { index = (safeIndex + 1).coerceAtMost(steps.lastIndex) }
        }
        current.granted -> ({})
        else -> current.action
    }
    val showRestrictedHelp = showRestrictedSettingsHelp &&
        current.usesRuntimeDialog &&
        !current.granted

    LaunchedEffect(safeIndex) {
        showRestrictedSettingsHelp = false
        restrictedSettingsOpened = false
    }

    GuardianCard(containerColor = SoftCreamSurface) {
        Text(
            text = if (bn) {
                "আবশ্যক: $grantedRequired/${requiredSteps.size}"
            } else {
                "$grantedRequired of ${requiredSteps.size} required"
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
        )
        Spacer(Modifier.height(6.dp))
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
                    .fillMaxWidth(requiredProgress.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(50))
                    .background(SageGreen),
            )
        }
        Spacer(Modifier.height(16.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = stickerTint,
            border = BorderStroke(1.dp, SoftOutline),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.size(92.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            shape = RoundedCornerShape(22.dp),
                            color = SoftCreamSurface,
                            border = BorderStroke(1.dp, SoftOutline),
                        ) {
                            Image(
                                painter = painterResource(current.stickerRes),
                                contentDescription = null,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp),
                                contentScale = ContentScale.Fit,
                            )
                        }
                        if (current.granted) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(24.dp),
                                shape = CircleShape,
                                color = SageGreen,
                                border = BorderStroke(2.dp, SoftCreamSurface),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = OnCharcoal,
                                    modifier = Modifier.padding(4.dp),
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tierLabel(bn, current.tier),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = TextMuted,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = current.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = current.line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                if (primaryLabel.isNotEmpty()) {
                    Button(
                        onClick = primaryAction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SoftCharcoal,
                            contentColor = OnCharcoal,
                        ),
                    ) {
                        Text(primaryLabel, style = MaterialTheme.typography.labelLarge)
                        if (current.granted && safeIndex < steps.lastIndex) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
                if (showRestrictedHelp) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (bn) {
                            "Android এই অনুমতিটি ব্লক করেছে। Guardian AI-এর App info খুলে উপরের ডানদিকের ⋮ মেনু থেকে “Allow restricted settings” চালু করুন, তারপর এখানে ফিরে “${current.actionLabel}” আবার চাপুন।"
                        } else {
                            "Android blocked this permission. Open Guardian AI's App info, tap the ⋮ menu at the top-right, choose “Allow restricted settings”, then return here and tap “${current.actionLabel}” again."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            restrictedSettingsOpened = true
                            openAppSettings()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, SoftCharcoal),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = SoftCharcoal),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (bn) "অ্যাপ সেটিংস খুলুন" else "Open app settings",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                current.secondaryAction?.let { secondaryAction ->
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = secondaryAction) {
                        Text(
                            text = current.secondaryActionLabel.orEmpty(),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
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
            if (!current.granted && safeIndex < steps.lastIndex) {
                TextButton(onClick = { index = (safeIndex + 1).coerceAtMost(steps.lastIndex) }) {
                    Text(
                        text = if (bn) "পরে" else "Not now",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onContinue,
            enabled = continueEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = SoftCharcoal,
                contentColor = OnCharcoal,
            ),
        ) {
            Text(
                text = if (bn) "PIN সেট করুন" else "Continue to PIN",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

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
