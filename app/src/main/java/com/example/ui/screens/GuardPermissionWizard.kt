package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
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
import com.example.ui.theme.CreamFieldSurface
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
import com.example.ui.theme.StatusPill
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmCoral
import com.example.ui.theme.WarmCoralSoft
import kotlinx.coroutines.delay

private enum class GuardPermissionTier { REQUIRED, RECOMMENDED, OPTIONAL }

private data class GuardPermissionStep(
    val stickerRes: Int,
    val title: String,
    val why: String,
    val tier: GuardPermissionTier,
    val disclosure: String? = null,
    val granted: Boolean,
    val usesRuntimeDialog: Boolean = false,
    val isSmsPermission: Boolean = false,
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
                stickerRes = R.drawable.permission_receive_sms,
                title = if (bn) "SMS গ্রহণ" else "Receive SMS",
                why = if (bn) {
                    "আসা SMS-এ আপনার গোপন কীওয়ার্ড খোঁজে এবং জরুরি অবস্থা শুরু করতে পারে।"
                } else {
                    "Checks incoming SMS for your secret keyword and can start an emergency."
                },
                disclosure = if (bn) {
                    "কীওয়ার্ড মেলাতে আসা SMS-এর লেখা পড়া হয়। ডায়াগনস্টিকসের জন্য ছোট ট্রিগার-প্রিভিউ রাখা হতে পারে।"
                } else {
                    "Guard reads incoming message text to match the keyword. A short trigger preview may be kept for diagnostics."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.smsReceive,
                usesRuntimeDialog = true,
                isSmsPermission = true,
                actionLabel = if (bn) "SMS অনুমতি দিন" else "Allow SMS",
                action = { requestRuntime(arrayOf(Manifest.permission.RECEIVE_SMS)) },
            ),
        )
        add(
            GuardPermissionStep(
                stickerRes = R.drawable.permission_send_sms,
                title = if (bn) "জরুরি SMS পাঠানো" else "Send emergency SMS",
                why = if (bn) {
                    "ট্রিগার নিশ্চিত হলে আপনার বেছে নেওয়া পরিচিতদের জরুরি SMS পাঠায়।"
                } else {
                    "Sends an emergency SMS to the contacts you choose when a trigger is confirmed."
                },
                disclosure = if (bn) {
                    "বার্তায় লোকেশন ও ডিভাইসের তথ্য থাকতে পারে। অপারেটরের SMS চার্জ প্রযোজ্য হতে পারে।"
                } else {
                    "The message can include your location and device details. Carrier SMS charges may apply."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.smsSend,
                usesRuntimeDialog = true,
                isSmsPermission = true,
                actionLabel = if (bn) "SMS পাঠানোর অনুমতি দিন" else "Allow sending SMS",
                action = { requestRuntime(arrayOf(Manifest.permission.SEND_SMS)) },
            ),
        )
        add(
            GuardPermissionStep(
                stickerRes = R.drawable.permission_phone_sim,
                title = if (bn) "ফোন ও সিম স্টেট" else "Phone & SIM state",
                why = if (bn) {
                    "সিম পরিবর্তন শনাক্ত করতে এবং সম্ভব হলে নিজের নম্বরে SMS এড়াতে ফোন/সিমের মৌলিক অবস্থা পড়ে।"
                } else {
                    "Reads basic phone and SIM state to detect a SIM change and avoid your own number where possible."
                },
                disclosure = if (bn) {
                    "নিজের নম্বর শনাক্তকরণ সর্বোচ্চ চেষ্টা; অপারেটর ও ডিভাইসভেদে ভিন্ন হতে পারে।"
                } else {
                    "Own-number matching is best-effort and varies by carrier and device."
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
                why = if (bn) {
                    "Guard সশস্ত্র থাকলে এবং জরুরি অবস্থায় আপনার লোকেশন শেয়ার করে।"
                } else {
                    "Shares your location while Guard is armed and during an emergency."
                },
                disclosure = GuardCopy.locationSharingDisclosure(bn),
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
                why = when {
                    permissions.notificationsPermissionGranted && !permissions.notificationsEnabled ->
                        if (bn) {
                            "অনুমতি দেওয়া হয়েছে, কিন্তু Guardian-এর নোটিফিকেশন বন্ধ। অ্যালার্ম দেখাতে নোটিফিকেশন চালু করুন।"
                        } else {
                            "Permission is granted, but Guardian notifications are off. Turn them on so the alarm can appear."
                        }
                    bn -> "অ্যালার্ম, সুরক্ষার অবস্থা ও গুরুত্বপূর্ণ সতর্কতা দেখায়।"
                    else -> "Shows the alarm, protection status and important alerts."
                },
                disclosure = if (bn) {
                    "Android 13 ও পরের সংস্করণে নোটিফিকেশনের জন্য আলাদা অনুমতি লাগে।"
                } else {
                    "Android 13 and later ask for a separate notification permission."
                },
                tier = GuardPermissionTier.REQUIRED,
                granted = permissions.notificationsEnabled,
                usesRuntimeDialog = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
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
                stickerRes = R.drawable.permission_location_services,
                title = if (bn) "লোকেশন সার্ভিস" else "Location services",
                why = if (bn) {
                    "লোকেশন পাঠাতে Android লোকেশন চালু থাকতে হবে।"
                } else {
                    "Android location must be on before Guard can attach a location."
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
                why = if (bn) {
                    "Guard অ্যালার্মের পরে স্ক্রিন লক রাখে। সশস্ত্র করার আগে PIN, প্যাটার্ন বা পাসওয়ার্ড দরকার।"
                } else {
                    "Keeps the screen locked after a Guard alarm. A PIN, pattern or password is required before arming."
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
                why = if (bn) {
                    "অ্যালার্মের সময় সর্বোচ্চ চেষ্টায় সুরক্ষা, এবং চ্যাট কীওয়ার্ডের ফলব্যাক।"
                } else {
                    "Best-effort protection during an alarm, and the fallback for chat keywords."
                },
                disclosure = if (bn) {
                    "Android accessibility দিয়ে পাওয়ার মেনু শনাক্ত করতে উইন্ডো পরিবর্তন ও দৃশ্যমান লেখা, " +
                        "এবং সমর্থিত নোটিফিকেশন ইভেন্ট পড়া হয়। OEM সীমাবদ্ধতায় ফোন বন্ধ করা সম্ভব হতে পারে।"
                } else {
                    "Uses Android accessibility to watch window changes and visible text for a detectable power menu, " +
                        "and to read supported notification events. OEM limits mean the phone can still be powered off."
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
                    why = if (bn) {
                        "অ্যাপ বন্ধ থাকলেও লোকেশন আপডেট পাঠায়।"
                    } else {
                        "Keeps sending location updates while the app is closed."
                    },
                    disclosure = if (bn) {
                        "Android 10+-এ App settings থেকে আলাদাভাবে ‘সব সময়’ অনুমতি দিতে হয়। " +
                            "এটি না দিলে অ্যাপ বন্ধ থাকলে আপডেট থামতে পারে।"
                    } else {
                        "Android 10+ asks for “Allow all the time” separately in App settings. " +
                            "Without it, updates may pause when the app is closed."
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
                    why = if (bn) {
                        "Android 14 ও পরের সংস্করণে লক স্ক্রিনেও অ্যালার্ম দেখায়।"
                    } else {
                        "Shows the alarm over the lock screen on Android 14 and later."
                    },
                    disclosure = if (bn) {
                        "এটি বন্ধ থাকলে অ্যালার্ম শুরু হবে, তবে শুধু নোটিফিকেশন হিসেবে দেখা যেতে পারে।"
                    } else {
                        "If this is off, the alarm still starts but may appear only as a notification."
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
                why = if (bn) {
                    "যে Android সংস্করণে overlay দরকার, সেখানে অ্যালার্ম অন্য অ্যাপের ওপরে রাখে।"
                } else {
                    "Keeps the alarm above other apps on Android versions that use overlay access."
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
                why = if (bn) {
                    "স্ক্রিন বন্ধ থাকলেও সুরক্ষা সার্ভিস চালু রাখতে সাহায্য করে।"
                } else {
                    "Helps the protection service keep running while the screen is off."
                },
                disclosure = if (bn) {
                    "নির্ভরযোগ্যতা বাড়াতে পারে, তবে OEM পাওয়ার ম্যানেজমেন্ট ব্যাকগ্রাউন্ড কাজ বন্ধ করতে পারে।"
                } else {
                    "Can improve reliability, but OEM power management may still stop background work."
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
                why = if (bn) {
                    "চ্যাট নোটিফিকেশনে জরুরি কীওয়ার্ড ধরার পছন্দের উপায়।"
                } else {
                    "The preferred way to catch emergency keywords in chat notifications."
                },
                disclosure = if (bn) {
                    "WhatsApp, Telegram ও SMS অ্যাপসহ সমর্থিত মেসেজিং অ্যাপের নোটিফিকেশন লেখা পড়তে পারে। " +
                        "কীওয়ার্ড মেলাতে ব্যবহার হয় এবং ডায়াগনস্টিকসের জন্য ছোট ট্রিগার-প্রিভিউ রাখা হতে পারে।"
                } else {
                    "Can read notification text from supported messaging apps, including WhatsApp, Telegram and SMS apps. " +
                        "Guard uses it to match your keyword and may keep a short trigger preview for diagnostics."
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
                why = if (bn) {
                    "জরুরি অবস্থায় Guard মুছে ফেলা কঠিন করে।"
                } else {
                    "Makes removing Guard harder during an emergency."
                },
                disclosure = if (bn) {
                    "ঐচ্ছিক। ডিভাইস অ্যাডমিন আপনার ডেটা মুছতে পারে না এবং Settings থেকে বন্ধ করা যায়।"
                } else {
                    "Optional. Device admin cannot erase your data and can be turned off in Settings."
                },
                tier = GuardPermissionTier.OPTIONAL,
                granted = permissions.deviceAdmin,
                actionLabel = if (bn) "ডিভাইস অ্যাডমিন" else "Open device admin",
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
    val missingRequired = requiredSteps.filter { !it.granted }
    val tierSteps = steps.filter { it.tier == current.tier }
    val tierPosition = tierSteps.indexOfFirst { it === current }.coerceAtLeast(0) + 1
    val requiredProgress = if (requiredSteps.isEmpty()) 0f else {
        grantedRequired.toFloat() / requiredSteps.size.toFloat()
    }
    val stickerTint = when {
        current.granted -> SageGreenSoft
        current.tier == GuardPermissionTier.REQUIRED -> ButterYellowSoft
        current.tier == GuardPermissionTier.RECOMMENDED -> PowderBlueSoft
        else -> PastelPinkSoft
    }
    val statusText = when {
        current.granted -> if (bn) "প্রস্তুত" else "Ready"
        current.tier == GuardPermissionTier.REQUIRED -> if (bn) "প্রয়োজন" else "Needed"
        else -> if (bn) "সেট হয়নি" else "Not set"
    }
    val statusColor = when {
        current.granted -> SageGreen
        current.tier == GuardPermissionTier.REQUIRED -> WarmCoral
        else -> TextMuted
    }
    val statusBackground = when {
        current.granted -> SageGreenSoft
        current.tier == GuardPermissionTier.REQUIRED -> WarmCoralSoft
        else -> SoftCreamSurface
    }
    val stepMeta = if (current.tier == GuardPermissionTier.OPTIONAL) {
        tierLabel(bn, current.tier)
    } else if (bn) {
        "${tierLabel(bn, current.tier)} $tierPosition/${tierSteps.size}"
    } else {
        "${tierLabel(bn, current.tier)} $tierPosition OF ${tierSteps.size}"
    }

    LaunchedEffect(safeIndex) { deniedOnce = false }

    GuardianCard(containerColor = SoftCreamSurface) {
        Text(
            text = if (bn) "শুধু যা প্রয়োজন সেট করুন।" else "Set up only what you need.",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (bn) {
                "আবশ্যক অনুমতি Guard চালু করার জন্য দরকার। প্রস্তাবিত অনুমতি নির্ভরযোগ্যতা বাড়ায়। " +
                    "সবকিছু পরে Settings থেকে বদলানো যাবে।"
            } else {
                "Required access lets Guard arm. Recommended access improves reliability. " +
                    "Every choice can be changed later in Settings."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (bn) "আবশ্যক চেক" else "Required checks",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
            )
            Text(
                text = "$grantedRequired / ${requiredSteps.size}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (grantedRequired == requiredSteps.size) SageGreen else TextMuted,
            )
        }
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
                    Surface(
                        modifier = Modifier.size(92.dp),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stepMeta,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = current.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(7.dp))
                        StatusPill(
                            text = statusText,
                            color = statusColor,
                            backgroundColor = statusBackground,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = current.why,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                current.disclosure?.let { disclosure ->
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = SoftCreamSurface,
                        border = BorderStroke(1.dp, SoftOutline),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = disclosure,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                if (current.granted) {
                    Row(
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
                            text = if (bn) "Android থেকে নিশ্চিত" else "Confirmed by Android",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                    }
                    if (safeIndex < steps.lastIndex) {
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { index = (safeIndex + 1).coerceAtMost(steps.lastIndex) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SoftCharcoal,
                                contentColor = OnCharcoal,
                            ),
                        ) {
                            Text(
                                text = if (bn) "পরের চেক" else "Next check",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    } else {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (bn) "সব চেক দেখা শেষ" else "All checks reviewed",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextMuted,
                        )
                    }
                } else {
                    Button(
                        onClick = current.action,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SoftCharcoal,
                            contentColor = OnCharcoal,
                        ),
                    ) {
                        Text(current.actionLabel, style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (current.tier == GuardPermissionTier.REQUIRED) {
                            if (bn) {
                                "এটি অনুমতি না দিলে Guard সশস্ত্র করা যাবে না। বাকি অ্যাপ স্বাভাবিকভাবে চলবে।"
                            } else {
                                "Guard cannot be armed until this is allowed. The rest of the app still works."
                            }
                        } else {
                            if (bn) {
                                "এখন বাদ দিলেও পরে Settings থেকে চালু করতে পারবেন।"
                            } else {
                                "You can skip this for now and turn it on later in Settings."
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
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
                if (
                    !current.granted &&
                    deniedOnce &&
                    current.isSmsPermission &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM
                ) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = SoftCreamSurface,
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
                                        "App info → More (⋮) → Allow restricted settings খুলে Permissions → SMS দিন।"
                                } else {
                                    "Android 15+ blocks SMS for apps installed outside the Play Store. " +
                                        "Open App info, tap More (⋮) → Allow restricted settings, " +
                                        "then Permissions → SMS."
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
            if (!current.granted && !isLastStep(safeIndex, steps)) {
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
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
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
        if (!continueEnabled) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (missingRequired.isNotEmpty()) {
                    if (bn) {
                        "বাকি আছে: ${missingRequired.joinToString(" · ") { it.title }}"
                    } else {
                        "Still needed: ${missingRequired.joinToString(" · ") { it.title }}"
                    }
                } else {
                    if (bn) "উপরের আবশ্যক চেকগুলো শেষ করুন।" else "Finish the required checks above."
                },
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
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
