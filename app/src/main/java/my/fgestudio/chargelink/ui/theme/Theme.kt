package my.fgestudio.chargelink.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class GlassPalette(
    val isDark: Boolean,
    val backdrop: Color,
    val backdropSecondary: Color,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val orbAccent: Color,
    val glassFillTop: Color,
    val glassFillBottom: Color,
    val glassStrongTop: Color,
    val glassStrongBottom: Color,
    val glassBorderStart: Color,
    val glassBorderMid: Color,
    val glassBorderEnd: Color,
    val glassInnerRim: Color,
    val glassSheen: Color,
    val dockFillTop: Color,
    val dockFillBottom: Color,
    val dockBorder: Color,
    val dockLensTop: Color,
    val dockLensBottom: Color,
    val dockLensBorder: Color,
    val heroFillTop: Color,
    val heroFillBottom: Color,
    val heroBorderStart: Color,
    val heroBorderEnd: Color,
    val heroInk: Color,
    val heroInkSecondary: Color,
    val ringTrack: Color,
    val energyStart: Color,
    val energyMid: Color,
    val energyEnd: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val accentContainer: Color,
    val warning: Color,
    val warningSurface: Color,
    val danger: Color,
    val dangerSurface: Color,
    val divider: Color,
    val chipFill: Color,
    val hazeTint: Color,
    val toggleOffTrack: Color,
    val sliderTrack: Color,
    val dialogFillTop: Color,
    val dialogFillBottom: Color,
    val dialogBorder: Color,
)

/**
 * Obsidian Titanium — restrained hardware-instrument Dark Liquid Glass palette.
 * Smoked crystal fills keep real Haze blur visible while guaranteeing WCAG AA text contrast.
 */
private val DarkGlassPalette = GlassPalette(
    isDark = true,
    backdrop = Color(0xFF090A0D),
    backdropSecondary = Color(0xFF101319),
    orbPrimary = Color(0xFF30D158),
    orbSecondary = Color(0xFF3A4556),
    orbAccent = Color(0xFF28313E),
    glassFillTop = Color(0x9E141923),
    glassFillBottom = Color(0xB80E121A),
    glassStrongTop = Color(0xB5181E2B),
    glassStrongBottom = Color(0xCC10151E),
    glassBorderStart = Color(0x47FFFFFF),
    glassBorderMid = Color(0x16FFFFFF),
    glassBorderEnd = Color(0x29FFFFFF),
    glassInnerRim = Color(0x18FFFFFF),
    glassSheen = Color(0x3DFFFFFF),
    dockFillTop = Color(0xB8181B22),
    dockFillBottom = Color(0xCC111319),
    dockBorder = Color(0x33FFFFFF),
    dockLensTop = Color(0x36FFFFFF),
    dockLensBottom = Color(0x1AFFFFFF),
    dockLensBorder = Color(0x66FFFFFF),
    heroFillTop = Color(0xCC161920),
    heroFillBottom = Color(0xE60E1015),
    heroBorderStart = Color(0x4DFFFFFF),
    heroBorderEnd = Color(0x2430D158),
    heroInk = Color(0xFFF5F7FA),
    heroInkSecondary = Color(0xFF9AA3B2),
    ringTrack = Color(0x24FFFFFF),
    energyStart = Color(0xFF6EF29A),
    energyMid = Color(0xFF30D158),
    energyEnd = Color(0xFF1A9E42),
    ink = Color(0xFFF3F5F8),
    inkSecondary = Color(0xFF9AA3B2),
    inkTertiary = Color(0xFF778091),
    accent = Color(0xFF30D158),
    accentContainer = Color(0x2230D158),
    warning = Color(0xFFFFB340),
    warningSurface = Color(0x26FF9F0A),
    danger = Color(0xFFFF6961),
    dangerSurface = Color(0x26FF453A),
    divider = Color(0x1DFFFFFF),
    chipFill = Color(0x18FFFFFF),
    hazeTint = Color(0x9912151C),
    toggleOffTrack = Color(0x2EFFFFFF),
    sliderTrack = Color(0x24FFFFFF),
    dialogFillTop = Color(0xF5121826),
    dialogFillBottom = Color(0xFA0B0F19),
    dialogBorder = Color(0x38FFFFFF),
)

