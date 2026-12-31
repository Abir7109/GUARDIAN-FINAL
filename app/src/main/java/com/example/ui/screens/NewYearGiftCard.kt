package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.guard.NewYearCelebration
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Midnight = Color(0xFF06141A)
private val DeepTeal = Color(0xFF0A2526)
private val WarmNight = Color(0xFF1A160F)
private val CelebrationGold = Color(0xFFF6DF8B)
private val SoftGold = Color(0xFFE9CC8C)
private val CelebrationIvory = Color(0xFFFFFBF2)
private val CelebrationPink = Color(0xFFF0B6D2)
private val CelebrationSage = Color(0xFFA9C28A)
private val CelebrationBlue = Color(0xFFAECBF0)
private val WarmAmber = Color(0xFFFFB765)

private val newYearBlessings = listOf(
    "May your mornings arrive softly, your journeys stay safe, and your favorite people stay close.",
    "May every door you open in 2027 lead somewhere warm, and every road home bring you safely back.",
    "May your alarms stay quiet, your Guard stay ready, and your heart stay light all year long.",
    "নতুন বছর হোক নিরাপদ, শান্তিময় ও ভালোবাসায় ভরা। শুভ নববর্ষ ২০২৭!",
    "Here's to a year of brave beginnings and peaceful endings — and to knowing you are protected.",
)

@Composable
fun NewYearCelebrationHost() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var visible by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            if (dismissed || NewYearCelebration.isDismissed(context)) break
            val now = System.currentTimeMillis()
            if (NewYearCelebration.isCelebrationWindow(now)) {
                visible = true
                break
            }
            val target = NewYearCelebration.targetMillis()
            if (now >= NewYearCelebration.windowEndMillis()) break
            if (now < target) {
                kotlinx.coroutines.delay((target - now).coerceIn(250L, 30_000L))
            } else {
                break
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val dismissedNow = NewYearCelebration.isDismissed(context)
                if (dismissedNow) {
                    visible = false
                    dismissed = true
                } else if (!visible && NewYearCelebration.isCelebrationWindow()) {
                    visible = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (visible && !dismissed) {
        Dialog(
            onDismissRequest = {
                NewYearCelebration.markDismissed(context)
                dismissed = true
                visible = false
            },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            Box(Modifier.fillMaxSize()) {
                NewYearGiftCard(
                    modifier = Modifier.fillMaxSize(),
                    onDismiss = {
                        NewYearCelebration.markDismissed(context)
                        dismissed = true
                        visible = false
                    },
                )
            }
        }
    }
}

@Composable
fun NewYearGiftCard(
    modifier: Modifier = Modifier,
    initiallyOpened: Boolean = false,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var opened by rememberSaveable { mutableStateOf(initiallyOpened) }
    var blessingIndex by rememberSaveable { mutableIntStateOf(0) }
    val flash = remember { Animatable(0f) }

    LaunchedEffect(opened) {
        if (opened) {
            flash.snapTo(0.95f)
            flash.animateTo(0f, animationSpec = tween(1500, easing = FastOutSlowInEasing))
        }
    }

    BackHandler { onDismiss() }

    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                listOf(Midnight, DeepTeal, WarmNight),
            ),
        ),
    ) {
        CelebrationBackdrop(opened = opened, flashAlpha = flash.value)

        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 8.dp, end = 10.dp)
                .size(42.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.07f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close New Year gift",
                tint = CelebrationIvory.copy(alpha = 0.82f),
                modifier = Modifier.size(19.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(if (opened) 58.dp else 96.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = CelebrationGold.copy(alpha = 0.9f),
                    modifier = Modifier.size(12.dp),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = if (opened) "A NEW YEAR BLESSING" else "GUARDIAN AI  •  NEW YEAR 2027",
                    color = SoftGold.copy(alpha = 0.92f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 2.1.sp,
                )
                Spacer(Modifier.width(9.dp))
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = CelebrationGold.copy(alpha = 0.9f),
                    modifier = Modifier.size(12.dp),
                )
            }

            Spacer(Modifier.height(if (opened) 22.dp else 44.dp))

            if (!opened) {
                ClosedGift(
                    onOpen = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        opened = true
                    },
                )
                Spacer(Modifier.height(36.dp))
                Text(
                    text = "A midnight gift for you",
                    color = CelebrationIvory,
                    fontFamily = FontFamily.Serif,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 38.sp,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        shadow = Shadow(
                            color = CelebrationGold.copy(alpha = 0.28f),
                            offset = Offset.Zero,
                            blurRadius = 26f,
                        ),
                    ),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "The first moments of 2027 are here. Tap the glowing gift and let a little warmth unfold.",
                    color = CelebrationIvory.copy(alpha = 0.74f),
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(30.dp))
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        opened = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CelebrationGold,
                        contentColor = Midnight,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CardGiftcard,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Unwrap the surprise",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                AnimatedVisibility(
                    visible = opened,
                    enter = fadeIn(tween(650)) + scaleIn(
                        initialScale = 0.9f,
                        animationSpec = tween(700, easing = FastOutSlowInEasing),
                    ),
                ) {
                    OpenedGiftContent(
                        blessingIndex = blessingIndex,
                        onNextBlessing = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            blessingIndex = (blessingIndex + 1) % newYearBlessings.size
                        },
                        onShare = { shareNewYearWish(context, newYearBlessings[blessingIndex]) },
                        onDismiss = onDismiss,
                    )
                }
            }

            Spacer(Modifier.height(34.dp))
            Text(
                text = "Made with care  •  Guardian AI",
                color = CelebrationIvory.copy(alpha = 0.4f),
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
            )
            Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable
