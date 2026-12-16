package com.example.ui.screens

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.NotificationDto
import com.example.ui.theme.ButterYellowSoft
import com.example.ui.theme.OnCharcoal
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.SoftCreamSurface
import com.example.ui.theme.SoftOutline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarmCoral
import com.example.ui.theme.WarmCoralSoft
import com.example.ui.theme.WarmIvory
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
fun AdminInboxBell(
    unreadCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasUnread = unreadCount > 0
    val pulse = rememberInfiniteTransition(label = "admin_bell_pulse")
    val pulseScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (hasUnread) 1.14f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "admin_bell_pulse_scale",
    )
    val wobble = remember { Animatable(0f) }
    LaunchedEffect(unreadCount) {
        if (unreadCount > 0) {
            wobble.animateTo(-10f, tween(90))
            wobble.animateTo(10f, tween(120))
            wobble.animateTo(-6f, tween(100))
            wobble.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        }
    }

    Box(
        modifier = modifier.size(44.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (hasUnread) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = pulseScale
                        scaleY = pulseScale
                    }
                    .background(WarmCoralSoft, CircleShape),
            )
        }
        Surface(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .semantics {
                    role = Role.Button
                    contentDescription = "Open admin messages"
                }
                .testTag("admin_inbox_bell"),
            shape = CircleShape,
            color = SoftCreamSurface,
            border = BorderStroke(1.dp, if (hasUnread) WarmCoral.copy(alpha = 0.35f) else SoftOutline),
            shadowElevation = 1.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Notifications,
                    contentDescription = null,
                    tint = SoftCharcoal,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = wobble.value },
                )
            }
        }
        AnimatedVisibility(
            visible = hasUnread,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 2.dp, y = (-2).dp),
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                    .background(WarmCoral, CircleShape)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (unreadCount > 9) "9+" else unreadCount.toString(),
                    color = OnCharcoal,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminInboxSheet(
    notifications: List<NotificationDto>,
    newIds: Set<String>,
    isRefreshing: Boolean,
    error: String?,
    language: String,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: (String) -> Unit,
) {
    val bn = language == "bn"
    var pendingDelete by remember { mutableStateOf<NotificationDto?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val refreshSpin = rememberInfiniteTransition(label = "admin_inbox_refresh")
    val spin by refreshSpin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "admin_inbox_refresh_spin",
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = WarmIvory,
        contentColor = TextPrimary,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 42.dp, height = 4.dp)
                    .background(SoftCharcoal.copy(alpha = 0.18f), CircleShape),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .navigationBarsPadding()
                .testTag("admin_inbox_sheet"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (bn) "অ্যাডমিন বার্তা" else "Admin messages",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (bn) "গার্ডিয়ান এআই টিমের আপডেট" else "Updates from the Guardian AI team",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextMuted,
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("admin_inbox_refresh"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = if (bn) "রিফ্রেশ" else "Refresh",
                        tint = SoftCharcoal,
                        modifier = Modifier.graphicsLayer {
                            rotationZ = if (isRefreshing) spin else 0f
                        },
                    )
                }
            }

            if (!error.isNullOrBlank() && notifications.isNotEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = WarmCoralSoft,
                ) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.labelSmall,
                        color = WarmCoral,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                AnimatedContent(
                    targetState = when {
                        isRefreshing && notifications.isEmpty() -> InboxState.LOADING
                        notifications.isEmpty() && !error.isNullOrBlank() -> InboxState.ERROR
                        notifications.isEmpty() -> InboxState.EMPTY
                        else -> InboxState.MESSAGES
                    },
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    label = "admin_inbox_state",
                ) { state ->
                    when (state) {
                        InboxState.LOADING -> InboxLoading()
                        InboxState.ERROR -> InboxError(error = error, bn = bn, onRetry = onRefresh)
                        InboxState.EMPTY -> InboxEmpty(bn = bn)
                        InboxState.MESSAGES -> InboxMessageList(
                            notifications = notifications,
                            newIds = newIds,
                            isRefreshing = isRefreshing,
                            onDeleteRequest = { pendingDelete = it },
                        )
                    }
                }
            }
        }
    }

    val deleteTarget = pendingDelete
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(if (bn) "বার্তাটি মুছবেন?" else "Delete this message?") },
            text = {
                Text(
                    if (bn) "এটি আপনার ইনবক্স থেকে সরে যাবে এবং আর দেখানো হবে না।"
                    else "It will be removed from your inbox and won't be shown again.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        onDelete(deleteTarget.id)
                    },
                ) {
                    Text(if (bn) "মুছুন" else "Delete", color = WarmCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(if (bn) "বাতিল" else "Cancel", color = SoftCharcoal)
                }
            },
        )
    }
}