/**
 * Porcelain Optical Glass — crisp, airy Light Liquid Glass palette inspired by iOS 26 Control Center.
 * Semantic accent/warning/danger tones calibrated to pass WCAG 2.1 AA (>= 4.5:1) on light glass.
 */
private val LightGlassPalette = GlassPalette(
    isDark = false,
    backdrop = Color(0xFFF2F3F7),
    backdropSecondary = Color(0xFFE7EAEF),
    orbPrimary = Color(0xFF16A34A),
    orbSecondary = Color(0xFFCBD5E1),
    orbAccent = Color(0xFFDCE4EE),
    glassFillTop = Color(0xD6FFFFFF),
    glassFillBottom = Color(0xA8F7F8FB),
    glassStrongTop = Color(0xEBFFFFFF),
    glassStrongBottom = Color(0xC9F3F5F9),
    glassBorderStart = Color(0xFFFFFFFF),
    glassBorderMid = Color(0x99FFFFFF),
    glassBorderEnd = Color(0x4594A3B8),
    glassInnerRim = Color(0xBDFFFFFF),
    glassSheen = Color(0xF0FFFFFF),
    dockFillTop = Color(0xCCFFFFFF),
    dockFillBottom = Color(0xB3F4F6FA),
    dockBorder = Color(0xF5FFFFFF),
    dockLensTop = Color(0xFFFFFFFF),
    dockLensBottom = Color(0xE8F1F5F9),
    dockLensBorder = Color(0xFFD8E0EA),
    heroFillTop = Color(0xE8FFFFFF),
    heroFillBottom = Color(0xC9F3F5F9),
    heroBorderStart = Color(0xFFFFFFFF),
    heroBorderEnd = Color(0x5216A34A),
    heroInk = Color(0xFF111318),
    heroInkSecondary = Color(0xFF565E6B),
    ringTrack = Color(0x18111318),
    energyStart = Color(0xFF4ADE80),
    energyMid = Color(0xFF16A34A),
    energyEnd = Color(0xFF0E7C3A),
    ink = Color(0xFF111318),
    inkSecondary = Color(0xFF545C69),
    inkTertiary = Color(0xFF6E7785),
    accent = Color(0xFF0E803B),
    accentContainer = Color(0x180E803B),
    warning = Color(0xFFA35200),
    warningSurface = Color(0x1EFF9500),
    danger = Color(0xFFC5221F),
    dangerSurface = Color(0x1AEF4444),
    divider = Color(0x16111318),
    chipFill = Color(0x0E111318),
    hazeTint = Color(0xB8F8F9FC),
    toggleOffTrack = Color(0x21111318),
    sliderTrack = Color(0x1A111318),
    dialogFillTop = Color(0xFAFFFFFF),
    dialogFillBottom = Color(0xF7F1F5FA),
    dialogBorder = Color(0x4594A3B8),
)

val LocalGlassPalette = staticCompositionLocalOf { LightGlassPalette }

@Composable
fun ChargeLinkTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val glass = if (darkTheme) DarkGlassPalette else LightGlassPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = glass.accent,
            onPrimary = Color(0xFF031C0C),
            primaryContainer = Color(0xFF143220),
            onPrimaryContainer = Color(0xFFA7F7C1),
            secondary = Color(0xFF94A3B8),
            onSecondary = Color(0xFF0B0E14),
            background = glass.backdrop,
            onBackground = glass.ink,
            surface = Color(0xFF12151C),
            onSurface = glass.ink,
            surfaceVariant = Color(0xFF1A1E27),
            onSurfaceVariant = glass.inkSecondary,
            outline = Color(0xFF2C3340),
            error = glass.danger,
        )
    } else {
        lightColorScheme(
            primary = glass.accent,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD9F7E4),
            onPrimaryContainer = Color(0xFF052E14),
            secondary = Color(0xFF475569),
            onSecondary = Color.White,
            background = glass.backdrop,
            onBackground = glass.ink,
            surface = Color(0xFFFCFDFF),
            onSurface = glass.ink,
            surfaceVariant = Color(0xFFEAEEF4),
            onSurfaceVariant = glass.inkSecondary,
            outline = Color(0xFFD0D7E2),
            error = glass.danger,
        )
    }

    CompositionLocalProvider(LocalGlassPalette provides glass) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