private fun ClosedGift(onOpen: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "giftAmbience")
    val pulse by transition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "giftPulse",
    )
    val glow by transition.animateFloat(
        initialValue = 0.32f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "giftGlow",
    )
    val orbit by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "giftOrbit",
    )

    Box(
        modifier = Modifier
            .size(238.dp)
            .graphicsLayer {
                scaleX = pulse
                scaleY = pulse
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(232.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            CelebrationGold.copy(alpha = glow * 0.34f),
                            WarmAmber.copy(alpha = glow * 0.12f),
                            CelebrationGold.copy(alpha = 0f),
                        ),
                    ),
                ),
        )

        Box(
            modifier = Modifier
                .size(214.dp)
                .graphicsLayer { rotationZ = orbit },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(196.dp)
                    .border(
                        width = 1.dp,
                        brush = Brush.sweepGradient(
                            listOf(
                                CelebrationGold.copy(alpha = 0f),
                                CelebrationGold.copy(alpha = 0.5f),
                                CelebrationPink.copy(alpha = 0.32f),
                                CelebrationGold.copy(alpha = 0f),
                                CelebrationGold.copy(alpha = 0.42f),
                                CelebrationGold.copy(alpha = 0f),
                            ),
                        ),
                        shape = CircleShape,
                    ),
            )
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = CelebrationGold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(17.dp),
            )
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = CelebrationPink.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(12.dp),
            )
        }

        Box(
            modifier = Modifier
                .size(146.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF4B3D22), Color(0xFF1A2B27), Color(0xFF0C1B1D)),
                    ),
                )
                .border(1.4.dp, CelebrationGold.copy(alpha = 0.65f), CircleShape)
                .clickable(role = Role.Button, onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(108.dp)
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape),
            )
            Icon(
                imageVector = Icons.Rounded.CardGiftcard,
                contentDescription = "Open New Year gift",
                tint = CelebrationGold,
                modifier = Modifier.size(76.dp),
            )
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = CelebrationIvory.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 28.dp, end = 30.dp)
                    .size(18.dp),
            )
        }
    }
}

