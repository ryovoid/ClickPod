package com.clickpod.player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.clickpod.player.model.WheelButton
import com.clickpod.player.ui.theme.LocalClickPodPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Pure math helpers for Click Wheel zone hit-testing and angular delta unwrapping.
 */
object WheelMath {
    const val CENTER_RATIO = 0.365f
    const val ROTATION_SLOP_DEGREES = 10f

    /** Returns angle in [0, 360) where 0 = right, 90 = bottom, 180 = left, 270 = top. */
    fun angleDegrees(dx: Float, dy: Float): Float {
        val raw = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        return if (raw < 0f) raw + 360f else raw
    }

    /** Computes shortest signed delta in (-180, 180]. Positive = clockwise. */
    fun shortestAngleDelta(previousDeg: Float, currentDeg: Float): Float {
        var delta = currentDeg - previousDeg
        while (delta > 180f) delta -= 360f
        while (delta <= -180f) delta += 360f
        return delta
    }

    fun hitTestZone(dx: Float, dy: Float, outerRadius: Float): WheelButton? {
        if (outerRadius <= 0f) return null
        val dist = hypot(dx, dy)
        if (dist > outerRadius * 1.06f) return null
        if (dist <= outerRadius * CENTER_RATIO) return WheelButton.CENTER
        val deg = angleDegrees(dx, dy)
        return when {
            deg in 225f..315f -> WheelButton.MENU
            deg in 45f..135f -> WheelButton.PLAY_PAUSE
            deg in 135f..225f -> WheelButton.PREV
            else -> WheelButton.NEXT
        }
    }
}

/**
 * Hardware-authentic iPod Click Wheel rendered on Compose Canvas.
 * Supports:
 *  - Continuous circular rotary drag with angular slop, velocity acceleration, and fast-spin detection.
 *  - Tap & hold actions on all 5 zones (MENU, NEXT, PLAY_PAUSE, PREV, CENTER).
 *  - Hold-switch lock guard.
 */
