package com.example.ui.splash

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

/**
 * Guardian AI — Compose branded splash.
 *
 * COPY TO: app/src/main/java/com/example/ui/splash/GuardianSplash.kt
 *
 * WHEN TO USE THIS INSTEAD OF SplashBrandedView
 * ---------------------------------------------
 * Use this inside a NavHost destination ("splash" route) when you want the
 * loader to live in your Compose tree, e.g. while restoring the session and
 * deciding between onboarding / auth / home.
 *
 * Do NOT use it as the very first frame. The first frame must be the native
 * launch theme (Theme.GuardianAI.Splash). Compose cannot paint before the
 * Activity is created, so a Compose-only splash always flickers.
 *
 * The two-layer recipe that avoids every seam:
 *   1. Theme.GuardianAI.Splash paints @color/guardian_splash_canvas.   (frame 0)
 *   2. MainActivity setContent -> GuardianSplash() at the root, with the
 *      real app content behind it.
 *   3. When state.prefs is restored, alpha-animate GuardianSplash out.
 */
@Composable
fun GuardianSplash(
    modifier: Modifier = Modifier,
    tagline: String = "Mobile theft response",
    loadingLabel: String = "Preparing your protection",
    safetyNote: String = "A companion app — not the police or 999. " +
        "In immediate danger, call 999.",
    background: Color = Color(0xFFF7F3E9),
    ink: Color = Color(0xFF1F2421),
    inkMuted: Color = Color(0xFF6E7871),
) {
    Box(modifier = modifier.fillMaxSize().background(background)) {

        // 1) Backdrop — already carries the emblem in its upper third.
        Image(
            painter = painterResource(R.drawable.guardian_splash_backdrop),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // 2) Wordmark + loader, anchored to the lower area where the
        //    artwork is deliberately empty.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 32.dp, end = 32.dp, bottom = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Guardian AI",
                color = ink,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = tagline.uppercase(),
                color = inkMuted,
                fontSize = 11.sp,
                letterSpacing = 2.2.sp,
            )
            Spacer(Modifier.height(34.dp))

            // 3) Brand ring: slow spin + gentle breathe.
            val transition = rememberInfiniteTransition(label = "guardian-splash")
            val rotation by transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1150, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "spin",
            )
            val breathe by transition.animateFloat(
                initialValue = 0.94f,
                targetValue = 1.04f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1300),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "breathe",
            )
            Image(
                painter = painterResource(R.drawable.guardian_spinner),
                contentDescription = loadingLabel,
                modifier = Modifier
                    .size(34.dp)
                    .scale(breathe)
                    .rotate(rotation),
            )

            Spacer(Modifier.height(14.dp))
            Text(
                text = loadingLabel,
                color = inkMuted,
                fontSize = 11.sp,
                letterSpacing = 1.sp,
            )
        }

        // 4) Always-on safety note.
        Text(
            text = safetyNote,
            color = inkMuted.copy(alpha = 0.75f),
            fontSize = 10.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 40.dp, end = 40.dp, bottom = 28.dp),
        )
    }
}

/** Minimal variant for deeply nested previews / slow devices. */
@Composable
fun GuardianSplashStatic(modifier: Modifier = Modifier, background: Color = Color(0xFFF7F3E9)) {
    Box(modifier = modifier.fillMaxSize().background(background)) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.guardian_splash_mark),
                contentDescription = null,
                modifier = Modifier.size(96.dp),
            )
        }
    }
}
