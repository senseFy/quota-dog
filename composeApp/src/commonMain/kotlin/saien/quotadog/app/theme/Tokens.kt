package saien.quotadog.app.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing scale. All paddings, gaps, sizes go through these tokens - never raw `.dp` literals
 * in components. Step sizes follow a 4dp baseline grid, biased slightly tighter for tool density.
 */
@Immutable
data class QdSpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 6.dp,
    val md: Dp = 10.dp,
    val lg: Dp = 12.dp,
    val xl: Dp = 16.dp,
    val xxl: Dp = 20.dp,
    val xxxl: Dp = 28.dp,
    val huge: Dp = 40.dp,
)

/** Consistent component dimensions for borders, icons, buttons, bars, and breakpoints. */
@Immutable
data class QdSizing(
    val borderWidth: Dp = 1.dp,
    val iconXs: Dp = 12.dp,
    val iconSm: Dp = 14.dp,
    val iconMd: Dp = 16.dp,
    val iconLg: Dp = 18.dp,
    val iconXl: Dp = 22.dp,
    val avatarSm: Dp = 16.dp,
    val avatarMd: Dp = 20.dp,
    val avatarLg: Dp = 26.dp,
    val actionCompact: Dp = 24.dp,
    val actionRegular: Dp = 28.dp,
    val actionChrome: Dp = 32.dp,
    val actionTouch: Dp = 40.dp,
    val statusDot: Dp = 6.dp,
    val barThin: Dp = 4.dp,
    val barRegular: Dp = 6.dp,
    val modalDesktopBreakpoint: Dp = 720.dp,
)

/** Standard transition timings (milliseconds) shared across all interactive components. */
@Immutable
data class QdMotion(
    val fastMs: Int = 100,
    val interactiveMs: Int = 120,
    val normalMs: Int = 180,
    val slowMs: Int = 240,
    val meterMs: Int = 420,
    val spinnerMs: Int = 900,
)

@Immutable
data class QdElevation(
    val none: Dp = 0.dp,
    val low: Dp = 0.dp,
    val medium: Dp = 2.dp,
    val high: Dp = 8.dp,
)

internal val LocalQdSpacing = staticCompositionLocalOf { QdSpacing() }
internal val LocalQdSizing = staticCompositionLocalOf { QdSizing() }
internal val LocalQdMotion = staticCompositionLocalOf { QdMotion() }
internal val LocalQdElevation = staticCompositionLocalOf { QdElevation() }
