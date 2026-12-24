package my.fgestudio.chargelink.ui.screens

import android.content.ClipboardManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.InviteCodeResult
import my.fgestudio.chargelink.data.RemoteDevice
import my.fgestudio.chargelink.ui.components.BentoActionTile
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftShimmerButton
import my.fgestudio.chargelink.ui.components.GlassSectionHeader
import my.fgestudio.chargelink.ui.components.LiquidGlassCard
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.PeerDeviceItem
import my.fgestudio.chargelink.ui.components.StaggeredCraftItem
import my.fgestudio.chargelink.ui.components.glassOutlinedTextFieldColors
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.components.magicBorderBeam
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import java.util.Locale

@Composable
fun DevicesScreen(
    serverConfigured: Boolean,
    firebaseConfigured: Boolean,
    paired: Boolean,
    roomCode: String,
    pairingExpiresAt: Long,
    pairLocked: Boolean,
    activeInvite: InviteCodeResult?,
    maxDevices: Int,
    joinCode: String,
    remoteDevices: List<RemoteDevice>,
    busy: Boolean,
    refreshing: Boolean,
    nowMs: Long,
    animateEntrance: Boolean = true,
    onJoinCodeChange: (String) -> Unit,
    onOpenServerSetup: () -> Unit,
    onOpenOneClickDeploy: () -> Unit,
    onScanQr: () -> Unit,
    onShareQr: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: () -> Unit,
    onGenerateInvite: () -> Unit,
    onCopyCode: (String) -> Unit,
    onRefresh: () -> Unit,
    onSendTestAlert: () -> Unit,
    onRequestLeave: () -> Unit,
    onRequestRemoveDevice: (RemoteDevice) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val context = LocalContext.current

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!serverConfigured) {
            StaggeredCraftItem(index = 0, animate = animateEntrance) {
                LiquidGlassCard(strong = true) {
                    GlassSectionHeader(
                        title = stringResource(R.string.devices_need_server_title),
                        subtitle = stringResource(R.string.devices_need_server_desc),
                        trailing = {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = glass.warning,
                                modifier = Modifier.size(26.dp),
                            )
                        },
                    )
                    CraftShimmerButton(
                        text = stringResource(R.string.deploy_btn_entry),
                        icon = Icons.Rounded.CloudUpload,
                        onClick = onOpenOneClickDeploy,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BentoActionTile(
                            title = stringResource(R.string.bento_scan_qr),
                            icon = Icons.Rounded.QrCodeScanner,
                            accent = glass.accent,
                            onClick = onScanQr,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        BentoActionTile(
                            title = stringResource(R.string.bento_manual_server),
                            icon = Icons.Rounded.Edit,
                            accent = glass.ink,
                            onClick = onOpenServerSetup,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
            return@Column
        }

        val primaryIndex = if (!firebaseConfigured) 1 else 0
        if (!firebaseConfigured) {
            StaggeredCraftItem(index = 0, animate = animateEntrance) {
                LiquidGlassCard(contentPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(glass.accentContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = glass.accent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = stringResource(R.string.devices_direct_mode_banner),
                            color = glass.inkSecondary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (!paired) {
            StaggeredCraftItem(index = primaryIndex, animate = animateEntrance) {
                LiquidGlassCard(strong = true) {
                    GlassSectionHeader(
                        title = stringResource(R.string.pair_title),
                        subtitle = stringResource(R.string.pair_subtitle),
                    )

                    CraftShimmerButton(
                        text = if (busy) stringResource(R.string.common_working) else stringResource(R.string.pair_btn_create),
                        icon = Icons.Rounded.Add,
                        enabled = !busy,
                        loading = busy,
                        onClick = onCreateRoom,
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f), color = glass.divider)
                        Text(
                            text = stringResource(R.string.common_or),
                            color = glass.inkSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                        HorizontalDivider(Modifier.weight(1f), color = glass.divider)
                    }

                    CraftGlassButton(
                        text = stringResource(R.string.qr_btn_scan_pair),
                        icon = Icons.Rounded.QrCodeScanner,
                        accent = glass.accent,
                        tintSurface = glass.accentContainer,
                        borderColor = glass.accent.copy(alpha = 0.45f),
                        enabled = !busy,
                        onClick = onScanQr,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = { raw ->
                            onJoinCodeChange(sanitizeCode(raw))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.pair_input_label)) },
                        placeholder = { Text(stringResource(R.string.pair_input_placeholder)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        shape = RoundedCornerShape(16.dp),
                        colors = glassOutlinedTextFieldColors(),
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                                    val clip = clipboard?.primaryClip
                                    val pasted = if (clip != null && clip.itemCount > 0) {
                                        clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
                                    } else {
                                        ""
                                    }
                                    val cleaned = sanitizeCode(pasted)
                                    if (cleaned.isNotEmpty()) onJoinCodeChange(cleaned)
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = stringResource(R.string.common_paste),
                                    tint = glass.accent,
                                )
                            }
                        },
                    )

                    CraftGlassButton(
                        text = stringResource(R.string.pair_btn_join),
                        icon = Icons.Rounded.Link,
                        accent = glass.accent,
                        borderColor = glass.accent.copy(alpha = 0.45f),
                        enabled = !busy && joinCode.length == 8,
                        onClick = onJoinRoom,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            val totalDevices = remoteDevices.size + 1
            val canAddDevice = totalDevices < maxDevices
            val hasInvite = activeInvite != null
            val initialCodeEligible = remoteDevices.isEmpty() && !pairLocked && roomCode.length == 8
            val displayCode = when {
                hasInvite -> activeInvite!!.inviteCode
                initialCodeEligible -> roomCode
                else -> null
            }
            val codeExpiryMs = when {
                hasInvite -> activeInvite!!.expiresAt
                initialCodeEligible -> pairingExpiresAt
                else -> 0L
            }
            val isCodeExpired = codeExpiryMs > 0L && nowMs >= codeExpiryMs

            StaggeredCraftItem(index = primaryIndex, animate = animateEntrance) {
                LiquidGlassCard(strong = true) {
                    GlassSectionHeader(
                        title = stringResource(R.string.connected_title),
                        subtitle = stringResource(R.string.connected_subtitle),
                        trailing = {
                            LiquidGlassPill(
                                label = stringResource(R.string.connected_device_count, totalDevices, maxDevices),
                                accent = glass.accent,
                                container = glass.accentContainer,
                                showDot = true,
                                pulseDot = remoteDevices.any { it.charging },
                            )
                        },
                    )

                    if (displayCode != null) {
                        val codeBoxShape = RoundedCornerShape(20.dp)
                        val boxTint = if (isCodeExpired) glass.warningSurface else glass.accentContainer
                        val boxBorder = if (isCodeExpired) glass.warning.copy(alpha = 0.5f) else glass.accent.copy(alpha = 0.36f)
                        val formattedCode = if (displayCode.length == 8) {
                            "${displayCode.substring(0, 4)} ${displayCode.substring(4)}"
                        } else {
                            displayCode
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(codeBoxShape)
                                .background(boxTint)
                                .border(0.9.dp, boxBorder, codeBoxShape)
                                .magicBorderBeam(
                                    cornerRadius = 20.dp,
                                    beamColor = glass.accent,
                                    strokeWidth = 1.5.dp,
                                    durationMillis = 3600,
                                    active = !isCodeExpired,
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .liquidPressable(
                                            onClick = { onCopyCode(displayCode) },
                                            enabled = !isCodeExpired,
                                            pressedScale = 0.985f,
                                        ),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = when {
                                                isCodeExpired -> stringResource(R.string.pair_code_expired_hint)
                                                codeExpiryMs > 0L -> stringResource(
                                                    R.string.pair_code_countdown_hint,
                                                    formatCountdownMmSs((codeExpiryMs - nowMs).coerceAtLeast(0L)),
                                                )
                                                else -> stringResource(R.string.initial_code_hint)
                                            },
                                            color = if (isCodeExpired) glass.warning else glass.inkSecondary,
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    AnimatedContent(
                                        targetState = formattedCode,
                                        transitionSpec = {
                                            (fadeIn(tween(180)) + slideInVertically { it / 3 })
                                                .togetherWith(fadeOut(tween(120)) + slideOutVertically { -it / 3 })
                                        },
                                        label = "pairing_code_roll",
                                    ) { code ->
                                        Text(
                                            text = code,
                                            color = if (isCodeExpired) glass.inkSecondary else glass.ink,
                                            fontSize = 25.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontFamily = FontFamily.Monospace,
                                            letterSpacing = 2.2.sp,
                                        )
                                    }
                                }

                                if (!isCodeExpired) {
                                    IconButton(onClick = { onCopyCode(displayCode) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = stringResource(R.string.common_copy),
                                            tint = glass.accent,
                                        )
                                    }
                                }
                            }

                            if (canAddDevice) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isCodeExpired) {
                                        LiquidGlassPill(
                                            label = stringResource(R.string.pair_code_expired_badge),
                                            accent = glass.warning,
                                            container = glass.warning.copy(alpha = 0.16f),
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(
                                                if (isCodeExpired) glass.warning.copy(alpha = 0.22f) else glass.dockLensTop,
                                            )
                                            .border(
                                                width = 0.8.dp,
                                                color = if (isCodeExpired) glass.warning.copy(alpha = 0.6f) else glass.accent.copy(alpha = 0.45f),
                                                shape = CircleShape,
                                            )
                                            .liquidPressable(
                                                onClick = onGenerateInvite,
                                                enabled = !busy,
                                            )
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            if (busy) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(13.dp),
                                                    strokeWidth = 1.8.dp,
                                                    color = if (isCodeExpired) glass.warning else glass.accent,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.Autorenew,
                                                    contentDescription = null,
                                                    tint = if (isCodeExpired) glass.warning else glass.accent,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                            }
                                            Text(
                                                text = stringResource(R.string.pair_btn_refresh_code),
                                                color = if (isCodeExpired) glass.warning else glass.accent,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Avoid duplicating "New Code" when the inline code vault already has a Refresh pill
                    if (displayCode == null && canAddDevice) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Max),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            BentoActionTile(
                                title = stringResource(R.string.bento_share_qr),
                                icon = Icons.Rounded.QrCode2,
                                accent = glass.accent,
                                enabled = !busy,
                                onClick = onShareQr,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                            BentoActionTile(
                                title = stringResource(R.string.bento_add_device),
                                icon = Icons.Rounded.PersonAdd,
                                accent = glass.accent,
                                enabled = !busy,
                                loading = busy,
                                onClick = onGenerateInvite,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        }
                    } else {
                        CraftGlassButton(
                            text = stringResource(R.string.qr_btn_share),
                            icon = Icons.Rounded.QrCode2,
                            accent = glass.accent,
                            borderColor = glass.accent.copy(alpha = 0.38f),
                            enabled = !busy,
                            onClick = onShareQr,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (remoteDevices.isEmpty()) {
                        Text(
                            text = stringResource(R.string.connected_no_peers),
                            color = glass.inkSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.5.sp,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            remoteDevices.forEach { device ->
                                PeerDeviceItem(
                                    device = device,
                                    nowMs = nowMs,
                                    onRemove = if (!busy) {
                                        { onRequestRemoveDevice(device) }
                                    } else null,
                                )
                            }
                        }
                    }

                    // 2-Column Equal-Height Bento Control Row: Refresh Peers + Send Test Alert
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BentoActionTile(
                            title = if (refreshing) {
                                stringResource(R.string.connected_btn_refreshing)
                            } else {
                                stringResource(R.string.connected_btn_refresh)
                            },
                            icon = Icons.Rounded.Refresh,
                            accent = glass.ink,
                            enabled = !busy && !refreshing,
                            loading = refreshing,
                            onClick = onRefresh,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                        BentoActionTile(
                            title = stringResource(R.string.connected_btn_test),
                            icon = Icons.Rounded.NotificationsActive,
                            accent = glass.accent,
                            enabled = !busy && remoteDevices.isNotEmpty(),
                            onClick = onSendTestAlert,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }

                    CraftGlassButton(
                        text = stringResource(R.string.connected_btn_unpair),
                        icon = Icons.Rounded.LinkOff,
                        accent = glass.danger,
                        tintSurface = glass.dangerSurface,
                        borderColor = glass.danger.copy(alpha = 0.42f),
                        enabled = !busy && !refreshing,
                        onClick = onRequestLeave,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun formatCountdownMmSs(remainingMs: Long): String {
    val totalSec = (remainingMs / 1_000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

private fun sanitizeCode(raw: String): String = raw
    .uppercase(Locale.ROOT)
    .filter { it in "23456789ABCDEFGHJKLMNPQRSTUVWXYZ" }
    .take(8)
