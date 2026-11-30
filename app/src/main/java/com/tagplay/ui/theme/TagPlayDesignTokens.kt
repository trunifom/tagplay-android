package com.tagplay.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val DEFAULT_SUCCESS_ARGB = 0xFF137333L
private const val DEFAULT_WARNING_ARGB = 0xFFB06000L

@Immutable
data class TagPlayDesignTokens(
    val minTouchTargetDp: Dp = 72.dp,
    val buttonGapDp: Dp = 16.dp,
    val cornerRadiusDp: Dp = 20.dp,
    val successColor: Color = Color(DEFAULT_SUCCESS_ARGB),
    val warningColor: Color = Color(DEFAULT_WARNING_ARGB),
    val tilePalette: List<Color> = DefaultTilePalette,
    val animationsEnabled: Boolean = true,
) {
    companion object {
        val DefaultTilePalette: List<Color> =
            listOf(
                Color(0xFF3B82F6L),
                Color(0xFF10B981L),
                Color(0xFFF59E0BL),
                Color(0xFFEC4899L),
                Color(0xFF8B5CF6L),
                Color(0xFF06B6D4L),
            )
    }
}

val LocalTagPlayTokens = staticCompositionLocalOf { TagPlayDesignTokens() }
