package com.aistudio.guardianai.admin.ui.screens

import android.graphics.Bitmap
import androidx.biometric.BiometricManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aistudio.guardianai.admin.BuildConfig
import com.aistudio.guardianai.admin.data.AdminSession
import com.aistudio.guardianai.admin.data.remote.MfaSetupResponse
import com.aistudio.guardianai.admin.ui.AdminUiState
import com.aistudio.guardianai.admin.ui.components.AdminTextField
import com.aistudio.guardianai.admin.ui.components.BrandMark
import com.aistudio.guardianai.admin.ui.components.ErrorBanner
import com.aistudio.guardianai.admin.ui.components.GuardianCard
import com.aistudio.guardianai.admin.ui.components.PrimaryActionButton
import com.aistudio.guardianai.admin.ui.components.ScreenTitle
import com.aistudio.guardianai.admin.ui.components.SecondaryActionButton
import com.aistudio.guardianai.admin.ui.components.SectionLabel
import com.aistudio.guardianai.admin.ui.theme.CreamFieldSurface
import com.aistudio.guardianai.admin.ui.theme.SageGreenSoft
import com.aistudio.guardianai.admin.ui.theme.SoftCharcoal
import com.aistudio.guardianai.admin.ui.theme.SoftCreamSurface
import com.aistudio.guardianai.admin.ui.theme.SoftOutline
import com.aistudio.guardianai.admin.ui.theme.TextPrimary
import com.aistudio.guardianai.admin.ui.theme.TextSecondary
import com.aistudio.guardianai.admin.ui.theme.WarmCoralSoft
import com.aistudio.guardianai.admin.ui.theme.WarmIvory
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

@Composable
fun LoadingScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BrandMark(size = 72.dp)
            Text(
                text = "Guardian Admin Control",
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary,
            )
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = SoftCharcoal,
                strokeWidth = 2.5.dp,
            )
        }
    }
}

@Composable
private fun AuthPage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        content = content,
    )
}

@Composable
fun LoginScreen(
    state: AdminUiState,
    onLogin: (email: String, password: String) -> Unit,
) {
    var email by rememberSaveable { mutableStateOf(BuildConfig.PREFILLED_ADMIN_EMAIL) }
    var password by remember { mutableStateOf(BuildConfig.PREFILLED_ADMIN_PASSWORD) }
    var passwordVisible by remember { mutableStateOf(false) }

    AuthPage {
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BrandMark(size = 68.dp)
            Text(
                text = "Guardian Admin Control",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Secure operations console for Guardian administrators.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
        }

        GuardianCard {
            SectionLabel("Admin sign in")
            Spacer(Modifier.height(14.dp))
            AdminTextField(
                value = email,
                onValueChange = { email = it },
                label = "Admin email",
                placeholder = "you@guardian.ai",
                leadingIcon = Icons.Rounded.Email,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
                enabled = !state.busy,
            )
            Spacer(Modifier.height(12.dp))
            AdminTextField(
                value = password,
                onValueChange = { password = it },
                label = "Password",
                leadingIcon = Icons.Rounded.Lock,
                isPassword = !passwordVisible,
                imeAction = ImeAction.Done,
                enabled = !state.busy,
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            imageVector = if (passwordVisible) {
                                Icons.Rounded.VisibilityOff
                            } else {
                                Icons.Rounded.Visibility
                            },
                            contentDescription = if (passwordVisible) {
                                "Hide password"
                            } else {
                                "Show password"
                            },
                            tint = TextSecondary,
                        )
                    }
                },
                onSubmit = { onLogin(email, password) },
            )
            if (!state.error.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                ErrorBanner(state.error)
            }
            Spacer(Modifier.height(16.dp))
            PrimaryActionButton(
                text = "Continue securely",
                onClick = { onLogin(email, password) },
                loading = state.busy,
                icon = Icons.Rounded.Lock,
            )
        }

        GuardianCard(
            containerColor = SageGreenSoft,
            borderColor = Color.Transparent,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Rounded.Fingerprint,
                    contentDescription = null,
                    tint = SoftCharcoal,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Protected admin access",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Password plus authenticator, then strong biometric enrollment on this device. No PIN fallback for secure actions.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
fun MfaCodeScreen(
    email: String,
    mfaToken: String,
    state: AdminUiState,
    onVerifyTotp: (String) -> Unit,
    onVerifyRecovery: (String) -> Unit,
    onBack: () -> Unit,
) {
    var useRecovery by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }

    AuthPage {
        ScreenTitle(
            title = "Two-step verification",
            subtitle = "Signed in as $email",
            onBack = onBack,
        )
        GuardianCard {
            SectionLabel(if (useRecovery) "Recovery code" else "Authenticator code")
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (useRecovery) {
                    "Enter one of your saved single-use recovery codes."
                } else {
                    "Enter the 6-digit code from your authenticator app."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(14.dp))
            AdminTextField(
                value = code,
                onValueChange = { newValue ->
                    code = if (useRecovery) {
                        newValue.take(64)
                    } else {
                        newValue.filter { it.isDigit() }.take(6)
                    }
                },
                label = if (useRecovery) "Recovery code" else "6-digit code",
                leadingIcon = Icons.Rounded.Key,
                keyboardType = if (useRecovery) KeyboardType.Text else KeyboardType.Number,
                imeAction = ImeAction.Done,
                enabled = !state.busy,
                onSubmit = {
                    if (useRecovery) onVerifyRecovery(code) else onVerifyTotp(code)
                },
            )
            if (!state.error.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                ErrorBanner(state.error)
            }
            Spacer(Modifier.height(16.dp))
            PrimaryActionButton(
                text = "Verify and continue",
                onClick = {
                    if (useRecovery) onVerifyRecovery(code) else onVerifyTotp(code)
                },
                loading = state.busy,
                icon = Icons.Rounded.Shield,
            )
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = {
                    useRecovery = !useRecovery
                    code = ""
                },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (useRecovery) {
                        "Use authenticator code instead"
                    } else {
                        "Use a recovery code"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = SoftCharcoal,
                )
            }
        }
        TextButton(
            onClick = onBack,
            enabled = !state.busy,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("Back to sign in", color = TextSecondary)
        }
    }
}

