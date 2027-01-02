package com.aistudio.guardianai.admin.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val GuardianAdminScheme = lightColorScheme(
    primary = SoftCharcoal,
    onPrimary = OnCharcoal,
    primaryContainer = ButterYellow,
    onPrimaryContainer = SoftCharcoal,
    secondary = SageGreen,
    onSecondary = SoftCharcoal,
    secondaryContainer = PowderBlueSoft,
    onSecondaryContainer = SoftCharcoal,
    tertiary = PastelPink,
    onTertiary = SoftCharcoal,
    background = WarmIvory,
    onBackground = TextPrimary,
    surface = SoftCreamSurface,
    onSurface = TextPrimary,
    surfaceVariant = CreamFieldSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = CreamFieldSurface,
    surfaceContainer = SoftCreamSurface,
    surfaceContainerHigh = SoftCreamSurface,
    outline = SoftOutline,
    outlineVariant = DottedStroke,
    error = WarmCoral,
    onError = OnCharcoal,
)

val AdminShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun GuardianAdminTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(view) {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = true
                controller.isAppearanceLightNavigationBars = true
            }
        }
    }
    MaterialTheme(
        colorScheme = GuardianAdminScheme,
        typography = AdminTypography,
        shapes = AdminShapes,
        content = content,
    )
}
