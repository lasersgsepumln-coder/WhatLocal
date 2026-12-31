package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.db.MessageKinds
import com.example.data.db.MessageStatuses
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.StatusDanger
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import java.io.File
import java.util.Locale

/**
 * Original WhatLocal brand mark: chat bubble merged with concentric local wireless waves.
 */
@Composable
fun WhatLocalLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = SignalCyan
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val brush = Brush.linearGradient(
            colors = listOf(primary, secondary),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        )
        // Outer bubble contour with tail
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.1f)
            cubicTo(w * 0.8f, h * 0.1f, w * 0.92f, h * 0.28f, w * 0.92f, h * 0.5f)
            cubicTo(w * 0.92f, h * 0.72f, w * 0.76f, h * 0.88f, w * 0.5f, h * 0.88f)
            cubicTo(w * 0.41f, h * 0.88f, w * 0.33f, h * 0.86f, w * 0.26f, h * 0.82f)
            lineTo(w * 0.1f, h * 0.91f)
            lineTo(w * 0.17f, h * 0.71f)
            cubicTo(w * 0.12f, h * 0.65f, w * 0.08f, h * 0.58f, w * 0.08f, h * 0.5f)
            cubicTo(w * 0.08f, h * 0.28f, w * 0.22f, h * 0.1f, w * 0.5f, h * 0.1f)
            close()
        }
        drawPath(path, brush = brush, style = Stroke(width = w * 0.08f, cap = StrokeCap.Round))

        // Inner concentric signal arcs
        val center = Offset(w * 0.5f, h * 0.53f)
        drawCircle(brush = brush, radius = w * 0.06f, center = center)
        listOf(0.18f, 0.28f).forEach { ratio ->
            val r = w * ratio
            drawArc(
                brush = brush,
                startAngle = 210f,
                sweepAngle = 120f,
                useCenter = false,
                topLeft = Offset(center.x - r, center.y - r),
                size = Size(r * 2, r * 2),
                style = Stroke(width = w * 0.07f, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun AvatarCircle(
    name: String,
    avatarPath: String? = null,
    size: Dp = 48.dp,
    isGroup: Boolean = false,
    isOnline: Boolean? = null,
    modifier: Modifier = Modifier
) {
    val initials = name
        .trim()
        .split(Regex("\\s+"))
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifEmpty { "W" }

    Box(modifier = modifier.size(size)) {
        val model = avatarPath?.takeIf { it.isNotBlank() && File(it).exists() }
        if (model != null) {
            AsyncImage(
                model = File(model),
                contentDescription = "Avatar de $name",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        )
                    )
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isGroup) {
                    Icon(
                        imageVector = Icons.Rounded.Group,
                        contentDescription = "Grupo $name",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(size * 0.5f)
                    )
                } else {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = (size.value * 0.36f).sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        if (isOnline != null) {
            Box(
                modifier = Modifier
                    .size(size * 0.28f)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(if (isOnline) StatusOnline else StatusOffline)
            )
        }
    }
}

@Composable
fun LocalSecurityPill(
    text: String,
    isActive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val dotColor = if (isActive) StatusOnline else StatusWarning
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun MessageStatusIcon(status: String, modifier: Modifier = Modifier) {
    val (icon, tint, desc) = when (status) {
        MessageStatuses.PENDING -> Triple(Icons.Rounded.Schedule, MaterialTheme.colorScheme.onSurfaceVariant, "Pendiente")
        MessageStatuses.SENT -> Triple(Icons.Rounded.Done, MaterialTheme.colorScheme.onSurfaceVariant, "Enviado")
        MessageStatuses.DELIVERED -> Triple(Icons.Rounded.DoneAll, MaterialTheme.colorScheme.onSurfaceVariant, "Entregado")
        MessageStatuses.READ -> Triple(Icons.Rounded.DoneAll, SignalCyan, "Leído")
        MessageStatuses.FAILED -> Triple(Icons.Rounded.ErrorOutline, StatusDanger, "No enviado")
        else -> Triple(Icons.Rounded.Done, MaterialTheme.colorScheme.onSurfaceVariant, "Enviado")
    }
    Icon(
        imageVector = icon,
        contentDescription = desc,
        tint = tint,
        modifier = modifier.size(14.dp)
    )
}

@Composable
fun FingerprintBadge(fingerprint: String, modifier: Modifier = Modifier) {
    val formatted = if (fingerprint.isBlank()) "Sin huella" else fingerprint.replace(":", "").take(16).chunked(4).joinToString(" ")
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "Huella TLS",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = formatted,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

fun fileIconFor(fileName: String, kind: String): ImageVector {
    val lower = fileName.lowercase(Locale.ROOT)
    return when {
        kind == MessageKinds.APK || lower.endsWith(".apk") -> Icons.Rounded.Android
        kind == MessageKinds.IMAGE -> Icons.Rounded.Image
        kind == MessageKinds.VIDEO -> Icons.Rounded.VideoFile
        kind == MessageKinds.AUDIO -> Icons.Rounded.AudioFile
        lower.endsWith(".pdf") -> Icons.Rounded.PictureAsPdf
        lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z") -> Icons.Rounded.FolderZip
        else -> Icons.Rounded.Description
    }
}

@Composable
fun EmptyStatePanel(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionContent: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionContent != null) {
            Spacer(modifier = Modifier.height(20.dp))
            actionContent()
        }
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 10.dp)
    )
}