@Composable
fun MfaSetupScreen(
    email: String,
    mfaToken: String,
    info: MfaSetupResponse,
    state: AdminUiState,
    onVerifyTotp: (String) -> Unit,
    onBack: () -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val qrBitmap = remember(info.otpauthUri) { generateQrBitmap(info.otpauthUri, 512) }

    AuthPage {
        ScreenTitle(
            title = "Set up your authenticator",
            subtitle = "First-time MFA enrollment for $email",
            onBack = onBack,
        )
        GuardianCard {
            SectionLabel("Step 1 · Scan the QR code")
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White, RoundedCornerShape(20.dp))
                    .border(1.dp, SoftOutline, RoundedCornerShape(20.dp))
                    .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap,
                        contentDescription = "Authenticator enrollment QR code",
                        modifier = Modifier.size(210.dp),
                    )
                } else {
                    Text(
                        text = "QR code unavailable. Use the manual setup key below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            SectionLabel("Manual setup key")
            Spacer(Modifier.height(8.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = CreamFieldSurface,
                border = androidx.compose.foundation.BorderStroke(1.dp, SoftOutline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                        Text(
                            text = info.secret,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                letterSpacing = 0.6.sp,
                            ),
                            color = TextPrimary,
                        )
                    }
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(info.secret))
                            copied = true
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (copied) "Copied" else "Copy")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "${info.issuer} · ${info.account} · ${info.digits} digits · ${info.period}s · ${info.algorithm}",
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
            )
        }

        GuardianCard {
            SectionLabel("Step 2 · Verify a code")
            Spacer(Modifier.height(10.dp))
            Text(
                text = info.message.ifBlank {
                    "Add this secret to an authenticator app, then verify a 6-digit code."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(14.dp))
            AdminTextField(
                value = code,
                onValueChange = { newValue ->
                    code = newValue.filter { it.isDigit() }.take(6)
                },
                label = "6-digit code",
                leadingIcon = Icons.Rounded.Key,
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
                enabled = !state.busy,
                onSubmit = { onVerifyTotp(code) },
            )
            if (!state.error.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                ErrorBanner(state.error)
            }
            Spacer(Modifier.height(16.dp))
            PrimaryActionButton(
                text = "Verify and finish setup",
                onClick = { onVerifyTotp(code) },
                loading = state.busy,
                icon = Icons.Rounded.Shield,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Recovery codes will be shown once after verification.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
            )
        }
        TextButton(
            onClick = onBack,
            enabled = !state.busy,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text("Back to sign in", color = TextSecondary)
        }
    }
}

