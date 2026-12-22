package com.clickpod.player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clickpod.player.ui.theme.LocalClickPodPalette

/**
 * Iconic iPod Classic top status bar: screen title, play/pause indicator, Hold padlock,
 * optional sleep timer indicator, and live Android battery meter.
 */
@Composable
fun PodStatusBar(
    title: String,
    isPlaying: Boolean,
    hasActiveTrack: Boolean,
    isHoldLocked: Boolean,
    hasSleepTimer: Boolean,
    batteryPercent: Int,
    isCharging: Boolean,
    holdPulseToken: Int,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val pulseScale by animateFloatAsState(
        targetValue = if (holdPulseToken > 0 && isHoldLocked) 1.0f else 1.0f,
        animationSpec = tween(180),
        label = "holdPulse"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.statusBarTop, palette.statusBarBottom)
                    )
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: title + optional sleep moon
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    color = palette.statusBarText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasSleepTimer) {
                    Spacer(modifier = Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.Filled.Bedtime,
                        contentDescription = "Sleep timer active",
                        tint = palette.statusBarText.copy(alpha = 0.78f),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }

            // Right: Hold lock + Play/Pause glyph + Battery gauge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isHoldLocked) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "Hold locked",
                        tint = Color(0xFFFF8838),
                        modifier = Modifier.size((13 * pulseScale).dp)
                    )
                }

                if (hasActiveTrack) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = if (isPlaying) "Playing" else "Paused",
                        tint = if (isPlaying) palette.selectionTop else palette.statusBarText.copy(alpha = 0.75f),
                        modifier = Modifier.size(14.dp)
                    )
                }

                BatteryGauge(
                    percent = batteryPercent,
                    isCharging = isCharging,
                    borderColor = palette.statusBarText.copy(alpha = 0.78f),
                    bgColor = palette.statusBarBottom
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(palette.statusBarDivider)
        )
    }
}

@Composable
private fun BatteryGauge(
    percent: Int,
    isCharging: Boolean,
    borderColor: Color,
    bgColor: Color
) {
    val clamped = percent.coerceIn(0, 100)
    val fillColor = when {
        isCharging -> Color(0xFF4CD964)
        clamped <= 15 -> Color(0xFFFF453A)
        clamped <= 30 -> Color(0xFFFFB020)
        else -> Color(0xFF3FD168)
    }

    Canvas(modifier = Modifier.size(width = 23.dp, height = 11.dp)) {
        val bodyW = size.width - 2.5.dp.toPx()
        val bodyH = size.height
        val strokeW = 1.dp.toPx()

        // Outer shell
        drawRoundRect(
            color = bgColor,
            topLeft = Offset.Zero,
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(2.dp.toPx())
        )
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(strokeW / 2f, strokeW / 2f),
            size = Size(bodyW - strokeW, bodyH - strokeW),
            cornerRadius = CornerRadius(2.dp.toPx()),
            style = Stroke(width = strokeW)
        )

        // Positive terminal nub
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(bodyW, bodyH * 0.28f),
            size = Size(2.2.dp.toPx(), bodyH * 0.44f),
            cornerRadius = CornerRadius(1.dp.toPx())
        )

        // Fill bar
        val pad = 2.dp.toPx()
        val maxFillW = (bodyW - pad * 2f).coerceAtLeast(0f)
        val fillW = maxFillW * (clamped / 100f)
        if (fillW > 0f) {
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(pad, pad),
                size = Size(fillW, bodyH - pad * 2f),
                cornerRadius = CornerRadius(1.dp.toPx())
            )
        }

        // Tiny lightning bolt when charging
        if (isCharging) {
            val bolt = Path().apply {
                moveTo(bodyW * 0.56f, bodyH * 0.14f)
                lineTo(bodyW * 0.36f, bodyH * 0.54f)
                lineTo(bodyW * 0.50f, bodyH * 0.54f)
                lineTo(bodyW * 0.44f, bodyH * 0.88f)
                lineTo(bodyW * 0.66f, bodyH * 0.46f)
                lineTo(bodyW * 0.51f, bodyH * 0.46f)
                close()
            }
            drawPath(bolt, color = Color.White)
        }
    }
}
