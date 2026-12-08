package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.ButterYellow
import com.example.ui.theme.ButterYellowSoft
import com.example.ui.theme.CreamFieldSurface
import com.example.ui.theme.DottedStroke
import com.example.ui.theme.GuardianCard
import com.example.ui.theme.OnCharcoal
import com.example.ui.theme.OrganicWellnessBadge
import com.example.ui.theme.PastelPink
import com.example.ui.theme.PowderBlue
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.SoftCreamSurface
import com.example.ui.theme.SoftOutline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmIvory

private data class OnboardingPage(
    val imageRes: Int,
    val eyebrowEn: String,
    val eyebrowBn: String,
    val titleEn: String,
    val titleBn: String,
    val bodyEn: String,
    val bodyBn: String,
    val noteEn: String,
    val noteBn: String,
    val noteIcon: ImageVector,
    val imageDescriptionEn: String,
    val imageDescriptionBn: String,
)

@Composable
fun OnboardingScreen(
    language: String,
    onLanguageChange: (String) -> Unit,
    onFinishOnboarding: () -> Unit,
) {
    val bn = language == "bn"
    var page by remember { mutableIntStateOf(0) }

    val pages = remember {
        listOf(
            OnboardingPage(
                imageRes = R.drawable.onboarding_phone_loss,
                eyebrowEn = "WHEN YOUR PHONE IS LOST OR STOLEN",
                eyebrowBn = "ফোন হারালে বা চুরি হলে",
                titleEn = "A clear next step when your phone goes missing.",
                titleBn = "ফোন হারিয়ে গেলে পরের ধাপটি পরিষ্কার থাকুক।",
                bodyEn = "Guardian AI helps you secure your SIM and mobile-money accounts, record what happened, and prepare a police-report draft—in English or Bangla.",
                bodyBn = "Guardian AI আপনাকে সিম ও মোবাইল-মানি অ্যাকাউন্ট সুরক্ষিত করতে, ঘটনাটি লিখে রাখতে এবং পুলিশ রিপোর্টের খসড়া তৈরি করতে সাহায্য করে—বাংলা বা ইংরেজিতে।",
                noteEn = "A response companion, not the police or 999. It does not file a report automatically. If someone is in immediate danger, call 999.",
                noteBn = "এটি একটি সহায়ক অ্যাপ—পুলিশ বা ৯৯৯-এর বিকল্প নয়। এটি স্বয়ংক্রিয়ভাবে কোনো রিপোর্ট দাখিল করে না। কেউ তাৎক্ষণিক বিপদে থাকলে ৯৯৯-এ কল করুন।",
                noteIcon = Icons.Outlined.Shield,
                imageDescriptionEn = "Three moments: protecting accounts, recording the incident, and preparing a report draft.",
                imageDescriptionBn = "তিনটি ধাপ: অ্যাকাউন্ট সুরক্ষা, ঘটনা লিপিবদ্ধ করা এবং রিপোর্টের খসড়া তৈরি।",
            ),
            OnboardingPage(
                imageRes = R.drawable.onboarding_guard,
                eyebrowEn = "OPTIONAL ON-DEVICE PROTECTION",
                eyebrowBn = "ঐচ্ছিক অন-ডিভাইস সুরক্ষা",
                titleEn = "Set up Guard before you need it.",
                titleBn = "প্রয়োজনের আগেই Guard সেট আপ করুন।",
                bodyEn = "If you choose, arm Guard for on-device alerts such as a detected SIM change and an emergency alarm. You decide whether to enable it and grant its permissions. Availability can vary by Android version and device settings.",
                bodyBn = "আপনি চাইলে সিম পরিবর্তন শনাক্তকরণ ও জরুরি অ্যালার্মের মতো অন-ডিভাইস সতর্কতার জন্য Guard চালু করতে পারেন। এটি চালু করবেন কি না এবং অনুমতি দেবেন কি না, তা আপনার সিদ্ধান্ত। Android সংস্করণ ও ডিভাইস সেটিংস অনুযায়ী সুবিধা ভিন্ন হতে পারে।",
                noteEn = "Guard is optional and user-configured. You can turn it off anytime.",
                noteBn = "Guard সম্পূর্ণ ঐচ্ছিক এবং আপনার নিয়ন্ত্রণে। আপনি যেকোনো সময় এটি বন্ধ করতে পারেন।",
                noteIcon = Icons.Outlined.Lock,
                imageDescriptionEn = "A phone protected by an optional on-device Guard shield and a SIM-change alert.",
                imageDescriptionBn = "ঐচ্ছিক অন-ডিভাইস Guard সুরক্ষা ও সিম পরিবর্তনের সতর্কতাসহ একটি ফোন।",
            ),
            OnboardingPage(
                imageRes = R.drawable.onboarding_privacy,
                eyebrowEn = "PRIVATE, OFFLINE-READY, YOUR CHOICE",
                eyebrowBn = "গোপনীয়, অফলাইন-প্রস্তুত, আপনার সিদ্ধান্ত",
                titleEn = "Your information stays in your control.",
                titleBn = "আপনার তথ্য আপনার নিয়ন্ত্রণেই থাকে।",
                bodyEn = "Save incident details locally and continue with core steps offline. Sensitive values such as an IMEI are protected on the device. Location is used only through a location-sharing or incident-location choice you enable. Cloud sync and AI features need connectivity and applicable consent.",
                bodyBn = "ঘটনার বিবরণ ডিভাইসে সংরক্ষণ করুন এবং ইন্টারনেট ছাড়াই মূল ধাপগুলো চালিয়ে যান। IMEI-এর মতো সংবেদনশীল তথ্য ডিভাইসেই সুরক্ষিত থাকে। আপনি যে লোকেশন-শেয়ারিং বা ঘটনার-লোকেশন বিকল্প চালু করবেন, শুধুমাত্র তখনই লোকেশন ব্যবহার করা হয়। ক্লাউড সিঙ্ক ও AI সুবিধার জন্য ইন্টারনেট এবং আপনার সম্মতি প্রয়োজন।",
                noteEn = "Offline support covers core steps only. Cloud sync and AI need connectivity and consent.",
                noteBn = "অফলাইন সুবিধা শুধু মূল ধাপগুলোতে প্রযোজ্য। ক্লাউড সিঙ্ক ও AI-এর জন্য ইন্টারনেট ও সম্মতি প্রয়োজন।",
                noteIcon = Icons.Outlined.CloudOff,
                imageDescriptionEn = "A private phone with a document lock, cloud, and location markers.",
                imageDescriptionBn = "নথি-লক, ক্লাউড ও লোকেশন চিহ্নসহ একটি গোপনীয় ফোন।",
            ),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        modifier = Modifier.size(40.dp),
                        shape = CircleShape,
                        color = ButterYellow,
                        border = BorderStroke(1.dp, SoftOutline),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Shield, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(20.dp))
                        }
                    }
                    Text("Guardian AI", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !bn,
                        onClick = { onLanguageChange("en") },
                        label = { Text("EN") },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SoftCharcoal,
                            selectedLabelColor = OnCharcoal,
                            containerColor = SoftCreamSurface,
                            labelColor = TextSecondary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = !bn,
                            borderColor = SoftOutline,
                            selectedBorderColor = SoftCharcoal,
                        ),
                    )
                    FilterChip(
                        selected = bn,
                        onClick = { onLanguageChange("bn") },
                        label = { Text("বাংলা") },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SoftCharcoal,
                            selectedLabelColor = OnCharcoal,
                            containerColor = SoftCreamSurface,
                            labelColor = TextSecondary,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = bn,
                            borderColor = SoftOutline,
                            selectedBorderColor = SoftCharcoal,
                        ),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                AnimatedContent(targetState = page, label = "onboarding_slide") { idx ->
                    val item = pages[idx]
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.Start,
                    ) {
                        Text(
                            text = if (bn) item.eyebrowBn else item.eyebrowEn,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.3.sp,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (bn) item.titleBn else item.titleEn,
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(16.dp))
                        Image(
                            painter = painterResource(item.imageRes),
                            contentDescription = if (bn) item.imageDescriptionBn else item.imageDescriptionEn,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentScale = ContentScale.Fit,
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = if (bn) item.bodyBn else item.bodyEn,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary,
                        )
                        if (idx == 0) {
                            Spacer(Modifier.height(16.dp))
                            OnboardingActionStrip(bn = bn)
                        }
                        Spacer(Modifier.height(18.dp))
                        GuardianCard(dottedBorder = true, containerColor = SoftCreamSurface) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Surface(
                                    modifier = Modifier.size(36.dp),
                                    shape = CircleShape,
                                    color = ButterYellowSoft,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(item.noteIcon, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Text(
                                    text = if (bn) item.noteBn else item.noteEn,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary,
                                )
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(pages.size) { idx ->
                        Box(
                            modifier = Modifier
                                .height(7.dp)
                                .weight(if (idx == page) 2.2f else 1f)
                                .clip(RoundedCornerShape(50))
                                .background(if (idx == page) SoftCharcoal else DottedStroke),
                        )
                    }
                }
                Button(
                    onClick = {
                        if (page < pages.lastIndex) page++ else onFinishOnboarding()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .testTag("onboarding_next_button"),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftCharcoal, contentColor = OnCharcoal),
                ) {
                    Text(
                        text = when {
                            page < pages.lastIndex -> if (bn) "পরবর্তী" else "Continue"
                            else -> if (bn) "শুরু করুন" else "Get Started"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingActionStrip(bn: Boolean) {
    val actions = if (bn) {
        listOf(
            Icons.Outlined.Shield to "অ্যাকাউন্ট সুরক্ষা",
            Icons.Outlined.Description to "ঘটনা লিখুন",
            Icons.Outlined.Edit to "খসড়া তৈরি",
        )
    } else {
        listOf(
            Icons.Outlined.Shield to "Secure accounts",
            Icons.Outlined.Description to "Record incident",
            Icons.Outlined.Edit to "Prepare draft",
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        actions.forEach { (icon, label) ->
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = SoftCreamSurface,
                border = BorderStroke(1.dp, SoftOutline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(icon, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(15.dp))
                    Text(
                        text = label,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun AuthScreen(
    language: String,
    isBusy: Boolean,
    bannerMessage: String?,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String?, String) -> Unit,
    onOfflineWorkspace: (String) -> Unit,
) {
    val bn = language == "bn"
    var isRegisterMode by remember { mutableStateOf(false) }
    var showForgotMsg by remember { mutableStateOf(false) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SoftCharcoal,
        unfocusedBorderColor = SoftOutline,
        focusedContainerColor = SoftCreamSurface,
        unfocusedContainerColor = CreamFieldSurface,
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OrganicWellnessBadge(
                    icon = Icons.Outlined.Shield,
                    primaryBlobColor = ButterYellow,
                    secondaryBlobColor = PastelPink,
                    tertiaryCircleColor = PowderBlue,
                    size = 72.dp,
                )
                Column {
                    Text(
                        text = if (isRegisterMode) (if (bn) "অ্যাকাউন্ট তৈরি করুন" else "Create Account")
                        else (if (bn) "নিরাপদ সাইন ইন" else "Welcome Back"),
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = if (bn) "সার্ভার সিঙ্ক বা অফলাইন লোকাল মোড" else "Sync safely or start in Offline Local Mode",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            if (bannerMessage != null) {
                GuardianCard(containerColor = ButterYellowSoft) {
                    Text(text = bannerMessage, style = MaterialTheme.typography.bodyMedium, color = SoftCharcoal)
                }
            }

            if (isRegisterMode) {
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text(if (bn) "পূর্ণ নাম" else "Full Name", color = TextMuted) },
                    modifier = Modifier.fillMaxWidth().testTag("auth_name_input"),
                    shape = RoundedCornerShape(22.dp),
                    colors = fieldColors,
                    singleLine = true,
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(if (bn) "মোবাইল নম্বর (ঐচ্ছিক)" else "Phone (optional)", color = TextMuted) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = fieldColors,
                    singleLine = true,
                )
            }

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text(if (bn) "ইমেইল" else "Email Address", color = TextMuted) },
                modifier = Modifier.fillMaxWidth().testTag("auth_email_input"),
                shape = RoundedCornerShape(22.dp),
                colors = fieldColors,
                singleLine = true,
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(if (bn) "পাসওয়ার্ড" else "Password (min 8 chars)", color = TextMuted) },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("auth_password_input"),
                shape = RoundedCornerShape(22.dp),
                colors = fieldColors,
                singleLine = true,
            )

            if (showForgotMsg) {
                GuardianCard(dottedBorder = true) {
                    Text(
                        text = if (bn) "পাসওয়ার্ড রিসেট অনুরোধের জন্য আপনার ইমেইল দিন এবং আপনার অ্যাকাউন্ট প্রশাসকের সাথে যোগাযোগ করুন বা অফলাইন মোড ব্যবহার করুন।"
                        else "Password recovery requests are logged on your configured Guardian AI server. You can continue using Local Offline Mode anytime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }

            Button(
                onClick = {
                    if (isRegisterMode) {
                        onRegister(fullName.ifBlank { "Guardian User" }, email, password, phone.ifBlank { null }, language)
                    } else {
                        onLogin(email, password)
                    }
                },
                enabled = !isBusy && email.isNotBlank() && password.length >= 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("auth_submit_button"),
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SoftCharcoal,
                    contentColor = OnCharcoal,
                    disabledContainerColor = SoftCharcoal.copy(alpha = 0.12f),
                    disabledContentColor = SoftCharcoal,
                ),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = SoftCharcoal, strokeWidth = 2.dp)
                } else {
                    Text(
                        text = if (isRegisterMode) (if (bn) "নিবন্ধন করুন" else "Register") else (if (bn) "সাইন ইন" else "Sign In"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(onClick = { isRegisterMode = !isRegisterMode }) {
                    Text(
                        text = if (isRegisterMode) (if (bn) "ইতিমধ্যে অ্যাকাউন্ট আছে?" else "Have an account? Sign in")
                        else (if (bn) "নতুন অ্যাকাউন্ট খুলুন" else "Create new account"),
                        color = SoftCharcoal,
                    )
                }
                TextButton(onClick = { showForgotMsg = !showForgotMsg }) {
                    Text(if (bn) "পাসওয়ার্ড ভুলে গেছেন?" else "Forgot password?", color = TextSecondary)
                }
            }

            Spacer(Modifier.height(4.dp))
            OutlinedButton(
                onClick = { onOfflineWorkspace(fullName.ifBlank { "Guardian User" }) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .testTag("offline_workspace_button"),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.2.dp, SoftCharcoal.copy(alpha = 0.35f)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = ButterYellowSoft),
            ) {
                Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(18.dp))
                Text(
                    text = if (bn) "  অফলাইন লোকাল মোডে প্রবেশ করুন" else "  Continue in Offline-First Mode",
                    color = SoftCharcoal,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