@Composable
fun RecoveryCodesScreen(
    email: String,
    codes: List<String>,
    state: AdminUiState,
    onContinue: () -> Unit,
) {
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    AuthPage {
        ScreenTitle(
            title = "Save your recovery codes",
            subtitle = "Authenticator recovery for $email",
        )
        GuardianCard(containerColor = WarmCoralSoft, borderColor = Color.Transparent) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Rounded.Key,
                    contentDescription = null,
                    tint = SoftCharcoal,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "These single-use codes are shown only once. Store them somewhere safe. Each code can get you back in if you lose your authenticator.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
            }
        }
        GuardianCard {
            SectionLabel("Recovery codes")
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                codes.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { code ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .border(1.dp, SoftOutline, RoundedCornerShape(14.dp)),
                                shape = RoundedCornerShape(14.dp),
                                color = CreamFieldSurface,
                            ) {
                                Text(
                                    text = code,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = TextPrimary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            SecondaryActionButton(
                text = if (copied) "Copied to clipboard" else "Copy all codes",
                onClick = {
                    clipboard.setText(AnnotatedString(codes.joinToString("\n")))
                    copied = true
                },
                icon = Icons.Rounded.ContentCopy,
            )
        }
        ErrorBanner(state.error)
        PrimaryActionButton(
            text = "I have saved these codes",
            onClick = onContinue,
            loading = state.busy,
            icon = Icons.Rounded.Shield,
        )
    }
}

@Composable
fun EnrollmentScreen(
    email: String,
    state: AdminUiState,
    onEnroll: () -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    var biometricStatus by remember {
        mutableIntStateOf(
            BiometricManager.from(context)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG),
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                biometricStatus = BiometricManager.from(context)
                    .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val biometricReady = biometricStatus == BiometricManager.BIOMETRIC_SUCCESS

    AuthPage {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandMark(size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Guardian Admin Control",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = email,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            TextButton(onClick = onSignOut, enabled = !state.busy) {
                Icon(
                    imageVector = Icons.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text("Sign out")
            }
        }

        ScreenTitle(
            title = "Protect this admin device",
            subtitle = "Enroll a hardware-backed signing key before entering the console.",
        )

        GuardianCard {
            Row(verticalAlignment = Alignment.Top) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SoftCharcoal,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            tint = com.aistudio.guardianai.admin.ui.theme.ButterYellow,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Strong biometrics + device key",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Guardian Admin Control creates an EC P-256 key in Android Keystore. Your fingerprint or face approves the enrollment challenge and every sensitive action. There is no PIN fallback.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
            if (state.keySummary != null) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Key security: ${state.keySummary.securityLevelLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
            }
        }

        if (!biometricReady) {
            GuardianCard(containerColor = WarmCoralSoft, borderColor = Color.Transparent) {
                Text(
                    text = biometricRequirementMessage(biometricStatus),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Open system settings to enroll a fingerprint or strong face unlock, then return here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(10.dp))
                TextButton(
                    onClick = {
                        biometricStatus = BiometricManager.from(context)
                            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    },
                ) {
                    Text("Recheck biometrics", color = SoftCharcoal)
                }
            }
        }

        ErrorBanner(state.error)

        PrimaryActionButton(
            text = "Enroll secure device",
            onClick = onEnroll,
            enabled = biometricReady && !state.busy,
            loading = state.busy,
            icon = Icons.Rounded.Fingerprint,
        )

        GuardianCard(
            containerColor = SoftCreamSurface,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
            Text(
                text = "After enrollment, the app locks when reopened or left in the background for more than 2 minutes. A fresh biometric signature is required to unlock.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun LockScreen(
    session: AdminSession,
    state: AdminUiState,
    onUnlock: () -> Unit,
    onSignOut: () -> Unit,
) {
    var autoPrompted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!autoPrompted) {
            autoPrompted = true
            onUnlock()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .safeDrawingPadding()
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BrandMark(size = 72.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Guardian Admin Control",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Session locked",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }

            GuardianCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = CreamFieldSurface,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = SoftCharcoal,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            text = session.fullName.ifBlank { session.email },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "${session.email} · ${com.aistudio.guardianai.admin.ui.components.roleLabel(session.role)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Confirm your identity with the strong biometric enrolled on this device to resume your admin session.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }

            ErrorBanner(state.error)

            PrimaryActionButton(
                text = "Unlock with biometrics",
                onClick = onUnlock,
                loading = state.busy,
                icon = Icons.Rounded.Fingerprint,
            )
            SecondaryActionButton(
                text = "Sign out",
                onClick = onSignOut,
                enabled = !state.busy,
                icon = Icons.Rounded.Logout,
            )
            Text(
                text = "No PIN fallback. Sensitive actions always require fresh biometric confirmation.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun biometricRequirementMessage(status: Int): String = when (status) {
    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
        "No strong biometric is enrolled on this device."
    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
        "This device does not have strong biometric hardware."
    BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
        "Biometric hardware is temporarily unavailable."
    BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
        "A security update is required before biometrics can be used."
    else -> "Strong biometrics are not available yet."
}

private fun generateQrBitmap(content: String, sizePx: Int): ImageBitmap? {
    return runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            sizePx,
            sizePx,
            hints,
        )
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix.get(x, y)) {
                    android.graphics.Color.BLACK
                } else {
                    android.graphics.Color.WHITE
                }
            }
        }
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        bitmap.asImageBitmap()
    }.getOrNull()
}
