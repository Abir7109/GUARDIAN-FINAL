package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.CreamFieldSurface
import com.example.ui.theme.GuardianCard
import com.example.ui.theme.OnCharcoal
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.SoftOutline
import com.example.ui.theme.StatusPill
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmCoral
import com.example.ui.theme.WarmCoralSoft
import com.example.ui.theme.WarmIvory
import com.example.ui.viewmodel.GuardViewModel
import kotlinx.coroutines.delay

@Composable
fun GuardAlarmScreen(
    viewModel: GuardViewModel,
    bn: Boolean,
    onStopped: () -> Unit,
) {
    val message by viewModel.message.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var pin by remember { mutableStateOf("") }

    LaunchedEffect(message) {
        if (message != null) {
            delay(3_500)
            viewModel.dismissMessage()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WarmIvory)
            .systemBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GuardianCard(modifier = Modifier.widthIn(max = 380.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = WarmCoralSoft,
                        modifier = Modifier.size(56.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = WarmCoral,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    StatusPill(
                        text = if (bn) "সাইরেন সক্রিয়" else "SIREN ACTIVE",
                        color = WarmCoral,
                        backgroundColor = WarmCoralSoft,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (bn) "গার্ড পিন দিন" else "Enter Guard PIN",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (bn) {
                            "অ্যালার্ম বন্ধ করতে ৪ সংখ্যার পিন দিন।"
                        } else {
                            "Enter your 4-digit PIN to stop the alarm."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                    if (settings.hasPin) {
                        PinDots(filled = pin.length)
                        Spacer(Modifier.height(12.dp))
                        if (message != null) {
                            Text(
                                text = message.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = WarmCoral,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        PinKeypad(
                            bn = bn,
                            onDigit = { digit -> if (pin.length < 4) pin += digit },
                            onBackspace = { pin = pin.dropLast(1) },
                            onClear = { pin = "" },
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = {
                                viewModel.stopAlarm(pin) { ok ->
                                    if (ok) onStopped() else pin = ""
                                }
                            },
                            enabled = pin.length == 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = WarmCoral,
                                contentColor = OnCharcoal,
                            ),
                        ) {
                            Text(
                                text = if (bn) "অ্যালার্ম বন্ধ করুন" else "Stop alarm",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    } else {
                        Text(
                            text = if (bn) {
                                "কোনো পিন সেট করা নেই। অ্যালার্ম নিয়ন্ত্রণ করতে Guardian খুলে গার্ড সেটআপ সম্পূর্ণ করুন।"
                            } else {
                                "No PIN is configured. Open Guardian and finish Guard setup to control the alarm."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = WarmCoral,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            GuardianCard(modifier = Modifier.widthIn(max = 380.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    StatusPill(
                        text = if (bn) "প্রথম রেসপন্স" else "FIRST RESPONSE",
                        color = WarmCoral,
                        backgroundColor = WarmCoralSoft,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (bn) "সাইরেন চলার সময়" else "While the siren runs",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(8.dp))
                    val steps = if (bn) {
                        listOf(
                            "নিরাপদ থাকুন; চোরের মুখোমুখি হবেন না।",
                            "বিপদ থাকলে ৯৯৯-এ কল করুন।",
                            "অপারেটরে সিম ব্লক করুন; bKash/Nagad/ব্যাংক অ্যাপ ফ্রিজ করুন।",
                            "gd.police.gov.bd-এ অনলাইন জিডি করুন।",
                            "IMEI ও কেনার রসিদ হাতের কাছে রাখুন।",
                        )
                    } else {
                        listOf(
                            "Stay safe; do not confront the thief.",
                            "Call 999 if anyone is in danger.",
                            "Block the SIM with your operator; freeze bKash/Nagad/bank apps.",
                            "File an online GD at gd.police.gov.bd.",
                            "Keep your IMEI and purchase receipt ready.",
                        )
                    }
                    steps.forEach { step ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                            Text("•", color = WarmCoral, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.size(8.dp))
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (bn) {
                            "সোর্সসহ সম্পূর্ণ এআই রেসপন্স প্ল্যান আপনার ইনসিডেন্টে সংরক্ষিত আছে। সাইরেন বন্ধ করে Guardian অ্যাপে দেখুন।"
                        } else {
                            "A full cited AI response plan is saved in your incident. Stop the siren, then open Guardian to view it."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun PinDots(filled: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(4) { index ->
            val active = index < filled
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(if (active) WarmCoral else CreamFieldSurface)
                    .border(
                        width = 1.dp,
                        color = if (active) WarmCoral else SoftOutline,
                        shape = CircleShape,
                    ),
            )
        }
    }
}

@Composable
private fun PinKeypad(
    bn: Boolean,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
) {
    val digitRows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        digitRows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { digit ->
                    PinKey(
                        modifier = Modifier.weight(1f),
                        label = digitLabel(digit, bn),
                        onClick = { onDigit(digit) },
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PinKey(
                modifier = Modifier.weight(1f),
                label = if (bn) "মুছুন" else "Clear",
                onClick = onClear,
            )
            PinKey(
                modifier = Modifier.weight(1f),
                label = digitLabel('0', bn),
                onClick = { onDigit('0') },
            )
            PinKey(
                modifier = Modifier.weight(1f),
                onClick = onBackspace,
                content = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Backspace,
                        contentDescription = if (bn) "মুছুন" else "Delete",
                        tint = SoftCharcoal,
                        modifier = Modifier.size(22.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun PinKey(
    modifier: Modifier = Modifier,
    label: String? = null,
    content: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(CreamFieldSurface)
            .border(1.dp, SoftOutline, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) {
            content()
        } else {
            Text(
                text = label.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = SoftCharcoal,
            )
        }
    }
}

private fun digitLabel(digit: Char, bn: Boolean): String {
    if (!bn) return digit.toString()
    return when (digit) {
        '0' -> "০"
        '1' -> "১"
        '2' -> "২"
        '3' -> "৩"
        '4' -> "৪"
        '5' -> "৫"
        '6' -> "৬"
        '7' -> "৭"
        '8' -> "৮"
        '9' -> "৯"
        else -> digit.toString()
    }
}
