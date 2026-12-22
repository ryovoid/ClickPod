package com.clickpod.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.clickpod.player.model.PodAccentColor
import com.clickpod.player.model.PodThemeMode

/**
 * Hardware-faithful color palette for the ClickPod chassis, LCD screen, and Click Wheel.
 * Dark Charcoal is the default OLED-friendly theme; Classic Silver reproduces the original white/silver iPod.
 */
@Immutable
data class ClickPodPalette(
    val isDark: Boolean,
    val chassisOuterTop: Color,
    val chassisOuterMid: Color,
    val chassisOuterBottom: Color,
    val chassisBezelStroke: Color,
    val screenFrameColor: Color,
    val screenBgTop: Color,
    val screenBgBottom: Color,
    val statusBarTop: Color,
    val statusBarBottom: Color,
    val statusBarDivider: Color,
    val statusBarText: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val dividerColor: Color,
    val selectionTop: Color,
    val selectionBottom: Color,
    val selectionBorder: Color,
    val selectionText: Color,
    val progressTrack: Color,
    val progressFillTop: Color,
    val progressFillBottom: Color,
    val wheelOuterTop: Color,
    val wheelOuterBottom: Color,
    val wheelBorder: Color,
    val wheelGlyph: Color,
    val wheelPressedTint: Color,
    val centerOuterTop: Color,
    val centerOuterBottom: Color,
    val centerBorder: Color,
    val holdSlotOff: Color,
    val holdSlotOn: Color,
    val holdKnob: Color,
    val previewSurface: Color,
    val badgeBg: Color,
    val badgeText: Color,
    val starFilled: Color,
    val starEmpty: Color
)

private fun accentPair(accent: PodAccentColor, isDark: Boolean): Triple<Color, Color, Color> =
    when (accent) {
        PodAccentColor.CLASSIC_BLUE ->
            Triple(Color(0xFF4794F8), Color(0xFF1A57BE), Color(0xFF6FB0FF))
        PodAccentColor.GRAPHITE ->
            if (isDark) Triple(Color(0xFF5A616E), Color(0xFF31363F), Color(0xFF7D8594))
            else Triple(Color(0xFF4D5461), Color(0xFF2B3038), Color(0xFF757D8C))
        PodAccentColor.AMBER_RETRO ->
            Triple(Color(0xFFFFB240), Color(0xFFD06A00), Color(0xFFFFCC75))
        PodAccentColor.CRIMSON_U2 ->
            Triple(Color(0xFFE8424D), Color(0xFF9F1622), Color(0xFFFF6D77))
        PodAccentColor.EMERALD ->
            Triple(Color(0xFF38C984), Color(0xFF137D4C), Color(0xFF6AE2A8))
    }

