package com.example.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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
import kotlin.math.sin

private val Midnight = Color(0xFF111A1C)
private val DeepForest = Color(0xFF162522)
private val CelebrationGold = Color(0xFFF4DF72)
private val SoftGold = Color(0xFFE8CB8A)
private val CelebrationIvory = Color(0xFFFFFBF2)
private val CelebrationPink = Color(0xFFEFB9D8)
private val CelebrationSage = Color(0xFFA9B77D)
private val CelebrationBlue = Color(0xFFAFC5E8)

private val newYearBlessings = listOf(
    "May 2027 bring you calm mornings, safe journeys, and people who keep you smiling.",
    "A quiet wish for a loud year: may every door you open be safe, and every person you love be near.",
    "May your alarms stay silent, your Guard stay ready, and your worries stay small in 2027.",
    "নতুন বছর হোক নিরাপদ, শান্তিময় ও ভালোবাসায় ভরা। শুভ নববর্ষ ২০২৭!",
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
    var opened by rememberSaveable { mutableStateOf(initiallyOpened) }
    var blessingIndex by rememberSaveable { mutableIntStateOf(0) }
    val boxScale by animateFloatAsState(
        targetValue = if (opened) 0.94f else 1f,
        animationSpec = spring(),
        label = "giftBoxScale",
    )

    BackHandler { onDismiss() }

    Box(
        modifier = modifier
            .background(
                Brush.verticalGradient(
                    listOf(Midnight, DeepForest, Color(0xFF1D1913)),
                ),
            ),
    ) {
        CelebrationBackdrop(opened = opened)

        IconButton(
            onClick = onDismiss,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 6.dp, end = 8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Close New Year gift",
                tint = CelebrationIvory.copy(alpha = 0.82f),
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
            Spacer(Modifier.height(if (opened) 64.dp else 108.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = CelebrationGold,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "GUARDIAN AI  •  NEW YEAR 2027",
                    color = SoftGold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.8.sp,
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = CelebrationGold,
                    modifier = Modifier.size(14.dp),
                )
            }

            Spacer(Modifier.height(if (opened) 20.dp else 42.dp))

            if (!opened) {
                ClosedGift(
                    scale = boxScale,
                    onOpen = { opened = true },
                )
                Spacer(Modifier.height(34.dp))
                Text(
                    text = "A little gift is waiting",
                    color = CelebrationIvory,
                    fontFamily = FontFamily.Serif,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 35.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "The clock just struck midnight. Tap the gift and unwrap a New Year surprise made just for you.",
                    color = CelebrationIvory.copy(alpha = 0.76f),
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(28.dp))
                Button(
                    onClick = { opened = true },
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
                        text = "Unwrap my gift",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                AnimatedVisibility(
                    visible = opened,
                    enter = fadeIn(tween(500)) + scaleIn(
                        initialScale = 0.9f,
                        animationSpec = tween(600, easing = FastOutSlowInEasing),
                    ),
                ) {
                    OpenedGiftContent(
                        blessing = newYearBlessings[blessingIndex],
                        onNextBlessing = {
                            blessingIndex = (blessingIndex + 1) % newYearBlessings.size
                        },
                        onShare = { shareNewYearWish(context, newYearBlessings[blessingIndex]) },
                        onDismiss = onDismiss,
                    )
                }
            }

            Spacer(Modifier.height(36.dp))
            Text(
                text = "Guardian AI  •  protecting every moment",
                color = CelebrationIvory.copy(alpha = 0.45f),
                fontSize = 11.sp,
                letterSpacing = 1.1.sp,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ClosedGift(
    scale: Float,
    onOpen: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "giftPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "giftPulseValue",
    )
    val glow by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "giftGlow",
    )

    Box(
        modifier = Modifier
            .size(210.dp)
            .graphicsLayer {
                scaleX = scale * pulse
                scaleY = scale * pulse
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(190.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            CelebrationGold.copy(alpha = glow * 0.36f),
                            CelebrationGold.copy(alpha = 0f),
                        ),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .size(138.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF3B3220), Color(0xFF1C2A27)),
                    ),
                )
                .border(1.5.dp, CelebrationGold.copy(alpha = 0.55f), CircleShape)
                .clickable(role = Role.Button, onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CardGiftcard,
                contentDescription = "Open New Year gift",
                tint = CelebrationGold,
                modifier = Modifier.size(70.dp),
            )
        }
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = CelebrationGold.copy(alpha = 0.9f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 24.dp, end = 26.dp)
                .size(20.dp),
        )
        Icon(
            imageVector = Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = CelebrationPink.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 26.dp, start = 22.dp)
                .size(15.dp),
        )
    }
}

