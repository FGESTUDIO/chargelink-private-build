package my.fgestudio.chargelink.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.SetupQrCodec
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftShimmerButton
import my.fgestudio.chargelink.ui.components.LiquidGlassDialog
import my.fgestudio.chargelink.ui.qr.QrCodeUtils
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

@Composable
fun QrShareDialog(
    backendUrl: String,
    accessKey: String,
    pairingCode: String?,
    pairingCodeExpired: Boolean,
    paired: Boolean,
    canAttachInvite: Boolean,
    busy: Boolean,
    onGenerateInvite: () -> Unit,
    onDismiss: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    var autoRequested by remember { mutableStateOf(false) }

    LaunchedEffect(paired, canAttachInvite, pairingCode, pairingCodeExpired) {
        if (!autoRequested && paired && canAttachInvite && (pairingCode.isNullOrBlank() || pairingCodeExpired)) {
            autoRequested = true
            onGenerateInvite()
        }
    }

    val effectiveCode = pairingCode?.takeIf { !pairingCodeExpired }
    val qrPayload = remember(backendUrl, accessKey, effectiveCode) {
        runCatching {
            SetupQrCodec.encode(
                backendUrl = backendUrl,
                accessKey = accessKey,
                pairingCode = effectiveCode,
            )
        }.getOrNull()
    }
    val qrBitmap = remember(qrPayload) {
        qrPayload?.let { QrCodeUtils.generateQrBitmap(it, sizePx = 640) }
    }

    LiquidGlassDialog(
        title = stringResource(R.string.qr_share_title),
        subtitle = stringResource(R.string.qr_share_subtitle),
        onDismiss = onDismiss,
        maxWidth = 480.dp,
    ) {
        // Crisp high-contrast white QR frame centered for instant scanning
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White)
                    .padding(14.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (busy && effectiveCode == null && paired && canAttachInvite) {
                    Column(
                        modifier = Modifier.size(216.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.6.dp,
                            color = glass.accent,
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.qr_auto_refreshing),
                            color = Color(0xFF475569),
                            fontSize = 12.sp,
                        )
                    }
                } else if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.qr_share_title),
                        modifier = Modifier.size(216.dp),
                    )
                }
            }
        }

        val summaryShape = RoundedCornerShape(16.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(summaryShape)
                .background(glass.chipFill)
                .border(0.8.dp, glass.divider, summaryShape)
                .padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            QrIncludedRow(text = stringResource(R.string.qr_includes_server))
            if (accessKey.isNotBlank()) {
                QrIncludedRow(text = stringResource(R.string.qr_includes_key))
            }
            if (!effectiveCode.isNullOrBlank()) {
                val formatted = if (effectiveCode.length == 8) {
                    "${effectiveCode.substring(0, 4)} ${effectiveCode.substring(4)}"
                } else {
                    effectiveCode
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.qr_includes_code),
                        color = glass.ink,
                        fontSize = 12.5.sp,
                    )
                    Text(
                        text = formatted,
                        color = glass.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        if (paired && canAttachInvite) {
            CraftGlassButton(
                text = stringResource(
                    if (effectiveCode == null) R.string.qr_btn_attach_invite else R.string.qr_btn_refresh_code,
                ),
                icon = Icons.Rounded.Autorenew,
                accent = glass.accent,
                borderColor = glass.accent.copy(alpha = 0.45f),
                enabled = !busy,
                loading = busy,
                onClick = onGenerateInvite,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        val warnShape = RoundedCornerShape(14.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(warnShape)
                .background(glass.warningSurface)
                .padding(11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = glass.warning,
                modifier = Modifier.size(17.dp),
            )
            Text(
                text = stringResource(R.string.qr_privacy_warning),
                color = glass.warning,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            )
        }

        CraftShimmerButton(
            text = stringResource(R.string.guide_done),
            shimmer = false,
            onClick = onDismiss,
        )
    }
}

@Composable
private fun QrIncludedRow(text: String) {
    val glass = LocalGlassPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = glass.accent,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            color = glass.ink,
            fontSize = 12.5.sp,
        )
    }
}
