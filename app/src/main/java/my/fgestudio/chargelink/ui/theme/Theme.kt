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
    val glassSheen: Color,
    val dockFill: Color,
    val dockBorder: Color,
    val dockActivePill: Color,
    val heroFillTop: Color,
    val heroFillBottom: Color,
    val heroBorderStart: Color,
    val heroBorderEnd: Color,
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
)

private val DarkGlassPalette = GlassPalette(
    isDark = true,
    backdrop = Color(0xFF060D0A),
    orbPrimary = Color(0xFF00D67F),
    orbSecondary = Color(0xFF0EA5E9),
    orbAccent = Color(0xFF059669),
    glassFillTop = Color(0x28FFFFFF),
    glassFillBottom = Color(0x121A3328),
    glassStrongTop = Color(0x361B382C),
    glassStrongBottom = Color(0x220E1E18),
    glassBorderStart = Color(0x5AFFFFFF),
    glassBorderMid = Color(0x1FFFFFFF),
    glassBorderEnd = Color(0x4522E595),
    glassSheen = Color(0x2EFFFFFF),
    dockFill = Color(0xCC0D1A15),
    dockBorder = Color(0x42FFFFFF),
    dockActivePill = Color(0x3820E396),
    heroFillTop = Color(0xE810231C),
    heroFillBottom = Color(0xF208130F),
    heroBorderStart = Color(0x6674F9C4),
    heroBorderEnd = Color(0x26FFFFFF),
    ringTrack = Color(0x33FFFFFF),
    energyStart = Color(0xFF7CFBD0),
    energyMid = Color(0xFF19E68C),
    energyEnd = Color(0xFF00A964),
    ink = Color(0xFFF1FAF5),
    inkSecondary = Color(0xFF9BB4A9),
    accent = Color(0xFF2BF09A),
    accentContainer = Color(0x2E19E68C),
    warning = Color(0xFFFFD178),
    warningSurface = Color(0x38F59E0B),
    danger = Color(0xFFFF8F87),
    dangerSurface = Color(0x38EF4444),
    divider = Color(0x24FFFFFF),
)

private val LightGlassPalette = GlassPalette(
    isDark = false,
    backdrop = Color(0xFFECF4F0),
    orbPrimary = Color(0xFF10B981),
    orbSecondary = Color(0xFF38BDF8),
    orbAccent = Color(0xFF34D399),
    glassFillTop = Color(0xD9FFFFFF),
    glassFillBottom = Color(0xA8F3FAF6),
    glassStrongTop = Color(0xEBFFFFFF),
    glassStrongBottom = Color(0xC4E9F7F0),
    glassBorderStart = Color(0xFAFFFFFF),
    glassBorderMid = Color(0x88FFFFFF),
    glassBorderEnd = Color(0x6610B981),
    glassSheen = Color(0x99FFFFFF),
    dockFill = Color(0xD9FFFFFF),
    dockBorder = Color(0xE6FFFFFF),
    dockActivePill = Color(0x2600A964),
    heroFillTop = Color(0xF20E201A),
    heroFillBottom = Color(0xFA091511),
    heroBorderStart = Color(0x7069F8BD),
    heroBorderEnd = Color(0x33FFFFFF),
    ringTrack = Color(0x33FFFFFF),
    energyStart = Color(0xFF7CFBD0),
    energyMid = Color(0xFF19E68C),
    energyEnd = Color(0xFF00A964),
    ink = Color(0xFF0D1F19),
    inkSecondary = Color(0xFF536B62),
    accent = Color(0xFF00995B),
    accentContainer = Color(0x2200A964),
    warning = Color(0xFF925E00),
    warningSurface = Color(0x30F59E0B),
    danger = Color(0xFFC4231B),
    dangerSurface = Color(0x26EF4444),
    divider = Color(0x220D1F19),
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
            onPrimary = Color(0xFF052116),
            primaryContainer = Color(0xFF143829),
            onPrimaryContainer = Color(0xFFA9F7D4),
            secondary = Color(0xFF6EE7B7),
            onSecondary = Color(0xFF052116),
            background = glass.backdrop,
            onBackground = glass.ink,
            surface = Color(0xFF101F19),
            onSurface = glass.ink,
            surfaceVariant = Color(0xFF192C24),
            onSurfaceVariant = glass.inkSecondary,
            outline = Color(0xFF395247),
            error = glass.danger,
        )
    } else {
        lightColorScheme(
            primary = glass.accent,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD6F7E8),
            onPrimaryContainer = Color(0xFF063321),
            secondary = Color(0xFF059669),
            onSecondary = Color.White,
            background = glass.backdrop,
            onBackground = glass.ink,
            surface = Color(0xFFF9FCFA),
            onSurface = glass.ink,
            surfaceVariant = Color(0xFFE5F0EB),
            onSurfaceVariant = glass.inkSecondary,
            outline = Color(0xFFC1D5CC),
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
