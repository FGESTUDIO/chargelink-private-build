package my.fgestudio.chargelink.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

/**
 * Shared Liquid Glass TextField palette for consistent Dark/Light focus borders and readability
 * across screens and dialogs.
 */
@Composable
fun glassOutlinedTextFieldColors(): TextFieldColors {
    val glass = LocalGlassPalette.current
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = glass.ink,
        unfocusedTextColor = glass.ink,
        disabledTextColor = glass.inkSecondary,
        cursorColor = glass.accent,
        focusedBorderColor = glass.accent,
        unfocusedBorderColor = glass.divider,
        focusedLabelColor = glass.accent,
        unfocusedLabelColor = glass.inkSecondary,
        focusedPlaceholderColor = glass.inkSecondary.copy(alpha = 0.7f),
        unfocusedPlaceholderColor = glass.inkSecondary.copy(alpha = 0.7f),
        focusedContainerColor = if (glass.isDark) Color(0x66141A26) else Color(0xC2FFFFFF),
        unfocusedContainerColor = if (glass.isDark) Color(0x4D111620) else Color(0x99FFFFFF),
    )
}

/**
 * Unified Liquid Glass modal dialog shell replacing divergent custom Dialog containers:
 * - Consistent Obsidian Titanium / Porcelain Optical Glass opaque-safe surface
 * - Top specular bezel catchlight, unified 20dp padding, crisp close button
 * - Optional vertical scroll wrapper for tall sheets
 */
@Composable
fun LiquidGlassDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    maxWidth: Dp = 520.dp,
    maxHeight: Dp = 680.dp,
    scrollable: Boolean = true,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    showCloseButton: Boolean = true,
    headerLeading: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = LocalGlassPalette.current
    val shape = RoundedCornerShape(26.dp)
    val surfaceBrush = Brush.verticalGradient(listOf(glass.dialogFillTop, glass.dialogFillBottom))

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = dismissOnClickOutside,
        ),
    ) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = maxWidth)
                .heightIn(max = maxHeight)
                .shadow(
                    elevation = if (glass.isDark) 24.dp else 18.dp,
                    shape = shape,
                    ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.55f else 0.16f),
                    spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.35f else 0.10f),
                )
                .clip(shape)
                .background(surfaceBrush)
                .border(1.dp, glass.dialogBorder, shape),
        ) {
            // Specular upper bezel hairline
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, glass.glassSheen, Color.Transparent),
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (headerLeading != null) {
                        headerLeading()
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = title,
                            color = glass.ink,
                            fontSize = 18.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                color = glass.inkSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                    if (showCloseButton) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(glass.chipFill)
                                .border(0.75.dp, glass.divider, CircleShape)
                                .liquidPressable(onClick = onDismiss),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.common_cancel),
                                tint = glass.inkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                content()
            }
        }
    }
}

/**
 * Unified Liquid Glass confirmation dialog replacing stock Material AlertDialog across ChargeLinkApp.
 */
@Composable
fun LiquidGlassConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelLabel: String = stringResource(R.string.common_cancel),
    destructive: Boolean = false,
) {
    val glass = LocalGlassPalette.current
    LiquidGlassDialog(
        title = title,
        onDismiss = onDismiss,
        maxWidth = 420.dp,
        scrollable = false,
        showCloseButton = false,
    ) {
        Text(
            text = body,
            color = glass.inkSecondary,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CraftGlassButton(
                text = cancelLabel,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            if (destructive) {
                CraftGlassButton(
                    text = confirmLabel,
                    accent = glass.danger,
                    tintSurface = glass.dangerSurface,
                    borderColor = glass.danger.copy(alpha = 0.45f),
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                )
            } else {
                CraftShimmerButton(
                    text = confirmLabel,
                    shimmer = false,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
