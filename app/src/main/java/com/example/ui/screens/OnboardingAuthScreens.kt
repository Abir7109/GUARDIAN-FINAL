package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import com.example.ui.theme.WarmCoral
import com.example.ui.theme.WarmCoralSoft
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

private val AuthPhoneRegex = Regex("^[+0-9()\\-\\s]{6,32}$")

internal fun isValidAuthEmail(raw: String): Boolean {
    val value = raw.trim()
    if (value.length !in 5..254 || value.any { it.isWhitespace() }) return false
    val at = value.indexOf('@')
    if (at <= 0 || at != value.lastIndexOf('@') || at == value.lastIndex) return false
    val local = value.substring(0, at)
    val domain = value.substring(at + 1)
    if (local.length > 64 || local.startsWith(".") || local.endsWith(".") || local.contains("..")) return false
    if (domain.length > 253) return false
    val labels = domain.split(".")
    if (labels.size < 2) return false
    if (labels.any { it.isEmpty() || it.length > 63 || it.startsWith("-") || it.endsWith("-") }) return false
    if (labels.any { label -> label.any { !it.isLetterOrDigit() && it != '-' } }) return false
    val tld = labels.last()
    return tld.length >= 2 && tld.all { it.isLetter() }
}

internal fun isValidAuthPhone(raw: String): Boolean {
    val value = raw.trim()
    if (value.isEmpty()) return true
    return AuthPhoneRegex.matches(value) && value.count { it.isDigit() } >= 6
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    leadingIcon: ImageVector,
    modifier: Modifier = Modifier,
    errorText: String? = null,
    helperText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = SoftCharcoal,
        unfocusedBorderColor = SoftOutline,
        disabledBorderColor = SoftOutline,
        errorBorderColor = WarmCoral,
        focusedContainerColor = SoftCreamSurface,
        unfocusedContainerColor = CreamFieldSurface,
        disabledContainerColor = CreamFieldSurface.copy(alpha = 0.6f),
        errorContainerColor = WarmCoralSoft.copy(alpha = 0.45f),
        focusedTextColor = TextPrimary,
        unfocusedTextColor = TextPrimary,
        disabledTextColor = TextSecondary,
        errorTextColor = TextPrimary,
        cursorColor = SoftCharcoal,
        errorCursorColor = WarmCoral,
        focusedLabelColor = SoftCharcoal,
        unfocusedLabelColor = TextMuted,
        disabledLabelColor = TextMuted,
        errorLabelColor = WarmCoral,
        focusedLeadingIconColor = SoftCharcoal,
        unfocusedLeadingIconColor = TextMuted,
        disabledLeadingIconColor = TextMuted,
        errorLeadingIconColor = WarmCoral,
        focusedTrailingIconColor = SoftCharcoal,
        unfocusedTrailingIconColor = TextMuted,
        disabledTrailingIconColor = TextMuted,
        errorTrailingIconColor = WarmCoral,
    )
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = trailingIcon,
        supportingText = when {
            errorText != null -> {
                { Text(text = errorText, style = MaterialTheme.typography.bodySmall, color = WarmCoral) }
            }
            helperText != null -> {
                { Text(text = helperText, style = MaterialTheme.typography.bodySmall, color = TextMuted) }
            }
            else -> null
        },
        isError = errorText != null,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = true,
        shape = RoundedCornerShape(20.dp),
        colors = colors,
    )
}

