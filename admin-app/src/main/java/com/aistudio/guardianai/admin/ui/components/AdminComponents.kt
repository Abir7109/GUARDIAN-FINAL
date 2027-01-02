package com.aistudio.guardianai.admin.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.ArrowBack
import com.aistudio.guardianai.admin.ui.theme.ButterYellow
import com.aistudio.guardianai.admin.ui.theme.CreamFieldSurface
import com.aistudio.guardianai.admin.ui.theme.DottedStroke
import com.aistudio.guardianai.admin.ui.theme.OnCharcoal
import com.aistudio.guardianai.admin.ui.theme.PowderBlueSoft
import com.aistudio.guardianai.admin.ui.theme.SoftCharcoal
import com.aistudio.guardianai.admin.ui.theme.SoftCreamSurface
import com.aistudio.guardianai.admin.ui.theme.SoftOutline
import com.aistudio.guardianai.admin.ui.theme.TextPrimary
import com.aistudio.guardianai.admin.ui.theme.TextMuted
import com.aistudio.guardianai.admin.ui.theme.TextSecondary
import com.aistudio.guardianai.admin.ui.theme.WarmCoral
import com.aistudio.guardianai.admin.ui.theme.WarmCoralSoft
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun BrandMark(size: Dp = 56.dp, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(18.dp),
        color = SoftCharcoal,
    ) {
        Column(
            modifier = Modifier.padding(size * 0.22f),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = ButterYellow,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun GuardianCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    containerColor: Color = SoftCreamSurface,
    borderColor: Color = SoftOutline,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(Locale.getDefault()),
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = TextMuted,
    )
}

@Composable
fun ErrorBanner(message: String?, modifier: Modifier = Modifier) {
    if (message.isNullOrBlank()) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = WarmCoralSoft,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = WarmCoral,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
            )
        }
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp),
        enabled = enabled && !loading,
        shape = RoundedCornerShape(24.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = SoftCharcoal,
            contentColor = OnCharcoal,
            disabledContainerColor = SoftCharcoal.copy(alpha = 0.45f),
            disabledContentColor = OnCharcoal.copy(alpha = 0.75f),
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = OnCharcoal,
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(10.dp))
            Text("Please wait", style = MaterialTheme.typography.labelLarge)
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun SecondaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp),
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, DottedStroke),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = SoftCreamSurface,
            contentColor = SoftCharcoal,
            disabledContentColor = TextMuted,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun AdminTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    onSubmit: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        label = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        placeholder = placeholder?.let { hint ->
            { Text(hint, style = MaterialTheme.typography.bodyMedium) }
        },
        leadingIcon = leadingIcon?.let { icon ->
            { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) }
        },
        trailingIcon = trailingIcon,
        visualTransformation = if (isPassword) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction,
        ),
        keyboardActions = KeyboardActions(
            onDone = { onSubmit?.invoke() },
            onGo = { onSubmit?.invoke() },
            onNext = { onSubmit?.invoke() },
            onSend = { onSubmit?.invoke() },
        ),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            disabledTextColor = TextMuted,
            focusedContainerColor = SoftCreamSurface,
            unfocusedContainerColor = CreamFieldSurface,
            disabledContainerColor = CreamFieldSurface,
            cursorColor = SoftCharcoal,
            focusedBorderColor = SoftCharcoal,
            unfocusedBorderColor = SoftOutline,
            disabledBorderColor = SoftOutline,
            focusedLabelColor = TextSecondary,
            unfocusedLabelColor = TextSecondary,
            focusedLeadingIconColor = SoftCharcoal,
            unfocusedLeadingIconColor = TextSecondary,
            focusedTrailingIconColor = SoftCharcoal,
            unfocusedTrailingIconColor = TextSecondary,
            focusedPlaceholderColor = TextMuted,
            unfocusedPlaceholderColor = TextMuted,
        ),
    )
}

@Composable
fun ScreenTitle(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = SoftCharcoal,
                )
            }
            Spacer(Modifier.width(4.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    background: Color,
    contentColor: Color = SoftCharcoal,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = background,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SeverityPill(severity: String, modifier: Modifier = Modifier) {
    val normalized = severity.lowercase()
    val (background, content) = when (normalized) {
        "critical", "error" -> WarmCoralSoft to WarmCoral
        "warning" -> ButterYellow to SoftCharcoal
        "info" -> PowderBlueSoft to SoftCharcoal
        else -> CreamFieldSurface to TextSecondary
    }
    StatusPill(
        text = severityLabel(normalized),
        background = background,
        contentColor = content,
        modifier = modifier,
    )
}

@Composable
fun SoftDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = SoftOutline,
    )
}

@Composable
fun LabeledRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = TextPrimary,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1.2f),
        )
    }
}

fun roleLabel(role: String): String = when (role.lowercase()) {
    "super_admin" -> "Super admin"
    "admin" -> "Administrator"
    "operator" -> "Operator"
    "reviewer" -> "Reviewer"
    "user" -> "User"
    else -> role.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

fun severityLabel(severity: String): String = when (severity.lowercase()) {
    "critical" -> "Critical"
    "error" -> "Error"
    "warning" -> "Warning"
    "info" -> "Info"
    else -> severity.replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

fun categoryLabel(category: String): String = when (category.lowercase()) {
    "gd" -> "Guardian device"
    "sms" -> "SMS"
    "ai" -> "AI"
    "sync" -> "Sync"
    "lockdown" -> "Lockdown"
    "guard" -> "Guard"
    "guardian" -> "Guardian"
    "push" -> "Push"
    "user" -> "Users"
    "autopilot" -> "Autopilot"
    else -> category.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

fun formatAlertTime(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return runCatching {
        val trimmed = raw.substringBefore('.').removeSuffix("Z").substringBefore('+')
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(trimmed) ?: return@runCatching raw
        val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        formatter.format(date)
    }.getOrDefault(raw)
}

fun shortDeviceId(deviceId: String?): String {
    if (deviceId.isNullOrBlank()) return "Not available"
    return if (deviceId.length <= 18) deviceId else "${deviceId.take(10)}…${deviceId.takeLast(6)}"
}

fun typedConfirmationPhrase(command: String): String? = when (command) {
    "end_lockdown" -> "END LOCKDOWN"
    "stop_siren" -> "STOP SIREN"
    else -> null
}

fun isFullAdminRole(role: String): Boolean =
    role == "admin" || role == "super_admin"

fun isSuperAdminRole(role: String): Boolean = role == "super_admin"

fun commandLabel(command: String): String = when (command) {
    "request_checkin" -> "Request safety check-in"
    "request_location_ping" -> "Request location ping"
    "sync_now" -> "Sync device now"
    "engage_lockdown" -> "Engage lockdown"
    "end_lockdown" -> "End lockdown"
    "stop_siren" -> "Stop siren"
    else -> command.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }
}

fun incidentStatusLabel(status: String): String =
    status.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }

fun humanLabel(value: String?): String {
    if (value.isNullOrBlank()) return "Not available"
    return value.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }
}