private enum class InboxState { LOADING, ERROR, EMPTY, MESSAGES }

@Composable
private fun InboxLoading() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(
            color = SoftCharcoal,
            strokeWidth = 2.dp,
            modifier = Modifier.size(30.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Loading admin messages...",
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
        )
    }
}

@Composable
private fun InboxEmpty(bn: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(ButterYellowSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Inbox,
                contentDescription = null,
                tint = SoftCharcoal,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = if (bn) "এখনও কোনো অ্যাডমিন বার্তা নেই" else "No admin messages yet",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (bn) "গার্ডিয়ান এআই টিমের পাঠানো ঘোষণা ও আপডেট এখানে দেখা যাবে।"
            else "Announcements and updates sent by the Guardian AI team will appear here.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun InboxError(error: String?, bn: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(WarmCoralSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Campaign,
                contentDescription = null,
                tint = WarmCoral,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = error ?: "Couldn't load admin messages.",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (bn) "ইন্টারনেট সংযোগ পরীক্ষা করে আবার চেষ্টা করুন।"
            else "Check your connection and try again.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onRetry) {
            Text(if (bn) "আবার চেষ্টা করুন" else "Try again", color = SoftCharcoal)
        }
    }
}

@Composable
private fun InboxMessageList(
    notifications: List<NotificationDto>,
    newIds: Set<String>,
    isRefreshing: Boolean,
    onDeleteRequest: (NotificationDto) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_inbox_list"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (isRefreshing) {
            item(key = "refreshing") {
                Text(
                    text = "Refreshing...",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
        items(notifications, key = { it.id }) { notification ->
            AdminInboxMessageRow(
                notification = notification,
                isNew = notification.id in newIds,
                onDeleteRequest = { onDeleteRequest(notification) },
            )
        }
    }
}

@Composable
private fun AdminInboxMessageRow(
    notification: NotificationDto,
    isNew: Boolean,
    onDeleteRequest: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_inbox_item_${notification.id}"),
        shape = RoundedCornerShape(22.dp),
        color = SoftCreamSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isNew) WarmCoral.copy(alpha = 0.32f) else SoftOutline,
        ),
        shadowElevation = if (isNew) 2.dp else 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(if (isNew) WarmCoralSoft else ButterYellowSoft, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Campaign,
                    contentDescription = null,
                    tint = if (isNew) WarmCoral else SoftCharcoal,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = notification.title.ifBlank { "Admin update" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    AnimatedVisibility(visible = isNew) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = WarmCoral,
                            modifier = Modifier.padding(start = 8.dp),
                        ) {
                            Text(
                                text = "NEW",
                                color = OnCharcoal,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
                if (notification.body.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = notification.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val timestamp = formatInboxTimestamp(notification.sentAt ?: notification.createdAt)
                if (timestamp.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = timestamp,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
            IconButton(
                onClick = onDeleteRequest,
                modifier = Modifier
                    .size(32.dp)
                    .testTag("admin_inbox_delete_${notification.id}"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete admin message",
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun formatInboxTimestamp(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val cleaned = raw.replace(Regex("\\.\\d+"), "")
    val patterns = arrayOf(
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss",
    )
    for (pattern in patterns) {
        val parsed = runCatching {
            SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }.parse(cleaned)
        }.getOrNull()
        if (parsed != null) {
            return DateUtils.getRelativeTimeSpanString(
                parsed.time,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            ).toString()
        }
    }
    return cleaned.take(16).replace('T', ' ')
}
