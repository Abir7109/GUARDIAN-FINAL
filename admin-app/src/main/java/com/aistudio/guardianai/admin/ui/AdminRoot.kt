package com.aistudio.guardianai.admin.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aistudio.guardianai.admin.ui.screens.AdminUnlockedApp
import com.aistudio.guardianai.admin.ui.screens.EnrollmentScreen
import com.aistudio.guardianai.admin.ui.screens.LoadingScreen
import com.aistudio.guardianai.admin.ui.screens.LockScreen
import com.aistudio.guardianai.admin.ui.screens.LoginScreen
import com.aistudio.guardianai.admin.ui.screens.MfaCodeScreen
import com.aistudio.guardianai.admin.ui.screens.MfaSetupScreen
import com.aistudio.guardianai.admin.ui.screens.RecoveryCodesScreen
import com.aistudio.guardianai.admin.ui.theme.WarmIvory

@Composable
fun AdminRoot(viewModel: AdminAppViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }

    LaunchedEffect(activity) {
        viewModel.biometricRequests.collect { request ->
            if (activity == null) {
                viewModel.onBiometricFailure(
                    request.id,
                    "Biometric prompt is not available on this screen.",
                )
            } else {
                BiometricPromptHelper.authenticate(
                    activity = activity,
                    request = request,
                    onSigned = { signed -> viewModel.onBiometricSigned(request.id, signed) },
                    onFailure = { message -> viewModel.onBiometricFailure(request.id, message) },
                )
            }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = WarmIvory,
    ) {
        when (val stage = state.stage) {
            AuthStage.Loading -> LoadingScreen()
            AuthStage.Login -> LoginScreen(
                state = state,
                onLogin = viewModel::login,
            )

            is AuthStage.MfaCode -> MfaCodeScreen(
                email = stage.email,
                mfaToken = stage.mfaToken,
                state = state,
                onVerifyTotp = { code -> viewModel.verifyTotp(stage.email, stage.mfaToken, code) },
                onVerifyRecovery = { code ->
                    viewModel.verifyRecoveryCode(stage.email, stage.mfaToken, code)
                },
                onBack = viewModel::backToLogin,
            )

            is AuthStage.MfaSetup -> MfaSetupScreen(
                email = stage.email,
                mfaToken = stage.mfaToken,
                info = stage.info,
                state = state,
                onVerifyTotp = { code -> viewModel.verifyTotp(stage.email, stage.mfaToken, code) },
                onBack = viewModel::backToLogin,
            )

            is AuthStage.RecoveryCodes -> RecoveryCodesScreen(
                email = stage.email,
                codes = stage.codes,
                state = state,
                onContinue = viewModel::continueAfterRecoveryCodes,
            )

            is AuthStage.Enrollment -> EnrollmentScreen(
                email = stage.email,
                state = state,
                onEnroll = viewModel::beginEnrollment,
                onSignOut = viewModel::signOut,
            )

            AuthStage.Locked -> {
                val session = state.session
                if (session != null) {
                    LockScreen(
                        session = session,
                        state = state,
                        onUnlock = viewModel::beginUnlock,
                        onSignOut = viewModel::signOut,
                    )
                } else {
                    LoadingScreen()
                }
            }

            AuthStage.Unlocked -> {
                val session = state.session
                if (session != null) {
                    AdminUnlockedApp(
                        state = state,
                        session = session,
                        viewModel = viewModel,
                    )
                } else {
                    LoadingScreen()
                }
            }
        }
    }
}
