package my.fgestudio.chargelink.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftShimmerButton
import my.fgestudio.chargelink.ui.components.LiquidGlassDialog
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
        name = "Sonner Toast & Craft Motion Design",
        detail = "Inspired by emilkowalski/sonner, emilkowalski/skills, pbakaus/impeccable & Leonxlnx/taste-skill",
        license = "MIT / Apache-2.0",
    ),
    ThirdPartyLicenseEntry(
        name = "Magic UI & Motion Native Primitives",
        detail = "Inspired by magicuidesign/magicui, motiondivision/motion & shadcn-ui/ui",
        license = "MIT",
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

    LiquidGlassDialog(
        title = stringResource(R.string.license_sheet_title),
        subtitle = stringResource(R.string.license_sheet_subtitle),
        onDismiss = onDismiss,
        maxWidth = 540.dp,
    ) {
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

        CraftGlassButton(
            text = stringResource(R.string.license_open_repo),
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            accent = glass.accent,
            borderColor = glass.accent.copy(alpha = 0.45f),
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(repoUrl)))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        CraftShimmerButton(
            text = stringResource(R.string.guide_done),
            shimmer = false,
            onClick = onDismiss,
        )
    }
}