@Composable
private fun OpenedGiftContent(
    blessingIndex: Int,
    onNextBlessing: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "Happy New Year",
            color = CelebrationIvory,
            fontFamily = FontFamily.Serif,
            fontSize = 31.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 36.sp,
            textAlign = TextAlign.Center,
            style = TextStyle(
                shadow = Shadow(
                    color = CelebrationGold.copy(alpha = 0.35f),
                    offset = Offset.Zero,
                    blurRadius = 22f,
                ),
            ),
        )
        Text(
            text = "2027",
            color = CelebrationGold,
            fontFamily = FontFamily.Serif,
            fontSize = 68.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 76.sp,
            textAlign = TextAlign.Center,
            style = TextStyle(
                shadow = Shadow(
                    color = WarmAmber.copy(alpha = 0.55f),
                    offset = Offset.Zero,
                    blurRadius = 34f,
                ),
            ),
        )
        Text(
            text = "শুভ নববর্ষ ২০২৭",
            color = SoftGold,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "আলো হোক আপনার প্রতিটি নতুন দিন",
            color = CelebrationIvory.copy(alpha = 0.62f),
            fontSize = 12.5.sp,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(22.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, CelebrationGold.copy(alpha = 0.55f)),
                        ),
                    ),
            )
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = CelebrationGold,
                modifier = Modifier
                    .padding(horizontal = 10.dp)
                    .size(14.dp),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(CelebrationGold.copy(alpha = 0.55f), Color.Transparent),
                        ),
                    ),
            )
        }

        Spacer(Modifier.height(22.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            CelebrationIvory.copy(alpha = 0.13f),
                            CelebrationGold.copy(alpha = 0.07f),
                            CelebrationPink.copy(alpha = 0.06f),
                        ),
                    ),
                )
                .border(
                    width = 1.dp,
                    color = CelebrationGold.copy(alpha = 0.32f),
                    shape = RoundedCornerShape(30.dp),
                )
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = CelebrationGold,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "A NOTE FROM YOUR GUARDIAN",
                    color = SoftGold,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.5.sp,
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "May the year ahead be gentle with your heart, generous with your dreams, and bright with quiet, safe moments. Thank you for letting us watch over what matters most.",
                color = CelebrationIvory.copy(alpha = 0.9f),
                fontSize = 14.5.sp,
                lineHeight = 23.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "— with care, Guardian AI",
                color = SoftGold.copy(alpha = 0.8f),
                fontFamily = FontFamily.Serif,
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(20.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Midnight.copy(alpha = 0.56f))
                    .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = CelebrationPink,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "A WISH FOR YOU",
                        color = SoftGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Crossfade(
                    targetState = blessingIndex,
                    animationSpec = tween(550, easing = FastOutSlowInEasing),
                    label = "wishCrossfade",
                ) { index ->
                    Text(
                        text = newYearBlessings[index],
                        color = CelebrationIvory,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onNextBlessing) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = CelebrationGold,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Tap for another wish",
                        color = CelebrationGold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        Button(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = CelebrationGold,
                contentColor = Midnight,
            ),
            contentPadding = PaddingValues(horizontal = 20.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Step into 2027 safely",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        Spacer(Modifier.height(6.dp))

        TextButton(onClick = onShare) {
            Icon(
                imageVector = Icons.Rounded.Share,
                contentDescription = null,
                tint = CelebrationIvory.copy(alpha = 0.82f),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Share the New Year wish",
                color = CelebrationIvory.copy(alpha = 0.82f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun CelebrationBackdrop(opened: Boolean, flashAlpha: Float) {
    val transition = rememberInfiniteTransition(label = "celebrationAmbience")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(18000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ambientProgress",
    )
    val palette = listOf(
        CelebrationGold,
        CelebrationPink,
        CelebrationSage,
        CelebrationIvory,
        CelebrationBlue,
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val t = progress * 2f * PI.toFloat()
        val intensity = if (opened) 1f else 0.7f

        val auroraOne = Offset(
            x = size.width * (0.20f + 0.07f * sin(t)),
            y = size.height * (0.24f + 0.05f * cos(t)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF2C8C7A).copy(alpha = 0.26f * intensity), Color.Transparent),
                center = auroraOne,
                radius = size.width * 0.8f,
            ),
            radius = size.width * 0.8f,
            center = auroraOne,
        )

        val auroraTwo = Offset(
            x = size.width * (0.82f + 0.08f * cos(t + 1.4f)),
            y = size.height * (0.34f + 0.06f * sin(t + 0.8f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(WarmAmber.copy(alpha = 0.20f * intensity), Color.Transparent),
                center = auroraTwo,
                radius = size.width * 0.72f,
            ),
            radius = size.width * 0.72f,
            center = auroraTwo,
        )

        val auroraThree = Offset(
            x = size.width * (0.55f + 0.08f * sin(t + 3.2f)),
            y = size.height * (0.78f + 0.05f * cos(t + 2.1f)),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF7A4C86).copy(alpha = 0.18f * intensity), Color.Transparent),
                center = auroraThree,
                radius = size.width * 0.78f,
            ),
            radius = size.width * 0.78f,
            center = auroraThree,
        )

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, WarmAmber.copy(alpha = 0.10f), Color.Transparent),
                startY = size.height * 0.48f,
                endY = size.height,
            ),
            topLeft = Offset(0f, size.height * 0.48f),
            size = Size(size.width, size.height * 0.52f),
        )

        val starRandom = Random(2027)
        repeat(74) { index ->
            val x = starRandom.nextFloat() * size.width
            val y = starRandom.nextFloat() * size.height
            val phase = starRandom.nextFloat() * 6.28f
            val radius = (0.8f + starRandom.nextFloat() * 1.8f) * density
            val twinkle = (sin(t * 2.2f + phase) + 1f) / 2f
            val color = if (index % 6 == 0) CelebrationGold else CelebrationIvory
            drawCircle(
                color = color.copy(alpha = 0.14f + 0.62f * twinkle * intensity),
                radius = radius,
                center = Offset(x, y),
            )
        }

        val lanternRandom = Random(2028)
        repeat(22) { index ->
            val baseX = lanternRandom.nextFloat() * size.width
            val phase = lanternRandom.nextFloat()
            val speed = 0.45f + lanternRandom.nextFloat() * 0.5f
            val travel = (progress * speed + phase) % 1f
            val fade = sin(travel * PI.toFloat()).coerceIn(0f, 1f)
            val y = size.height * (1.08f - travel * 1.16f)
            val x = (baseX + sin((travel * 3.4f + phase * 2f) * 2f * PI.toFloat()) * 24.dp.toPx())
                .coerceIn(0f, size.width)
            val warmColor = when (index % 3) {
                0 -> WarmAmber
                1 -> CelebrationGold
                else -> CelebrationPink
            }
            val lanternAlpha = fade * intensity
            drawCircle(
                color = warmColor.copy(alpha = 0.09f * lanternAlpha),
                radius = 22.dp.toPx(),
                center = Offset(x, y),
            )
            drawCircle(
                color = warmColor.copy(alpha = 0.18f * lanternAlpha),
                radius = 11.dp.toPx(),
                center = Offset(x, y),
            )
            drawCircle(
                color = CelebrationIvory.copy(alpha = 0.9f * lanternAlpha),
                radius = 2.4.dp.toPx(),
                center = Offset(x, y),
            )
        }

        if (opened) {
            val confettiRandom = Random(2030)
            repeat(42) { index ->
                val x0 = confettiRandom.nextFloat() * size.width
                val phase = confettiRandom.nextFloat()
                val speed = 0.55f + confettiRandom.nextFloat() * 0.8f
                val travel = (progress * speed + phase) % 1f
                val y = travel * (size.height + 80.dp.toPx()) - 40.dp.toPx()
                val drift = sin((travel * 5f + phase * 6f) * 2f * PI.toFloat()) * 26.dp.toPx()
                val x = (x0 + drift).coerceIn(0f, size.width)
                val edgeFade = when {
                    travel < 0.10f -> travel / 0.10f
                    travel > 0.86f -> (1f - travel) / 0.14f
                    else -> 1f
                }.coerceIn(0f, 1f)
                val pieceWidth = (5f + confettiRandom.nextFloat() * 5f) * density
                val pieceHeight = pieceWidth * (0.42f + confettiRandom.nextFloat() * 0.34f)
                val angle = -28f + confettiRandom.nextFloat() * 56f
                val color = palette[index % palette.size]
                rotate(
                    degrees = angle,
                    pivot = Offset(x, y),
                ) {
                    drawRoundRect(
                        color = color.copy(alpha = 0.85f * edgeFade),
                        topLeft = Offset(x - pieceWidth / 2f, y - pieceHeight / 2f),
                        size = Size(pieceWidth, pieceHeight),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(pieceHeight / 2f),
                    )
                }
            }
        }

        if (flashAlpha > 0.01f) {
            val flashCenter = Offset(size.width / 2f, size.height * 0.42f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        CelebrationIvory.copy(alpha = flashAlpha * 0.48f),
                        CelebrationGold.copy(alpha = flashAlpha * 0.24f),
                        Color.Transparent,
                    ),
                    center = flashCenter,
                    radius = size.minDimension * 0.86f,
                ),
                radius = size.minDimension * 0.86f,
                center = flashCenter,
            )
        }
    }
}

private fun shareNewYearWish(context: Context, blessing: String) {
    val message = "Happy New Year 2027! $blessing — with Guardian AI keeping watch."
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Happy New Year 2027")
        putExtra(Intent.EXTRA_TEXT, message)
    }
    val chooser = Intent.createChooser(send, "Share New Year wish").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}