@Composable
fun ClickWheel(
    degreesPerTick: Float,
    isHoldLocked: Boolean,
    onRotate: (steps: Int, isFastSpin: Boolean) -> Unit,
    onButtonTap: (WheelButton) -> Unit,
    onMenuHold: () -> Unit,
    onCenterHold: () -> Unit,
    onPlayPauseHold: () -> Unit,
    onSeekHoldStep: (direction: Int) -> Unit,
    onSeekHoldEnd: () -> Unit,
    onLockedInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val scope = rememberCoroutineScope()

    val currentDegreesPerTick by rememberUpdatedState(degreesPerTick)
    val currentHoldLocked by rememberUpdatedState(isHoldLocked)
    val currentOnRotate by rememberUpdatedState(onRotate)
    val currentOnButtonTap by rememberUpdatedState(onButtonTap)
    val currentOnMenuHold by rememberUpdatedState(onMenuHold)
    val currentOnCenterHold by rememberUpdatedState(onCenterHold)
    val currentOnPlayPauseHold by rememberUpdatedState(onPlayPauseHold)
    val currentOnSeekHoldStep by rememberUpdatedState(onSeekHoldStep)
    val currentOnSeekHoldEnd by rememberUpdatedState(onSeekHoldEnd)
    val currentOnLocked by rememberUpdatedState(onLockedInteraction)

    var pressedZone by remember { mutableStateOf<WheelButton?>(null) }
    var isRotatingVisual by remember { mutableStateOf(false) }

    val centerPressScale by animateFloatAsState(
        targetValue = if (pressedZone == WheelButton.CENTER) 0.96f else 1f,
        animationSpec = tween(durationMillis = 70),
        label = "centerPressScale"
    )

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(1f)
            .semantics { contentDescription = "Click Wheel" }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val outerRadius = (minOf(size.width, size.height) / 2f) * 0.96f
                        val downZone = WheelMath.hitTestZone(
                            down.position.x - cx,
                            down.position.y - cy,
                            outerRadius
                        ) ?: return@awaitEachGesture

                        if (currentHoldLocked) {
                            currentOnLocked()
                            do {
                                val ev = awaitPointerEvent(PointerEventPass.Main)
                                ev.changes.forEach { it.consume() }
                            } while (ev.changes.any { it.pressed })
                            return@awaitEachGesture
                        }

                        down.consume()
                        pressedZone = downZone

                        var lastAngle = WheelMath.angleDegrees(down.position.x - cx, down.position.y - cy)
                        var lastTimeMs = down.uptimeMillis
                        var cumulativeAbsAngle = 0f
                        var tickAccumulator = 0f
                        var isRotating = false
                        var longPressFired = false
                        var seekActive = false
                        var fastStreak = 0

                        val holdJob: Job = scope.launch {
                            delay(520L)
                            if (isRotating) return@launch
                            when (downZone) {
                                WheelButton.MENU -> {
                                    longPressFired = true
                                    currentOnMenuHold()
                                }
                                WheelButton.CENTER -> {
                                    longPressFired = true
                                    currentOnCenterHold()
                                }
                                WheelButton.PLAY_PAUSE -> {
                                    longPressFired = true
                                    currentOnPlayPauseHold()
                                }
                                WheelButton.NEXT -> {
                                    longPressFired = true
                                    seekActive = true
                                    while (true) {
                                        currentOnSeekHoldStep(+1)
                                        delay(175L)
                                    }
                                }
                                WheelButton.PREV -> {
                                    longPressFired = true
                                    seekActive = true
                                    while (true) {
                                        currentOnSeekHoldStep(-1)
                                        delay(175L)
                                    }
                                }
                            }
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val pointer = event.changes.firstOrNull { it.id == down.id }
                                    ?: break
                                if (!pointer.pressed) {
                                    pointer.consume()
                                    break
                                }

                                val dx = pointer.position.x - cx
                                val dy = pointer.position.y - cy
                                val dist = hypot(dx, dy)
                                val currentAngle = WheelMath.angleDegrees(dx, dy)
                                val dtSec = ((pointer.uptimeMillis - lastTimeMs).coerceAtLeast(4L)) / 1000f

                                // Rotary gesture only activates on the outer ring (never inside center button)
                                if (downZone != WheelButton.CENTER && dist > outerRadius * (WheelMath.CENTER_RATIO * 0.75f)) {
                                    val delta = WheelMath.shortestAngleDelta(lastAngle, currentAngle)
                                    cumulativeAbsAngle += abs(delta)

                                    if (!isRotating && cumulativeAbsAngle >= WheelMath.ROTATION_SLOP_DEGREES) {
                                        isRotating = true
                                        isRotatingVisual = true
                                        pressedZone = null
                                        holdJob.cancel()
                                        if (seekActive) {
                                            seekActive = false
                                            currentOnSeekHoldEnd()
                                        }
                                        tickAccumulator = 0f
                                    }

                                    if (isRotating) {
                                        pointer.consume()
                                        val angularSpeedDegPerSec = abs(delta) / dtSec
                                        val isFast = angularSpeedDegPerSec > 230f
                                        fastStreak = if (isFast) (fastStreak + 1).coerceAtMost(20) else (fastStreak - 1).coerceAtLeast(0)
                                        val fastMode = fastStreak >= 4

                                        tickAccumulator += delta
                                        val threshold = currentDegreesPerTick.coerceAtLeast(6f)
                                        val rawSteps = (tickAccumulator / threshold).toInt()
                                        if (rawSteps != 0) {
                                            tickAccumulator -= rawSteps * threshold
                                            // Slight classic velocity boost when spinning fast
                                            val boosted = if (angularSpeedDegPerSec > 480f) {
                                                rawSteps * 3
                                            } else if (angularSpeedDegPerSec > 310f) {
                                                rawSteps * 2
                                            } else {
                                                rawSteps
                                            }
                                            currentOnRotate(boosted, fastMode)
                                        }
                                    }
                                }

                                lastAngle = currentAngle
                                lastTimeMs = pointer.uptimeMillis
                            }
                        } finally {
                            holdJob.cancel()
                            pressedZone = null
                            isRotatingVisual = false
                            if (seekActive) {
                                currentOnSeekHoldEnd()
                            } else if (!isRotating && !longPressFired) {
                                currentOnButtonTap(downZone)
                            }
                        }
                    }
                }
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val center = Offset(cx, cy)
            val outerRadius = (minOf(size.width, size.height) / 2f) * 0.96f
            val innerRadius = outerRadius * WheelMath.CENTER_RATIO

            // Soft outer recessed shadow halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = if (palette.isDark) 0.55f else 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy + outerRadius * 0.03f),
                    radius = outerRadius * 1.05f
                ),
                radius = outerRadius * 1.05f,
                center = Offset(cx, cy + outerRadius * 0.03f)
            )

            // Outer ring body
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(palette.wheelOuterTop, palette.wheelOuterBottom),
                    startY = cy - outerRadius,
                    endY = cy + outerRadius
                ),
                radius = outerRadius,
                center = center
            )

            // Subtle hairline border ring
            drawCircle(
                color = palette.wheelBorder,
                radius = outerRadius,
                center = center,
                style = Stroke(width = outerRadius * 0.012f)
            )

            // Faint subtle tactile sheen ring while actively rotating
            if (isRotatingVisual) {
                drawCircle(
                    color = palette.selectionTop.copy(alpha = 0.09f),
                    radius = (outerRadius + innerRadius) / 2f,
                    center = center,
                    style = Stroke(width = (outerRadius - innerRadius) * 0.92f)
                )
            }

            // Sector highlight when cardinal button is pressed
            pressedZone?.takeIf { it != WheelButton.CENTER }?.let { zone ->
                val startAngle = when (zone) {
                    WheelButton.MENU -> 225f
                    WheelButton.NEXT -> -45f
                    WheelButton.PLAY_PAUSE -> 45f
                    WheelButton.PREV -> 135f
                    WheelButton.CENTER -> 0f
                }
                val arcRectSize = outerRadius * 1.98f
                drawArc(
                    color = palette.wheelPressedTint,
                    startAngle = startAngle,
                    sweepAngle = 90f,
                    useCenter = true,
                    topLeft = Offset(cx - arcRectSize / 2f, cy - arcRectSize / 2f),
                    size = Size(arcRectSize, arcRectSize)
                )
            }

            // Draw classic etched glyphs positioned at ring midpoint
            val glyphRingRadius = (outerRadius + innerRadius) * 0.5f
            val glyphColor = palette.wheelGlyph

            // MENU text at top
            drawMenuLabel(
                center = Offset(cx, cy - glyphRingRadius),
                textSize = outerRadius * 0.115f,
                color = glyphColor
            )

            // Next (►►|) at right
            drawSkipGlyph(
                center = Offset(cx + glyphRingRadius, cy),
                size = outerRadius * 0.105f,
                pointingRight = true,
                color = glyphColor
            )

            // Prev (|◄◄) at left
            drawSkipGlyph(
                center = Offset(cx - glyphRingRadius, cy),
                size = outerRadius * 0.105f,
                pointingRight = false,
                color = glyphColor
            )

            // Play/Pause (▶‖) at bottom
            drawPlayPauseGlyph(
                center = Offset(cx, cy + glyphRingRadius),
                size = outerRadius * 0.105f,
                color = glyphColor
            )

            // Center button recessed shadow
            drawCircle(
                color = Color.Black.copy(alpha = if (palette.isDark) 0.45f else 0.14f),
                radius = innerRadius * 1.03f,
                center = Offset(cx, cy + innerRadius * 0.03f)
            )

            // Center select button
            val scaledCenter = innerRadius * centerPressScale
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = if (pressedZone == WheelButton.CENTER) {
                        listOf(palette.centerOuterBottom, palette.centerOuterTop)
                    } else {
                        listOf(palette.centerOuterTop, palette.centerOuterBottom)
                    },
                    startY = cy - scaledCenter,
                    endY = cy + scaledCenter
                ),
                radius = scaledCenter,
                center = center
            )

            drawCircle(
                color = palette.centerBorder,
                radius = scaledCenter,
                center = center,
                style = Stroke(width = outerRadius * 0.01f)
            )
        }
    }
}

