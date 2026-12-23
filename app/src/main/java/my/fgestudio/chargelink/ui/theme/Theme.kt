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
    val accent: Color,
    val accentContainer: Color,
    val warning: Color,
    val warningSurface: Color,
    val danger: Color,
    val dangerSurface: Color,
    val divider: Color,
    val chipFill: Color,
)

private val DarkGlassPalette = GlassPalette(
    isDark = true,
    backdrop = Color(0xFF07090C),
    orbPrimary = Color(0xFF10E593),
    orbSecondary = Color(0xFF5237FE),
    orbAccent = Color(0xFF38BDF8),
    glassFillTop = Color(0x1EFFFFFF),
    glassFillBottom = Color(0x0DFFFFFF),
    glassStrongTop = Color(0x2AFFFFFF),
    glassStrongBottom = Color(0x14FFFFFF),
    glassBorderStart = Color(0x52FFFFFF),
    glassBorderMid = Color(0x1AFFFFFF),
    glassBorderEnd = Color(0x2E8EFAD0),
    glassInnerRim = Color(0x1AFFFFFF),
    glassSheen = Color(0x42FFFFFF),
    dockFillTop = Color(0xD8151920),
    dockFillBottom = Color(0xE80C0F14),
    dockBorder = Color(0x38FFFFFF),
    dockLensTop = Color(0x30FFFFFF),
    dockLensBottom = Color(0x18FFFFFF),
    dockLensBorder = Color(0x58FFFFFF),
    heroFillTop = Color(0xD9141A21),
    heroFillBottom = Color(0xEB0B0E13),
    heroBorderStart = Color(0x5CFFFFFF),
    heroBorderEnd = Color(0x2810E593),
    heroInk = Color(0xFFF6F9FC),
    heroInkSecondary = Color(0xFF94A3B2),
    ringTrack = Color(0x22FFFFFF),
    energyStart = Color(0xFF8CFFD4),
    energyMid = Color(0xFF1AE694),
    energyEnd = Color(0xFF059E63),
    ink = Color(0xFFF4F7FA),
    inkSecondary = Color(0xFF8F9AA6),
    accent = Color(0xFF28EC9E),
    accentContainer = Color(0x241AE694),
    warning = Color(0xFFFFCA64),
    warningSurface = Color(0x2BF59E0B),
    danger = Color(0xFFFF7D75),
    dangerSurface = Color(0x2BEF4444),
    divider = Color(0x1CFFFFFF),
    chipFill = Color(0x14FFFFFF),
)

private val LightGlassPalette = GlassPalette(
    isDark = false,
    backdrop = Color(0xFFF1F4F8),
    orbPrimary = Color(0xFF10B981),
    orbSecondary = Color(0xFF6366F1),
    orbAccent = Color(0xFF38BDF8),
    glassFillTop = Color(0xCCFFFFFF),
    glassFillBottom = Color(0x99F8FAFC),
    glassStrongTop = Color(0xE6FFFFFF),
    glassStrongBottom = Color(0xBDF2F6FA),
    glassBorderStart = Color(0xFFFFFFFF),
    glassBorderMid = Color(0x99FFFFFF),
    glassBorderEnd = Color(0x59CBD5E1),
    glassInnerRim = Color(0xB3FFFFFF),
    glassSheen = Color(0xE6FFFFFF),
    dockFillTop = Color(0xDEFFFFFF),
    dockFillBottom = Color(0xCCF4F7FB),
    dockBorder = Color(0xF5FFFFFF),
    dockLensTop = Color(0xFFFFFFFF),
    dockLensBottom = Color(0xE6EDF7F3),
    dockLensBorder = Color(0xFFDAE4EE),
    heroFillTop = Color(0xE0FFFFFF),
    heroFillBottom = Color(0xB8F0F6F9),
    heroBorderStart = Color(0xFFFFFFFF),
    heroBorderEnd = Color(0x6610B981),
    heroInk = Color(0xFF0E141B),
    heroInkSecondary = Color(0xFF5A6775),
    ringTrack = Color(0x1A0F172A),
    energyStart = Color(0xFF34D399),
    energyMid = Color(0xFF059669),
    energyEnd = Color(0xFF0D9488),
    ink = Color(0xFF10161D),
    inkSecondary = Color(0xFF5C6876),
    accent = Color(0xFF059669),
    accentContainer = Color(0x1A059669),
    warning = Color(0xFFB45309),
    warningSurface = Color(0x22F59E0B),
    danger = Color(0xFFDC2626),
    dangerSurface = Color(0x1EEF4444),
    divider = Color(0x160F172A),
    chipFill = Color(0x120F172A),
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
            onPrimary = Color(0xFF041C13),
            primaryContainer = Color(0xFF143528),
            onPrimaryContainer = Color(0xFFA7F7D3),
            secondary = Color(0xFF7B68FF),
            onSecondary = Color.White,
            background = glass.backdrop,
            onBackground = glass.ink,
            surface = Color(0xFF10141A),
            onSurface = glass.ink,
            surfaceVariant = Color(0xFF181E27),
            onSurfaceVariant = glass.inkSecondary,
            outline = Color(0xFF313B47),
            error = glass.danger,
        )
    } else {
        lightColorScheme(
            primary = glass.accent,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD6F7E8),
            onPrimaryContainer = Color(0xFF063321),
            secondary = Color(0xFF5237FE),
            onSecondary = Color.White,
            background = glass.backdrop,
            onBackground = glass.ink,
            surface = Color(0xFFFAFBFD),
            onSurface = glass.ink,
            surfaceVariant = Color(0xFFE9EEF4),
            onSurfaceVariant = glass.inkSecondary,
            outline = Color(0xFFCBD5E1),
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
