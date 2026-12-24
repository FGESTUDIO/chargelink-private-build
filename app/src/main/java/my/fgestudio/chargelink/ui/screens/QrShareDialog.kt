package my.fgestudio.chargelink.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.SetupQrCodec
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

    // Automatically mint a fresh one-time pairing code when opening QR Share with an expired/missing code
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        if (glass.isDark) {
                            listOf(androidx.compose.ui.graphics.Color(0xF5121826), androidx.compose.ui.graphics.Color(0xFA0B0F19))
                        } else {
                            listOf(androidx.compose.ui.graphics.Color(0xFAFFFFFF), androidx.compose.ui.graphics.Color(0xF7F1F5FA))
                        },
                    ),
                )
                .border(
                    width = 0.9.dp,
                    brush = Brush.linearGradient(
                        listOf(glass.glassBorderStart, glass.glassBorderMid, glass.glassBorderEnd),
                    ),
                    shape = shape,
                )
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.qr_share_title),
                        color = glass.ink,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.qr_share_subtitle),
                        color = glass.inkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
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

            // Crisp high-contrast white QR frame for instant scanning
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

            // Summary of included items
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

            // Always let paired user refresh to a brand-new code in 1 tap when room has capacity
            if (paired && canAttachInvite) {
                OutlinedButton(
                    onClick = onGenerateInvite,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.5f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Autorenew,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (effectiveCode == null) R.string.qr_btn_attach_invite else R.string.qr_btn_refresh_code,
                        ),
                        color = glass.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Security notice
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
