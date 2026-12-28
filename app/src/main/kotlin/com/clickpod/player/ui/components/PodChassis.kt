package com.clickpod.player.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clickpod.player.ui.theme.LocalClickPodPalette

/**
 * Anodized metallic iPod Classic chassis that frames the LCD screen & Click Wheel.
 * Adapts smoothly between portrait (classic vertical iPod) and landscape/tablets/foldables
 * (side-by-side LCD + Click Wheel) to satisfy Android 17 (API 37) mandatory large-screen resizing.
 */
@Composable
fun PodChassis(
    isHoldLocked: Boolean,
    onToggleHold: () -> Unit,
    backlightDimAlpha: Float,
    screenContent: @Composable () -> Unit,
    wheelContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    expandScreenForIme: Boolean = false
) {
    val palette = LocalClickPodPalette.current
    val density = LocalDensity.current
    val imeBottomDp = with(density) { WindowInsets.ime.getBottom(this).toDp() }
    val isImeVisible = imeBottomDp > 0.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        palette.chassisOuterTop,
                        palette.chassisOuterMid,
                        palette.chassisOuterBottom
                    )
                )
            )
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // Keep orientation choice stable while the soft keyboard shrinks maxHeight in portrait
            val effectiveHeight = maxHeight + imeBottomDp
            val isLandscapeOrWide = maxWidth > effectiveHeight * 1.12f

            if (expandScreenForIme && isImeVisible) {
                // Give Normal Search full LCD room directly above the open soft keyboard
                Column(
                    modifier = Modifier
                        .widthIn(max = if (isLandscapeOrWide) maxWidth else 460.dp)
                        .fillMaxSize()
                        .align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TopHardwareEdge(
                        isHoldLocked = isHoldLocked,
                        onToggleHold = onToggleHold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LcdFrame(
                        backlightDimAlpha = backlightDimAlpha,
                        content = screenContent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            } else if (isLandscapeOrWide) {
                // Wide / Foldable / Landscape adaptive layout: LCD left, Click Wheel right
                Column(modifier = Modifier.fillMaxSize()) {
                    TopHardwareEdge(
                        isHoldLocked = isHoldLocked,
                        onToggleHold = onToggleHold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)
                    ) {
                        LcdFrame(
                            backlightDimAlpha = backlightDimAlpha,
                            content = screenContent,
                            modifier = Modifier
                                .weight(1.25f)
                                .fillMaxHeight(0.88f)
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.95f)
                                .fillMaxHeight(0.9f),
                            contentAlignment = Alignment.Center
                        ) {
                            wheelContent()
                        }
                    }
                }
            } else {
                // Classic Portrait iPod layout: Top HOLD switch, LCD upper half, Click Wheel lower half
                Column(
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .fillMaxSize()
                        .align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TopHardwareEdge(
                        isHoldLocked = isHoldLocked,
                        onToggleHold = onToggleHold
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    // Classic recessed 4:3-ish LCD screen bezel
                    LcdFrame(
                        backlightDimAlpha = backlightDimAlpha,
                        content = screenContent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.28f)
                    )

                    // Lower faceplate housing the Click Wheel centered with authentic margins
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(vertical = 18.dp, horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        wheelContent()
                    }
                }
            }
        }
    }
}

@Composable
private fun TopHardwareEdge(
    isHoldLocked: Boolean,
    onToggleHold: () -> Unit
) {
    val palette = LocalClickPodPalette.current
    val slotColor by animateColorAsState(
        targetValue = if (isHoldLocked) palette.holdSlotOn else palette.holdSlotOff,
        animationSpec = tween(160),
        label = "holdSlotColor"
    )
    val knobOffset by animateDpAsState(
        targetValue = if (isHoldLocked) 18.dp else 2.dp,
        animationSpec = tween(160),
        label = "holdKnobOffset"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "CLICKPOD",
            color = palette.secondaryText.copy(alpha = 0.55f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 2.4.sp
        )

        // Authentic physical top-edge HOLD switch
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleHold
            )
        ) {
            Text(
                text = "HOLD",
                color = if (isHoldLocked) Color(0xFFFF8838) else palette.secondaryText.copy(alpha = 0.7f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )
            Box(
                modifier = Modifier
                    .width(38.dp)
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(slotColor)
                    .border(0.75.dp, palette.chassisBezelStroke.copy(alpha = 0.5f), RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = knobOffset)
                        .width(18.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(palette.holdKnob)
                        .border(0.5.dp, Color.Black.copy(alpha = 0.35f), RoundedCornerShape(5.dp))
                )
            }
        }
    }
}

@Composable
private fun LcdFrame(
    backlightDimAlpha: Float,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalClickPodPalette.current
    val outerShape = RoundedCornerShape(14.dp)
    val innerShape = RoundedCornerShape(8.dp)

    Box(
        modifier = modifier
            .shadow(elevation = 10.dp, shape = outerShape, clip = false)
            .clip(outerShape)
            .background(palette.screenFrameColor)
            .border(1.2.dp, palette.chassisBezelStroke.copy(alpha = 0.55f), outerShape)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(innerShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.screenBgTop, palette.screenBgBottom)
                    )
                )
        ) {
            content()

            // Optional backlight dimmer veil
            if (backlightDimAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = backlightDimAlpha))
                )
            }

            // Ultra-subtle top glass sheen matching original polycarbonate lens
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.24f)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (palette.isDark) 0.045f else 0.16f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
    }
}
