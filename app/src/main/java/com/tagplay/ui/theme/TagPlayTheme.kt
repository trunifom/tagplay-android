package com.tagplay.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tagplay.domain.config.AppThemeMode
import com.tagplay.domain.config.EffectiveAppConfig
import com.tagplay.domain.config.ThemePalette
import com.tagplay.domain.config.UiMode

fun parseHexColor(
    hex: String?,
    fallback: Color,
): Color {
    if (hex.isNullOrBlank()) return fallback
    val cleaned = hex.trim().removePrefix("#")
    val parsed = cleaned.toLongOrNull(HEX_RADIX) ?: return fallback
    return when (cleaned.length) {
        RGB_HEX_LENGTH -> Color(OPAQUE_ALPHA_MASK or parsed)
        ARGB_HEX_LENGTH -> Color(parsed)
        else -> fallback
    }
}

private const val HEX_RADIX = 16
private const val RGB_HEX_LENGTH = 6
private const val ARGB_HEX_LENGTH = 8
private const val OPAQUE_ALPHA_MASK = 0xFF000000L
private const val MIN_KIDS_TOUCH_TARGET_DP = 64
private const val MIN_KIDS_GAP_DP = 12

@Composable
fun TagPlayTheme(
    config: EffectiveAppConfig,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val themeMode = config.settings.ui.theme
    val palettes = config.themes.themes
    val layout = config.themes.layout
    val isSimpleMode = config.settings.ui.mode == UiMode.SIMPLE

    val effectivePaletteKey =
        when (themeMode) {
            AppThemeMode.SYSTEM -> if (systemDark) "dark" else "light"
            AppThemeMode.LIGHT -> "light"
            AppThemeMode.DARK -> "dark"
            AppThemeMode.KIDS_VIBRANT -> "kids_vibrant"
            AppThemeMode.HIGH_CONTRAST -> "high_contrast"
        }
    val palette = palettes[effectivePaletteKey]

    val colorScheme =
        resolveColorScheme(
            themeMode = themeMode,
            systemDark = systemDark,
            palette = palette,
        )

    val kidsPalette = palettes["kids_vibrant"]
    val tileColors =
        kidsPalette
            ?.tilePalette
            ?.map { parseHexColor(it, Color(0xFF3B82F6)) }
            ?.takeIf { it.isNotEmpty() }
            ?: TagPlayDesignTokens.DefaultTilePalette

    val simpleTouchTarget =
        maxOf(
            config.settings.ui.simple.minTouchTargetDp,
            layout.simpleModeMinTouchTargetDp,
            MIN_KIDS_TOUCH_TARGET_DP,
        )
    val simpleGap = maxOf(config.settings.ui.simple.buttonGapDp, layout.simpleModeMinGapDp, MIN_KIDS_GAP_DP)

    val tokens =
        TagPlayDesignTokens(
            minTouchTargetDp =
                if (isSimpleMode) simpleTouchTarget.dp else layout.advancedModeMinTouchTargetDp.dp,
            buttonGapDp = if (isSimpleMode) simpleGap.dp else 12.dp,
            cornerRadiusDp =
                if (isSimpleMode) layout.borderRadiusSimpleDp.dp else layout.borderRadiusAdvancedDp.dp,
            successColor = parseHexColor(palette?.success, Color(0xFF137333)),
            warningColor = parseHexColor(palette?.warning, Color(0xFFB06000)),
            tilePalette = tileColors,
            animationsEnabled = config.settings.ui.animationsEnabled,
        )

    CompositionLocalProvider(LocalTagPlayTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}

@Composable
private fun resolveColorScheme(
    themeMode: AppThemeMode,
    systemDark: Boolean,
    palette: ThemePalette?,
): ColorScheme {
    val context = LocalContext.current
    if (themeMode == AppThemeMode.SYSTEM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }

    val isDark = themeMode == AppThemeMode.DARK || (themeMode == AppThemeMode.SYSTEM && systemDark)
    if (palette == null) {
        return if (isDark) darkColorScheme() else lightColorScheme()
    }

    val primary = parseHexColor(palette.primary, Color(0xFF1A73E8))
    val background = parseHexColor(palette.background, if (isDark) Color(0xFF141414) else Color.White)
    val surface = parseHexColor(palette.surface, if (isDark) Color(0xFF1E1F20) else Color(0xFFF8F9FA))
    val onPrimary = if (isDark) Color(0xFF141414) else Color.White
    val onBackground = parseHexColor(palette.textPrimary, if (isDark) Color.White else Color(0xFF1B1C1D))
    val onSurfaceVariant = parseHexColor(palette.textSecondary, if (isDark) Color(0xFFA2A9B0) else Color(0xFF575B5F))
    val error = parseHexColor(palette.error, Color(0xFFC5221F))

    return if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onBackground,
            onSurfaceVariant = onSurfaceVariant,
            error = error,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onBackground,
            onSurfaceVariant = onSurfaceVariant,
            error = error,
        )
    }
}