@Composable
private fun AuthMessageBanner(
    message: String,
    dismissLabel: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_message_banner"),
        shape = RoundedCornerShape(22.dp),
        color = WarmCoralSoft,
        border = BorderStroke(1.dp, WarmCoral.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = WarmCoral,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(32.dp)
                    .testTag("auth_message_dismiss"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = dismissLabel,
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun AuthMigrationNotice(bn: Boolean) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_migration_notice"),
        shape = RoundedCornerShape(22.dp),
        color = ButterYellowSoft,
        border = BorderStroke(1.dp, ButterYellow.copy(alpha = 0.85f)),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = SoftCharcoal,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (bn) "ডেটাবেস মাইগ্রেট হয়েছে" else "Database migrated",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                )
                Text(
                    text = if (bn) {
                        "নিরাপত্তার স্বার্থে পুরোনো সেশন বাতিল করা হয়েছে। আবার সাইন ইন করুন, অথবা পুরোনো অ্যাকাউন্ট না থাকলে নতুন অ্যাকাউন্ট তৈরি করুন।"
                    } else {
                        "Old sessions were cleared for security after the database move. Sign in again, or create a new account if your old account is not available."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun AuthModeTab(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) SoftCharcoal else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) OnCharcoal else TextSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AuthLegalLink(
    text: String,
    testTag: String,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 2.dp, vertical = 5.dp),
        style = MaterialTheme.typography.labelMedium,
        color = SoftCharcoal,
        textDecoration = TextDecoration.Underline,
    )
}

@Composable
fun AuthScreen(
    language: String,
    isBusy: Boolean,
    bannerMessage: String?,
    onLanguageChange: (String) -> Unit,
    onClearBanner: () -> Unit,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String?, String) -> Unit,
    onOfflineWorkspace: (String) -> Unit,
    migrationReloginRequired: Boolean = false,
) {
    val bn = language == "bn"
    fun t(en: String, bnText: String): String = if (bn) bnText else en

    var isRegisterMode by rememberSaveable { mutableStateOf(false) }
    var fullName by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var confirmVisible by rememberSaveable { mutableStateOf(false) }
    var acceptedLegal by rememberSaveable { mutableStateOf(false) }
    var nameError by rememberSaveable { mutableStateOf(false) }
    var phoneError by rememberSaveable { mutableStateOf(false) }
    var emailError by rememberSaveable { mutableStateOf(false) }
    var passwordErrorCode by rememberSaveable { mutableIntStateOf(0) }
    var confirmError by rememberSaveable { mutableStateOf(false) }
    var legalError by rememberSaveable { mutableStateOf(false) }
    var showForgotDialog by rememberSaveable { mutableStateOf(false) }
    var showOfflineConfirm by rememberSaveable { mutableStateOf(false) }
    var openLegalDocument by remember { mutableStateOf<LegalDocumentType?>(null) }

    val focusManager = LocalFocusManager.current
    val passwordFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }

    fun clearFieldFeedback() {
        nameError = false
        phoneError = false
        emailError = false
        passwordErrorCode = 0
        confirmError = false
        legalError = false
    }

    fun selectMode(register: Boolean) {
        if (isRegisterMode == register || isBusy) return
        isRegisterMode = register
        confirmPassword = ""
        confirmVisible = false
        clearFieldFeedback()
        focusManager.clearFocus()
        onClearBanner()
    }

    fun submit() {
        val cleanName = fullName.trim()
        val cleanPhone = phone.trim()
        val cleanEmail = email.trim()
        val nameInvalid = isRegisterMode && cleanName.length < 2
        val phoneInvalid = isRegisterMode && !isValidAuthPhone(cleanPhone)
        val emailInvalid = !isValidAuthEmail(cleanEmail)
        val passwordInvalidCode = when {
            !isRegisterMode && password.isBlank() -> 1
            isRegisterMode && password.length < 8 -> 2
            else -> 0
        }
        val confirmInvalid = isRegisterMode && passwordInvalidCode == 0 && confirmPassword != password

        nameError = nameInvalid
        phoneError = phoneInvalid
        emailError = emailInvalid
        passwordErrorCode = passwordInvalidCode
        confirmError = confirmInvalid
        legalError = !acceptedLegal

        if (nameInvalid || phoneInvalid || emailInvalid || passwordInvalidCode != 0 || confirmInvalid || legalError) {
            return
        }
        focusManager.clearFocus()
        if (isRegisterMode) {
            onRegister(cleanName, cleanEmail, password, cleanPhone.ifBlank { null }, language)
        } else {
            onLogin(cleanEmail, password)
        }
    }

    LaunchedEffect(Unit) {
        onClearBanner()
    }

    val passwordErrorText = when (passwordErrorCode) {
        1 -> t("Enter your password.", "আপনার পাসওয়ার্ড লিখুন।")
        2 -> t("Password must be at least 8 characters.", "পাসওয়ার্ড কমপক্ষে ৮ অক্ষরের হতে হবে।")
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .safeDrawingPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "GUARDIAN AI",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp,
                        color = TextMuted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("en" to "EN", "bn" to "বাংলা").forEach { (code, label) ->
                            val selected = language == code
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (!selected) onLanguageChange(code)
                                },
                                enabled = !isBusy,
                                label = { Text(label) },
                                modifier = Modifier.testTag(if (code == "en") "auth_lang_en" else "auth_lang_bn"),
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SoftCharcoal,
                                    selectedLabelColor = OnCharcoal,
                                    containerColor = SoftCreamSurface,
                                    labelColor = TextSecondary,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = !isBusy,
                                    selected = selected,
                                    borderColor = SoftOutline,
                                    selectedBorderColor = SoftCharcoal,
                                ),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OrganicWellnessBadge(
                        icon = Icons.Outlined.Shield,
                        primaryBlobColor = ButterYellow,
                        secondaryBlobColor = PastelPink,
                        tertiaryCircleColor = PowderBlue,
                        size = 68.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isRegisterMode) t("Create your account", "অ্যাকাউন্ট তৈরি করুন")
                            else t("Welcome back", "স্বাগতম"),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isRegisterMode) {
                                t(
                                    "One account keeps your incidents and devices synced.",
                                    "একটি অ্যাকাউন্টে আপনার ঘটনা ও ডিভাইস সিঙ্ক থাকবে।",
                                )
                            } else {
                                t(
                                    "Sign in to sync your reports and Guardian protection.",
                                    "রিপোর্ট ও গার্ডিয়ান সুরক্ষা সিঙ্ক করতে সাইন ইন করুন।",
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }

                if (migrationReloginRequired) {
                    AuthMigrationNotice(bn)
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(50),
                    color = CreamFieldSurface,
                    border = BorderStroke(1.dp, SoftOutline),
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        AuthModeTab(
                            text = t("Sign in", "সাইন ইন"),
                            selected = !isRegisterMode,
                            enabled = !isBusy,
                            testTag = "auth_mode_login",
                            modifier = Modifier.weight(1f),
                            onClick = { selectMode(false) },
                        )
                        AuthModeTab(
                            text = t("Create account", "নতুন অ্যাকাউন্ট"),
                            selected = isRegisterMode,
                            enabled = !isBusy,
                            testTag = "auth_mode_register",
                            modifier = Modifier.weight(1f),
                            onClick = { selectMode(true) },
                        )
                    }
                }

                bannerMessage?.takeIf { it.isNotBlank() }?.let { message ->
                    AuthMessageBanner(
                        message = message,
                        dismissLabel = t("Dismiss error", "ত্রুটি বার্তা বন্ধ করুন"),
                        onDismiss = onClearBanner,
                    )
                }

                GuardianCard(
                    containerColor = SoftCreamSurface,
                    modifier = Modifier.testTag("auth_card"),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (isRegisterMode) {
                            AuthField(
                                value = fullName,
                                onValueChange = {
                                    fullName = it
                                    if (nameError) nameError = false
                                    onClearBanner()
                                },
                                label = t("Full name", "পূর্ণ নাম"),
                                leadingIcon = Icons.Outlined.Person,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_name_input"),
                                errorText = if (nameError) {
                                    t(
                                        "Enter your full name (at least 2 characters).",
                                        "আপনার পূর্ণ নাম লিখুন (কমপক্ষে ২ অক্ষর)।",
                                    )
                                } else {
                                    null
                                },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Next,
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                                ),
                                enabled = !isBusy,
                            )
                            AuthField(
                                value = phone,
                                onValueChange = {
                                    phone = it
                                    if (phoneError) phoneError = false
                                    onClearBanner()
                                },
                                label = t("Phone (optional)", "মোবাইল (ঐচ্ছিক)"),
                                leadingIcon = Icons.Outlined.Phone,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_phone_input"),
                                errorText = if (phoneError) {
                                    t(
                                        "Enter a valid phone number or leave it blank.",
                                        "সঠিক মোবাইল নম্বর দিন অথবা ফাঁকা রাখুন।",
                                    )
                                } else {
                                    null
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Phone,
                                    imeAction = ImeAction.Next,
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Down) },
                                ),
                                enabled = !isBusy,
                            )
                        }

                        AuthField(
                            value = email,
                            onValueChange = {
                                email = it
                                if (emailError) emailError = false
                                onClearBanner()
                            },
                            label = t("Email address", "ইমেইল ঠিকানা"),
                            leadingIcon = Icons.Outlined.Email,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("auth_email_input"),
                            errorText = if (emailError) {
                                t("Enter a valid email address.", "সঠিক ইমেইল ঠিকানা লিখুন।")
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { passwordFocus.requestFocus() },
                            ),
                            enabled = !isBusy,
                        )

                        AuthField(
                            value = password,
                            onValueChange = {
                                password = it
                                if (passwordErrorCode != 0) passwordErrorCode = 0
                                if (confirmError) confirmError = false
                                onClearBanner()
                            },
                            label = t("Password", "পাসওয়ার্ড"),
                            leadingIcon = Icons.Outlined.Lock,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(passwordFocus)
                                .testTag("auth_password_input"),
                            errorText = passwordErrorText,
                            helperText = if (isRegisterMode && passwordErrorText == null) {
                                t("At least 8 characters", "কমপক্ষে ৮ অক্ষর")
                            } else {
                                null
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = if (isRegisterMode) ImeAction.Next else ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { confirmFocus.requestFocus() },
                                onDone = { submit() },
                            ),
                            visualTransformation = if (passwordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = { passwordVisible = !passwordVisible },
                                    modifier = Modifier.testTag("auth_password_visibility_toggle"),
                                ) {
                                    Icon(
                                        imageVector = if (passwordVisible) {
                                            Icons.Outlined.VisibilityOff
                                        } else {
                                            Icons.Outlined.Visibility
                                        },
                                        contentDescription = if (passwordVisible) {
                                            t("Hide password", "পাসওয়ার্ড লুকান")
                                        } else {
                                            t("Show password", "পাসওয়ার্ড দেখুন")
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            enabled = !isBusy,
                        )

                        if (isRegisterMode) {
                            AuthField(
                                value = confirmPassword,
                                onValueChange = {
                                    confirmPassword = it
                                    if (confirmError) confirmError = false
                                    onClearBanner()
                                },
                                label = t("Confirm password", "পাসওয়ার্ড নিশ্চিত করুন"),
                                leadingIcon = Icons.Outlined.Lock,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(confirmFocus)
                                    .testTag("auth_confirm_password_input"),
                                errorText = if (confirmError) {
                                    t("Passwords do not match.", "পাসওয়ার্ড দুটি মিলছে না।")
                                } else {
                                    null
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { submit() },
                                ),
                                visualTransformation = if (confirmVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { confirmVisible = !confirmVisible },
                                        modifier = Modifier.testTag("auth_confirm_visibility_toggle"),
                                    ) {
                                        Icon(
                                            imageVector = if (confirmVisible) {
                                                Icons.Outlined.VisibilityOff
                                            } else {
                                                Icons.Outlined.Visibility
                                            },
                                            contentDescription = if (confirmVisible) {
                                                t("Hide password", "পাসওয়ার্ড লুকান")
                                            } else {
                                                t("Show password", "পাসওয়ার্ড দেখুন")
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                                enabled = !isBusy,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Checkbox(
                                checked = acceptedLegal,
                                onCheckedChange = {
                                    acceptedLegal = it
                                    if (it) legalError = false
                                    onClearBanner()
                                },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .testTag("auth_legal_checkbox")
                                    .padding(top = 2.dp),
                                colors = CheckboxDefaults.colors(
                                    checkedColor = SoftCharcoal,
                                    checkmarkColor = OnCharcoal,
                                    uncheckedColor = if (legalError) WarmCoral else TextMuted,
                                    disabledCheckedColor = SoftCharcoal.copy(alpha = 0.45f),
                                    disabledUncheckedColor = TextMuted.copy(alpha = 0.5f),
                                ),
                            )
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 6.dp, top = 6.dp),
                            ) {
                                Text(
                                    text = t(
                                        "I agree to the Terms & Conditions and Privacy Policy.",
                                        "আমি শর্তাবলি ও গোপনীয়তা নীতিতে সম্মত।",
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (legalError) WarmCoral else TextSecondary,
                                )
                                AuthLegalLink(
                                    text = t("Terms & Conditions", "শর্তাবলি"),
                                    testTag = "auth_terms_link",
                                    onClick = { openLegalDocument = LegalDocumentType.TERMS },
                                )
                                AuthLegalLink(
                                    text = t("Privacy Policy", "গোপনীয়তা নীতি"),
                                    testTag = "auth_privacy_link",
                                    onClick = { openLegalDocument = LegalDocumentType.PRIVACY },
                                )
                                Text(
                                    text = if (legalError) {
                                        t(
                                            "Please accept the Terms & Conditions and Privacy Policy to continue.",
                                            "চালিয়ে যেতে শর্তাবলি ও গোপনীয়তা নীতিতে সম্মতি দিন।",
                                        )
                                    } else {
                                        t("Required to continue.", "চালিয়ে যেতে প্রয়োজন।")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (legalError) WarmCoral else TextMuted,
                                )
                            }
                        }

                        Button(
                            onClick = { submit() },
                            enabled = !isBusy,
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
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = SoftCharcoal,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = if (isRegisterMode) {
                                        t("Creating account…", "অ্যাকাউন্ট তৈরি হচ্ছে…")
                                    } else {
                                        t("Signing in…", "সাইন ইন হচ্ছে…")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            } else {
                                Icon(
                                    imageVector = if (isRegisterMode) Icons.Outlined.Person else Icons.Outlined.Shield,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isRegisterMode) {
                                        t("Create account", "অ্যাকাউন্ট তৈরি করুন")
                                    } else {
                                        t("Sign in", "সাইন ইন")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }

                        if (!isRegisterMode) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = {
                                        onClearBanner()
                                        showForgotDialog = true
                                    },
                                    modifier = Modifier.testTag("auth_forgot_password"),
                                ) {
                                    Text(
                                        text = t("Forgot password?", "পাসওয়ার্ড ভুলে গেছেন?"),
                                        color = TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }

                if (!migrationReloginRequired) {
                    OutlinedButton(
                        onClick = {
                            if (!acceptedLegal) {
                                legalError = true
                                return@OutlinedButton
                            }
                            focusManager.clearFocus()
                            showOfflineConfirm = true
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 54.dp)
                            .testTag("offline_workspace_button"),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.2.dp, SoftCharcoal.copy(alpha = 0.35f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ButterYellowSoft,
                            contentColor = SoftCharcoal,
                            disabledContainerColor = ButterYellowSoft.copy(alpha = 0.5f),
                            disabledContentColor = SoftCharcoal.copy(alpha = 0.6f),
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = SoftCharcoal,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = t(
                                "Continue in Offline-First Mode",
                                "অফলাইন-ফার্স্ট মোডে চালিয়ে যান",
                            ),
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.labelLarge,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Text(
                        text = t(
                            "Works without internet. Cloud sync and admin alerts stay paused until you sign in.",
                            "ইন্টারনেট ছাড়াই কাজ করে। সাইন ইন না করা পর্যন্ত ক্লাউড সিঙ্ক ও অ্যাডমিন অ্যালার্ট বন্ধ থাকবে।",
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }

        if (showForgotDialog) {
            AlertDialog(
                onDismissRequest = { showForgotDialog = false },
                modifier = Modifier.testTag("auth_forgot_dialog"),
                containerColor = SoftCreamSurface,
                title = { Text(text = t("Password help", "পাসওয়ার্ড সহায়তা"), color = TextPrimary) },
                text = {
                    Text(
                        text = t(
                            "Automatic password reset email is not enabled yet. Contact the Guardian administrator to reset your password, or use Offline-First Mode on this device. Never share your password with anyone.",
                            "স্বয়ংক্রিয় পাসওয়ার্ড রিসেট ইমেইল এখনো চালু হয়নি। পাসওয়ার্ড রিসেট করতে গার্ডিয়ান অ্যাডমিনিস্ট্রেটরের সাথে যোগাযোগ করুন, অথবা এই ডিভাইসে অফলাইন-ফার্স্ট মোড ব্যবহার করুন। পাসওয়ার্ড কারও সাথে শেয়ার করবেন না।",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { showForgotDialog = false },
                        modifier = Modifier.testTag("auth_forgot_dialog_close"),
                    ) {
                        Text(text = t("Got it", "বুঝেছি"), color = SoftCharcoal)
                    }
                },
            )
        }

        if (showOfflineConfirm) {
            AlertDialog(
                onDismissRequest = { showOfflineConfirm = false },
                modifier = Modifier.testTag("offline_confirm_dialog"),
                containerColor = SoftCreamSurface,
                title = {
                    Text(
                        text = t("Use offline mode?", "অফলাইন মোড ব্যবহার করবেন?"),
                        color = TextPrimary,
                    )
                },
                text = {
                    Text(
                        text = t(
                            "Your records stay on this phone only. Emergency SMS and dashboard sync need an online account. You can sign in later.",
                            "আপনার তথ্য শুধু এই ফোনে থাকবে। জরুরি এসএমএস ও ড্যাশবোর্ড সিঙ্কের জন্য অনলাইন অ্যাকাউন্ট প্রয়োজন। পরে সাইন ইন করতে পারবেন।",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showOfflineConfirm = false
                            onOfflineWorkspace(fullName.trim().ifBlank { "Guardian User" })
                        },
                        modifier = Modifier.testTag("offline_confirm_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SoftCharcoal,
                            contentColor = OnCharcoal,
                        ),
                    ) {
                        Text(text = t("Continue offline", "অফলাইনে চালিয়ে যান"))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showOfflineConfirm = false },
                        modifier = Modifier.testTag("offline_confirm_cancel"),
                    ) {
                        Text(text = t("Cancel", "বাতিল"), color = TextSecondary)
                    }
                },
            )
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
