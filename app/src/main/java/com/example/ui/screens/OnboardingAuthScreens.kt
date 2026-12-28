package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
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
import com.example.ui.theme.PowderBlueSoft
import com.example.ui.theme.SageGreenSoft
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.SoftCreamSurface
import com.example.ui.theme.SoftOutline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmIvory

private data class OnboardingPage(
    val imageRes: Int,
    val imageTint: Color,
    val eyebrowEn: String,
    val eyebrowBn: String,
    val titleEn: String,
    val titleBn: String,
    val bodyEn: String,
    val bodyBn: String,
    val footnoteEn: String,
    val footnoteBn: String,
    val footnoteIcon: ImageVector,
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
                imageTint = ButterYellowSoft,
                eyebrowEn = "PHONE LOST OR STOLEN",
                eyebrowBn = "ফোন হারানো বা চুরি",
                titleEn = "Know your next step.",
                titleBn = "পরের ধাপটি জানুন।",
                bodyEn = "A calm, guided path through the first hours after your phone goes missing—in English or Bangla.",
                bodyBn = "ফোন হারালে প্রথম কয়েক ঘণ্টায় কী করবেন, তা শান্তভাবে ধাপে ধাপে জানুন—বাংলা বা ইংরেজিতে।",
                footnoteEn = "Not the police or 999. Call 999 if someone is in danger.",
                footnoteBn = "পুলিশ বা ৯৯৯ নয়। কেউ বিপদে থাকলে ৯৯৯-এ কল করুন।",
                footnoteIcon = Icons.Outlined.Shield,
                imageDescriptionEn = "Protect accounts, record the incident, and prepare a report draft.",
                imageDescriptionBn = "অ্যাকাউন্ট সুরক্ষা, ঘটনা লিপিবদ্ধ করা এবং রিপোর্টের খসড়া তৈরি।",
            ),
            OnboardingPage(
                imageRes = R.drawable.onboarding_guard,
                imageTint = PowderBlueSoft,
                eyebrowEn = "OPTIONAL PROTECTION",
                eyebrowBn = "ঐচ্ছিক সুরক্ষা",
                titleEn = "Add Guard when you're ready.",
                titleBn = "প্রস্তুত হলে Guard চালু করুন।",
                bodyEn = "Choose on-device SIM-change alerts and an emergency alarm. You control the permissions—and can turn it off anytime.",
                bodyBn = "সিম পরিবর্তনের সতর্কতা ও জরুরি অ্যালার্ম—আপনি চাইলে চালু করুন। অনুমতি আপনার নিয়ন্ত্রণে; যেকোনো সময় বন্ধও করতে পারেন।",
                footnoteEn = "Optional. Availability varies by device.",
                footnoteBn = "ঐচ্ছিক। ডিভাইস অনুযায়ী সুবিধা ভিন্ন হতে পারে।",
                footnoteIcon = Icons.Outlined.Lock,
                imageDescriptionEn = "Optional on-device Guard protection with a SIM-change alert.",
                imageDescriptionBn = "সিম পরিবর্তনের সতর্কতাসহ ঐচ্ছিক অন-ডিভাইস Guard সুরক্ষা।",
            ),
            OnboardingPage(
                imageRes = R.drawable.onboarding_privacy,
                imageTint = SageGreenSoft,
                eyebrowEn = "PRIVATE & OFFLINE-READY",
                eyebrowBn = "গোপনীয় ও অফলাইন-প্রস্তুত",
                titleEn = "Your data stays yours.",
                titleBn = "আপনার তথ্য আপনারই থাকে।",
                bodyEn = "Core steps work offline. Location is used only when you choose. Cloud sync and AI need internet and consent.",
                bodyBn = "মূল ধাপগুলো অফলাইনেও চলে। আপনি চাইলে তবেই লোকেশন ব্যবহার হয়। ক্লাউড সিঙ্ক ও AI-এর জন্য ইন্টারনেট ও সম্মতি দরকার।",
                footnoteEn = "AI report text is a draft for you to review.",
                footnoteBn = "AI-তৈরি রিপোর্ট শুধু খসড়া—আপনি যাচাই করে নেবেন।",
                footnoteIcon = Icons.Outlined.CloudOff,
                imageDescriptionEn = "A private phone with a lock, cloud, and location markers.",
                imageDescriptionBn = "লক, ক্লাউড ও লোকেশন চিহ্নসহ একটি গোপনীয় ফোন।",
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
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(28.dp),
                            color = item.imageTint,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(210.dp)
                                    .padding(10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(item.imageRes),
                                    contentDescription = if (bn) item.imageDescriptionBn else item.imageDescriptionEn,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = if (bn) item.eyebrowBn else item.eyebrowEn,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (bn) item.titleBn else item.titleEn,
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (bn) item.bodyBn else item.bodyEn,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary,
                        )
                        if (idx == 0) {
                            Spacer(Modifier.height(18.dp))
                            OnboardingStepRow(bn = bn)
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                item.footnoteIcon,
                                contentDescription = null,
                                tint = TextMuted,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = if (bn) item.footnoteBn else item.footnoteEn,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextMuted,
                            )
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
private fun OnboardingStepRow(bn: Boolean) {
    val steps = if (bn) {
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
        steps.forEach { (icon, label) ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = SoftCreamSurface,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = SoftCharcoal, modifier = Modifier.size(17.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                )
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
    var acceptedLegal by remember { mutableStateOf(false) }
    var openLegalDocument by remember { mutableStateOf<LegalDocumentType?>(null) }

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Checkbox(
                    checked = acceptedLegal,
                    onCheckedChange = { acceptedLegal = it },
                    modifier = Modifier
                        .testTag("auth_legal_checkbox")
                        .padding(top = 2.dp),
                    colors = CheckboxDefaults.colors(
                        checkedColor = SoftCharcoal,
                        checkmarkColor = OnCharcoal,
                        uncheckedColor = TextMuted,
                    ),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp, top = 8.dp),
                ) {
                    Text(
                        text = if (bn) "আমি শর্তাবলি ও গোপনীয়তা নীতি পড়েছি এবং সম্মত।"
                        else "I agree to the Terms & Conditions and Privacy Policy.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        TextButton(
                            onClick = { openLegalDocument = LegalDocumentType.TERMS },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                            modifier = Modifier
                                .heightIn(min = 28.dp)
                                .testTag("auth_terms_link"),
                            colors = ButtonDefaults.textButtonColors(contentColor = SoftCharcoal),
                        ) {
                            Text(
                                text = if (bn) "শর্তাবলি" else "Terms & Conditions",
                                style = MaterialTheme.typography.labelMedium,
                                textDecoration = TextDecoration.Underline,
                            )
                        }
                        Text("·", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        TextButton(
                            onClick = { openLegalDocument = LegalDocumentType.PRIVACY },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                            modifier = Modifier
                                .heightIn(min = 28.dp)
                                .testTag("auth_privacy_link"),
                            colors = ButtonDefaults.textButtonColors(contentColor = SoftCharcoal),
                        ) {
                            Text(
                                text = if (bn) "গোপনীয়তা নীতি" else "Privacy Policy",
                                style = MaterialTheme.typography.labelMedium,
                                textDecoration = TextDecoration.Underline,
                            )
                        }
                    }
                    Text(
                        text = if (bn) "এগিয়ে যেতে অবশ্যই টিক দিন।" else "Tick this box to continue.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }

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
                    if (acceptedLegal) {
                        if (isRegisterMode) {
                            onRegister(fullName.ifBlank { "Guardian User" }, email, password, phone.ifBlank { null }, language)
                        } else {
                            onLogin(email, password)
                        }
                    }
                },
                enabled = !isBusy && acceptedLegal && email.isNotBlank() &&
                    (if (isRegisterMode) password.length >= 8 else password.isNotBlank()),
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
                onClick = {
                    if (acceptedLegal) onOfflineWorkspace(fullName.ifBlank { "Guardian User" })
                },
                enabled = acceptedLegal && !isBusy,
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

        openLegalDocument?.let { type ->
            LegalDocumentDialog(
                type = type,
                bn = bn,
                onDismiss = { openLegalDocument = null },
            )
        }
    }
}

@Composable
private fun LegalDocumentDialog(
    type: LegalDocumentType,
    bn: Boolean,
    onDismiss: () -> Unit,
) {
    val document = remember(type, bn) { GuardianLegalDocuments.get(type, bn) }
    val uriHandler = LocalUriHandler.current

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("auth_legal_dialog"),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (type == LegalDocumentType.TERMS) Icons.Outlined.Gavel else Icons.Outlined.PrivacyTip,
                    contentDescription = null,
                    tint = SoftCharcoal,
                )
                Column {
                    Text(
                        text = document.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = document.effectiveDate,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = document.intro,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                document.sections.forEach { section ->
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = section.heading,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = section.body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(16.dp))
                TextButton(
                    onClick = { uriHandler.openUri(document.fullTextUrl) },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = SoftCharcoal),
                ) {
                    Text(
                        text = if (bn) "সম্পূর্ণ নথি অনলাইনে দেখুন" else "Open the full document online",
                        style = MaterialTheme.typography.labelMedium,
                        textDecoration = TextDecoration.Underline,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = SoftCharcoal),
            ) {
                Text(if (bn) "বন্ধ করুন" else "Close")
            }
        },
        containerColor = SoftCreamSurface,
        shape = RoundedCornerShape(28.dp),
    )
}