fun buildClickPodPalette(
    mode: PodThemeMode,
    accent: PodAccentColor
): ClickPodPalette {
    val (selTop, selBottom, selBorder) = accentPair(accent, mode == PodThemeMode.DARK_CHARCOAL)
    return if (mode == PodThemeMode.DARK_CHARCOAL) {
        ClickPodPalette(
            isDark = true,
            chassisOuterTop = Color(0xFF2C2D32),
            chassisOuterMid = Color(0xFF1F2024),
            chassisOuterBottom = Color(0xFF141518),
            chassisBezelStroke = Color(0xFF44464D),
            screenFrameColor = Color(0xFF0A0B0D),
            screenBgTop = Color(0xFF16181D),
            screenBgBottom = Color(0xFF0D0E12),
            statusBarTop = Color(0xFF2B2E36),
            statusBarBottom = Color(0xFF191B20),
            statusBarDivider = Color(0xFF3A3E47),
            statusBarText = Color(0xFFF2F4F8),
            primaryText = Color(0xFFECEEF3),
            secondaryText = Color(0xFF9AA1AE),
            dividerColor = Color(0xFF24272F),
            selectionTop = selTop,
            selectionBottom = selBottom,
            selectionBorder = selBorder,
            selectionText = Color.White,
            progressTrack = Color(0xFF252932),
            progressFillTop = selTop,
            progressFillBottom = selBottom,
            wheelOuterTop = Color(0xFF292B30),
            wheelOuterBottom = Color(0xFF191A1E),
            wheelBorder = Color(0xFF3C3F47),
            wheelGlyph = Color(0xFFD0D4DC),
            wheelPressedTint = Color(0x28FFFFFF),
            centerOuterTop = Color(0xFF1E2024),
            centerOuterBottom = Color(0xFF2E3036),
            centerBorder = Color(0xFF454851),
            holdSlotOff = Color(0xFF2F3138),
            holdSlotOn = Color(0xFFE86C24),
            holdKnob = Color(0xFF7B7E87),
            previewSurface = Color(0xFF101216),
            badgeBg = Color(0xCC1E2128),
            badgeText = Color(0xFFF5F7FA),
            starFilled = Color(0xFFF6C244),
            starEmpty = Color(0xFF4C525E)
        )
    } else {
        ClickPodPalette(
            isDark = false,
            chassisOuterTop = Color(0xFFEAEDF0),
            chassisOuterMid = Color(0xFFD6DBE0),
            chassisOuterBottom = Color(0xFFBEC4CC),
            chassisBezelStroke = Color(0xFFF8FAFC),
            screenFrameColor = Color(0xFF1D1F23),
            screenBgTop = Color(0xFFFFFFFF),
            screenBgBottom = Color(0xFFF1F3F6),
            statusBarTop = Color(0xFFFAFAFC),
            statusBarBottom = Color(0xFFC8CDD4),
            statusBarDivider = Color(0xFF9EA4AD),
            statusBarText = Color(0xFF14171C),
            primaryText = Color(0xFF14171C),
            secondaryText = Color(0xFF5D6572),
            dividerColor = Color(0xFFE1E5EB),
            selectionTop = selTop,
            selectionBottom = selBottom,
            selectionBorder = selBorder,
            selectionText = Color.White,
            progressTrack = Color(0xFFD3D8E0),
            progressFillTop = selTop,
            progressFillBottom = selBottom,
            wheelOuterTop = Color(0xFFFCFDFF),
            wheelOuterBottom = Color(0xFFDFE3E8),
            wheelBorder = Color(0xFFB7BDC7),
            wheelGlyph = Color(0xFF6B7280),
            wheelPressedTint = Color(0x1C000000),
            centerOuterTop = Color(0xFFECEFF3),
            centerOuterBottom = Color(0xFFC5CCD4),
            centerBorder = Color(0xFFB1B8C2),
            holdSlotOff = Color(0xFFA7AEB8),
            holdSlotOn = Color(0xFFE86C24),
            holdKnob = Color(0xFFECEFF3),
            previewSurface = Color(0xFFE8ECF1),
            badgeBg = Color(0xDD1A1E26),
            badgeText = Color.White,
            starFilled = Color(0xFF2872E5),
            starEmpty = Color(0xFFC0C6D0)
        )
    }
}

val LocalClickPodPalette = staticCompositionLocalOf {
    buildClickPodPalette(PodThemeMode.DARK_CHARCOAL, PodAccentColor.CLASSIC_BLUE)
}

@Composable
fun ClickPodTheme(
    themeMode: PodThemeMode = PodThemeMode.DARK_CHARCOAL,
    accentColor: PodAccentColor = PodAccentColor.CLASSIC_BLUE,
    content: @Composable () -> Unit
) {
    val palette = buildClickPodPalette(themeMode, accentColor)
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            background = palette.chassisOuterBottom,
            surface = palette.screenBgBottom,
            onBackground = palette.primaryText,
            onSurface = palette.primaryText,
            primary = palette.selectionTop
        )
    } else {
        lightColorScheme(
            background = palette.chassisOuterBottom,
            surface = palette.screenBgBottom,
            onBackground = palette.primaryText,
            onSurface = palette.primaryText,
            primary = palette.selectionTop
        )
    }

    CompositionLocalProvider(LocalClickPodPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
