package my.fgestudio.chargelink.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

private data class ThirdPartyLicenseEntry(
    val name: String,
    val detail: String,
    val license: String,
)

private val THIRD_PARTY_LICENSES = listOf(
    ThirdPartyLicenseEntry(
        name = "Kotlin & Kotlinx Coroutines",
        detail = "JetBrains · Async & language runtime",
        license = "Apache-2.0",
    ),
    ThirdPartyLicenseEntry(
        name = "AndroidX Jetpack Compose & Material 3",
        detail = "Google / AOSP · UI, animations & icons",
        license = "Apache-2.0",
    ),
    ThirdPartyLicenseEntry(
        name = "AndroidX Core / Activity / Lifecycle",
        detail = "Google / AOSP · System integration",
        license = "Apache-2.0",
    ),
    ThirdPartyLicenseEntry(
        name = "Firebase Android SDK (Messaging)",
        detail = "Google · Optional FCM push client",
        license = "Apache-2.0",
    ),
    ThirdPartyLicenseEntry(
        name = "Haze (chrisbanes/haze)",
        detail = "Chris Banes · Real-time GPU backdrop blur for Jetpack Compose",
        license = "Apache-2.0",
    ),
    ThirdPartyLicenseEntry(
        name = "AGSL Liquid Glass Refraction Optics",
        detail = "Inspired by Kyant0/AndroidLiquidGlass SDF lensing · Native Android 13+ AGSL",
        license = "Apache-2.0",
    ),
    ThirdPartyLicenseEntry(
        name = "ZXing & ZXing Android Embedded",
        detail = "ZXing Authors & JourneyApps · Offline QR encode/scan",
        license = "Apache-2.0",
    ),
    ThirdPartyLicenseEntry(
        name = "ChargeLink Cloudflare Worker",
        detail = "FGESTUDIO · Zero runtime dependencies",
        license = "MIT",
    ),
)

private const val FULL_MIT_TEXT = """MIT License

Copyright (c) 2026 FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO) & ChargeLink Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE."""

@Composable
fun LicenseSheet(
    onDismiss: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val context = LocalContext.current
    val repoUrl = stringResource(R.string.repo_url)
    var showFullMit by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        if (glass.isDark) {
                            listOf(glass.dockFillTop, glass.dockFillBottom)
                        } else {
                            listOf(glass.glassStrongTop, glass.glassStrongBottom)
                        },
                    ),
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(glass.glassBorderStart, glass.glassBorderMid, glass.glassBorderEnd),
                    ),
                    shape = shape,
                )
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.license_sheet_title),
                        color = glass.ink,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.license_sheet_subtitle),
                        color = glass.inkSecondary,
                        fontSize = 12.sp,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.common_cancel),
                        tint = glass.inkSecondary,
                    )
                }
            }

            // Primary MIT License card
            val boxShape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(boxShape)
                    .background(glass.chipFill)
                    .border(0.85.dp, glass.accent.copy(alpha = 0.35f), boxShape)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Gavel,
                            contentDescription = null,
                            tint = glass.accent,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = stringResource(R.string.license_mit_heading),
                            color = glass.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LiquidGlassPill(
                        label = "MIT",
                        accent = glass.accent,
                        container = glass.accentContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.license_mit_summary),
                    color = glass.inkSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                Text(
                    text = stringResource(R.string.license_brand_note),
                    color = glass.inkSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.5.sp,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .liquidPressable(onClick = { showFullMit = !showFullMit }, pressedScale = 0.985f)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            if (showFullMit) R.string.license_hide_full_text else R.string.license_toggle_full_text,
                        ),
                        color = glass.accent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        imageVector = if (showFullMit) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(18.dp),
                    )
                }

                AnimatedVisibility(
                    visible = showFullMit,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Text(
                        text = FULL_MIT_TEXT,
                        color = glass.inkSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(glass.backdrop.copy(alpha = 0.45f))
                            .padding(10.dp),
                    )
                }
            }

            // Third-party components list
            Text(
                text = stringResource(R.string.license_third_party_heading),
                color = glass.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(boxShape)
                    .background(glass.chipFill)
                    .border(0.8.dp, glass.divider, boxShape)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                THIRD_PARTY_LICENSES.forEachIndexed { idx, item ->
                    if (idx > 0) HorizontalDivider(color = glass.divider)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                color = glass.ink,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = item.detail,
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                            )
                        }
                        LiquidGlassPill(
                            label = item.license,
                            accent = glass.inkSecondary,
                            container = glass.backdrop.copy(alpha = 0.35f),
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl)))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(13.dp),
                border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.45f)),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = glass.accent,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.license_open_repo),
                    color = glass.accent,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                Text(stringResource(R.string.guide_done), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
