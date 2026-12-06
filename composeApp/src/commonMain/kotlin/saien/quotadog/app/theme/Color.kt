package saien.quotadog.app.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Semantic visual tone shared across badges, banners, status dots, and snackbars. */
enum class QdTone { Neutral, Primary, Success, Warning, Danger }

@Immutable
data class QdToneColors(
    val container: Color,
    val content: Color,
    val accent: Color,
)

/**
 * QuotaDog semantic color palette. Soft desaturated sage accent on near-neutral surfaces —
 * green is reserved for actions and quiet meter fills, not large washes.
 * Always read through [QdTheme.colors] - do not hardcode hex values inside components.
 */
@Immutable
data class QdColors(
    // Brand / primary action surfaces.
    val primary: Color,
    val primaryHover: Color,
    val primaryPressed: Color,
    val primaryMuted: Color,
    val onPrimary: Color,

    // Page + card surfaces.
    val background: Color,
    val backgroundElevated: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val surfaceHover: Color,
    val scrim: Color,

    // Borders & dividers.
    val border: Color,
    val borderStrong: Color,

    // Text hierarchy.
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textOnAccent: Color,

    // Status - used for text, pills, banners, and bar fills.
    val success: Color,
    val successSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val danger: Color,
    val dangerHover: Color,
    val dangerPressed: Color,
    val dangerSoft: Color,
    val onDanger: Color,

    // Quiet healthy quota-bar fill (lower chroma than [primary]).
    val meter: Color,

    // Provider accents (so all callers get them from theme, not hex).
    val codexAccent: Color,
    val claudeAccent: Color,
    val grokAccent: Color,
    val cursorAccent: Color,
    val antigravityAccent: Color,
    val devinAccent: Color,
    val droidAccent: Color,
    val ampAccent: Color,
) {
    /** Resolves container/content/accent colors for a semantic [QdTone]. */
    fun forTone(tone: QdTone): QdToneColors = when (tone) {
        QdTone.Neutral -> QdToneColors(surfaceMuted, textSecondary, textTertiary)
        QdTone.Primary -> QdToneColors(primaryMuted, primary, primary)
        QdTone.Success -> QdToneColors(successSoft, success, success)
        QdTone.Warning -> QdToneColors(warningSoft, warning, warning)
        QdTone.Danger -> QdToneColors(dangerSoft, danger, danger)
    }

    /** Centralized quota bar fill color for a used/risk ratio in 0..1. */
    fun quotaFill(riskRatio: Double?): Color = when {
        riskRatio == null -> meter
        riskRatio >= QUOTA_DANGER_THRESHOLD -> danger
        riskRatio >= QUOTA_WARNING_THRESHOLD -> warning
        else -> meter
    }

    /** Centralized numeric value text color for a used/risk ratio in 0..1. */
    fun quotaValue(riskRatio: Double?, quiet: Boolean = false): Color = when {
        riskRatio == null -> textSecondary
        riskRatio >= QUOTA_DANGER_THRESHOLD -> danger
        riskRatio >= QUOTA_WARNING_THRESHOLD -> warning
        quiet -> textTertiary
        else -> textPrimary
    }

    companion object {
        const val QUOTA_WARNING_THRESHOLD = 0.70
        const val QUOTA_DANGER_THRESHOLD = 0.90
    }
}

internal val QdLightColors = QdColors(
    primary = Color(0xFF5A7D6C),
    primaryHover = Color(0xFF4E6F60),
    primaryPressed = Color(0xFF425E51),
    primaryMuted = Color(0xFFE8EEEA),
    onPrimary = Color(0xFFF7FAF8),

    background = Color(0xFFF7F8F7),
    backgroundElevated = Color(0xFFFBFBFB),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFF1F2F1),
    surfaceHover = Color(0xFFEAEBEA),
    scrim = Color(0x55141816),

    border = Color(0xFFE4E6E4),
    borderStrong = Color(0xFFD5D8D5),

    textPrimary = Color(0xFF1A1F1C),
    textSecondary = Color(0xFF5C635E),
    textTertiary = Color(0xFF8B918C),
    textOnAccent = Color(0xFFFFFFFF),

    success = Color(0xFF5A7D6C),
    successSoft = Color(0xFFE8EEEA),
    warning = Color(0xFFB07A2E),
    warningSoft = Color(0xFFF7EFDF),
    danger = Color(0xFFB04A4A),
    dangerHover = Color(0xFF9C3E3E),
    dangerPressed = Color(0xFF853333),
    dangerSoft = Color(0xFFF5E4E4),
    onDanger = Color(0xFFFFFFFF),

    meter = Color(0xFF8FA094),

    codexAccent = Color(0xFF2A322E),
    claudeAccent = Color(0xFFB75C2C),
    grokAccent = Color(0xFF111111),
    cursorAccent = Color(0xFF3D7A72),
    antigravityAccent = Color(0xFF3B6FA8),
    devinAccent = Color(0xFF4C4A6E),
    droidAccent = Color(0xFFC76B2D),
    ampAccent = Color(0xFFB83D32),
)

internal val QdDarkColors = QdColors(
    primary = Color(0xFF8FB5A1),
    primaryHover = Color(0xFF9FC0AE),
    primaryPressed = Color(0xFF7AA38E),
    primaryMuted = Color(0xFF243029),
    onPrimary = Color(0xFF121614),

    background = Color(0xFF121614),
    backgroundElevated = Color(0xFF171B19),
    surface = Color(0xFF1C211E),
    surfaceMuted = Color(0xFF252A27),
    surfaceHover = Color(0xFF2E3430),
    scrim = Color(0xCC000000),

    border = Color(0xFF313833),
    borderStrong = Color(0xFF3F4842),

    textPrimary = Color(0xFFE6EAE7),
    textSecondary = Color(0xFFA8B0AB),
    textTertiary = Color(0xFF7A837E),
    textOnAccent = Color(0xFFFFFFFF),

    success = Color(0xFF8FB5A1),
    successSoft = Color(0xFF243029),
    warning = Color(0xFFC9A06A),
    warningSoft = Color(0xFF33291A),
    danger = Color(0xFFD08888),
    dangerHover = Color(0xFFDC9898),
    dangerPressed = Color(0xFFC07676),
    dangerSoft = Color(0xFF3A2222),
    onDanger = Color(0xFF1A1010),

    meter = Color(0xFF6B7F72),

    codexAccent = Color(0xFFD2D7D4),
    claudeAccent = Color(0xFFE0936C),
    grokAccent = Color(0xFFE6E6E6),
    cursorAccent = Color(0xFF6BB8AE),
    antigravityAccent = Color(0xFF8AB0D8),
    devinAccent = Color(0xFFB0AFD6),
    droidAccent = Color(0xFFE29A6B),
    ampAccent = Color(0xFFE58278),
)

internal val LocalQdColors = staticCompositionLocalOf { QdLightColors }