private fun DrawScope.drawMenuLabel(center: Offset, textSize: Float, color: Color) {
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = android.graphics.Color.argb(
            (color.alpha * 255).toInt(),
            (color.red * 255).toInt(),
            (color.green * 255).toInt(),
            (color.blue * 255).toInt()
        )
        this.textSize = textSize
        textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        letterSpacing = 0.08f
    }
    val metrics = paint.fontMetrics
    val baseline = center.y - (metrics.ascent + metrics.descent) / 2f
    drawContext.canvas.nativeCanvas.drawText("MENU", center.x, baseline, paint)
}

private fun DrawScope.drawSkipGlyph(center: Offset, size: Float, pointingRight: Boolean, color: Color) {
    val dir = if (pointingRight) 1f else -1f
    val triW = size * 0.56f
    val triH = size * 0.72f
    val barW = size * 0.14f

    // Two classic triangles
    for (i in 0..1) {
        val offsetX = if (pointingRight) {
            center.x - size * 0.65f + i * (triW * 0.92f)
        } else {
            center.x + size * 0.65f - i * (triW * 0.92f)
        }
        val path = Path().apply {
            moveTo(offsetX, center.y - triH / 2f)
            lineTo(offsetX, center.y + triH / 2f)
            lineTo(offsetX + dir * triW, center.y)
            close()
        }
        drawPath(path, color = color)
    }

    // End bar
    val barX = if (pointingRight) {
        center.x + size * 0.42f
    } else {
        center.x - size * 0.42f - barW
    }
    drawRoundRect(
        color = color,
        topLeft = Offset(barX, center.y - triH / 2f),
        size = Size(barW, triH),
        cornerRadius = CornerRadius(barW * 0.35f)
    )
}

private fun DrawScope.drawPlayPauseGlyph(center: Offset, size: Float, color: Color) {
    val triH = size * 0.72f
    val triW = size * 0.60f
    val playLeft = center.x - size * 0.66f
    val playPath = Path().apply {
        moveTo(playLeft, center.y - triH / 2f)
        lineTo(playLeft, center.y + triH / 2f)
        lineTo(playLeft + triW, center.y)
        close()
    }
    drawPath(playPath, color = color)

    val barW = size * 0.18f
    val barGap = size * 0.16f
    val pauseLeft = center.x + size * 0.14f
    drawRoundRect(
        color = color,
        topLeft = Offset(pauseLeft, center.y - triH / 2f),
        size = Size(barW, triH),
        cornerRadius = CornerRadius(barW * 0.25f)
    )
    drawRoundRect(
        color = color,
        topLeft = Offset(pauseLeft + barW + barGap, center.y - triH / 2f),
        size = Size(barW, triH),
        cornerRadius = CornerRadius(barW * 0.25f)
    )
}
