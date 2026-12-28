package com.example.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.storage.TransferProgressState
import com.example.data.storage.TransferStatus
import com.example.model.FileFormatUtils
import com.example.ui.theme.AccentDanger
import com.example.ui.theme.AccentSuccess
import com.example.ui.theme.AccentWarning
import com.example.ui.theme.LocalGlassTokens

@Composable
fun TransferProgressCard(
    state: TransferProgressState,
    liquidGlassEnabled: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.status == TransferStatus.IDLE) return

    val glass = LocalGlassTokens.current
    val accent = when (state.status) {
        TransferStatus.COMPLETED -> AccentSuccess
        TransferStatus.FAILED -> AccentDanger
        TransferStatus.CANCELLED -> AccentWarning
        else -> MaterialTheme.colorScheme.primary
    }
    val containerColor = if (liquidGlassEnabled) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.84f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f)
    }
    val borderColor = if (liquidGlassEnabled) {
        Color.White.copy(alpha = 0.22f)
    } else {
        glass.glassBorder
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (liquidGlassEnabled) 10.dp else 4.dp,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("transfer_progress_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (state.status) {
                            TransferStatus.COMPLETED -> Icons.Outlined.CheckCircle
                            TransferStatus.FAILED -> Icons.Outlined.ErrorOutline
                            else -> if (state.isMove) Icons.AutoMirrored.Outlined.DriveFileMove else Icons.Outlined.FileCopy
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when (state.status) {
                            TransferStatus.PREPARING -> "Preparing ${if (state.isMove) "move" else "copy"}…"
                            TransferStatus.TRANSFERRING -> {
                                val verb = if (state.isMove) "Moving" else "Copying"
                                val count = if (state.totalFileCount > 1) {
                                    " (${state.currentFileIndex}/${state.totalFileCount})"
                                } else ""
                                "$verb$count"
                            }
                            TransferStatus.COMPLETED -> {
                                val verb = if (state.isMove) "Moved" else "Copied"
                                "$verb ${state.completedCount} ${if (state.completedCount == 1) "item" else "items"}"
                            }
                            TransferStatus.CANCELLED -> "Transfer cancelled"
                            TransferStatus.FAILED -> "Transfer failed"
                            TransferStatus.IDLE -> ""
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = state.sourceLabel.ifBlank { "Source" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "to",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = state.destinationLabel.ifBlank { "Destination" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (state.isActive) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("transfer_cancel_button")
                    ) {
                        Text("Cancel", color = AccentDanger)
                    }
                } else {
                    if (state.canRetry) {
                        IconButton(
                            onClick = onRetry,
                            modifier = Modifier.testTag("transfer_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Retry transfer",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("transfer_dismiss_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss transfer status",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (state.isActive) {
                LinearProgressIndicator(
                    progress = { state.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = accent,
                    trackColor = accent.copy(alpha = 0.16f),
                    strokeCap = StrokeCap.Round
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.currentFileName.ifBlank {
                            "${FileFormatUtils.formatBytes(state.bytesTransferred)} / ${FileFormatUtils.formatBytes(state.totalBytes)}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    val pct = (state.progressFraction * 100f).toInt().coerceIn(0, 100)
                    val metaParts = buildList {
                        add("$pct%")
                        if (state.speedBytesPerSecond > 0L) {
                            add(formatTransferSpeed(state.speedBytesPerSecond))
                        }
                        if (state.etaSeconds > 0L) {
                            add("${formatEtaSeconds(state.etaSeconds)} left")
                        }
                    }.joinToString(" • ")
                    Text(
                        text = metaParts,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
                if (state.totalBytes > 0L) {
                    Text(
                        text = "${FileFormatUtils.formatBytes(state.bytesTransferred)} / ${FileFormatUtils.formatBytes(state.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else if (!state.errorMessage.isNullOrBlank()) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.status == TransferStatus.FAILED) AccentDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (state.status == TransferStatus.COMPLETED) {
                Text(
                    text = "${FileFormatUtils.formatBytes(state.bytesTransferred)} transferred to ${state.destinationLabel}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

fun formatTransferSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "0 B/s"
    return "${FileFormatUtils.formatBytes(bytesPerSecond)}/s"
}

fun formatEtaSeconds(etaSeconds: Long): String {
    if (etaSeconds <= 0L) return "0s"
    return when {
        etaSeconds < 60L -> "${etaSeconds}s"
        etaSeconds < 3600L -> {
            val mins = etaSeconds / 60L
            val secs = etaSeconds % 60L
            if (secs > 0L) "${mins}m ${secs}s" else "${mins}m"
        }
        else -> {
            val hours = etaSeconds / 3600L
            val mins = (etaSeconds % 3600L) / 60L
            "${hours}h ${mins}m"
        }
    }
}