@Composable
private fun OpenedGiftContent(
    blessing: String,
    onNextBlessing: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "Happy New Year 2027",
            color = CelebrationIvory,
            fontFamily = FontFamily.Serif,
            fontSize = 35.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 40.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "শুভ নববর্ষ ২০২৭",
            color = CelebrationGold,
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(26.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            CelebrationIvory.copy(alpha = 0.13f),
                            CelebrationGold.copy(alpha = 0.08f),
                        ),
                    ),
                )
                .border(
                    width = 1.dp,
                    color = CelebrationGold.copy(alpha = 0.36f),
                    shape = RoundedCornerShape(28.dp),
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = CelebrationGold,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "A note from your Guardian",
                    color = SoftGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Thank you for letting us watch over what matters most. May 2027 bring you peace of mind, brave new beginnings, and quiet confidence — with your Guard keeping watch.",
                color = CelebrationIvory.copy(alpha = 0.88f),
                fontSize = 14.5.sp,
                lineHeight = 22.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Midnight.copy(alpha = 0.55f))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = CelebrationPink,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "A WISH FOR YOU",
                        color = SoftGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = blessing,
                    color = CelebrationIvory,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onNextBlessing) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = CelebrationGold,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Tap for another wish",
                        color = CelebrationGold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Button(
            onClick = onDismiss,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(20.dp),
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

        Spacer(Modifier.height(8.dp))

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
private fun CelebrationBackdrop(opened: Boolean) {
    val transition = rememberInfiniteTransition(label = "celebrationBackdrop")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(7000, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "backdropProgress",
    )
    val palette = listOf(
        CelebrationGold,
        CelebrationPink,
        CelebrationSage,
        CelebrationIvory,
        CelebrationBlue,
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    CelebrationGold.copy(alpha = if (opened) 0.22f else 0.12f),
                    Color.Transparent,
                ),
                center = center,
                radius = size.minDimension * 0.7f,
            ),
            radius = size.minDimension * 0.7f,
            center = center,
        )

        val random = Random(2027)
        repeat(46) { index ->
            val x0 = random.nextFloat() * size.width
            val y0 = random.nextFloat() * size.height
            val speed = 0.45f + random.nextFloat() * 0.85f
            val radius = (1.6f + random.nextFloat() * 3.2f) * density
            val phase = random.nextFloat()
            val color = palette[index % palette.size]

            if (opened) {
                val travel = (progress * speed + phase) % 1f
                val y = travel * (size.height + 80f * density) - 40f * density
                val drift = sin((travel * 5f + phase * 6f) * 2f * PI.toFloat()) * 22f * density
                val x = (x0 + drift).coerceIn(0f, size.width)
                val alpha = if (travel < 0.82f) 0.9f else ((1f - travel) / 0.18f).coerceIn(0f, 1f) * 0.9f
                drawCircle(
                    color = color.copy(alpha = alpha),
                    radius = radius,
                    center = androidx.compose.ui.geometry.Offset(x, y),
                )
            } else {
                val twinkle = (sin((progress * 2f + phase) * 2f * PI.toFloat()) + 1f) / 2f
                drawCircle(
                    color = color.copy(alpha = 0.12f + 0.38f * twinkle),
                    radius = radius * 0.65f,
                    center = androidx.compose.ui.geometry.Offset(x0, y0),
                )
            }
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
