package my.fgestudio.chargelink.ui.screens

import android.content.ClipboardManager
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.InviteCodeResult
import my.fgestudio.chargelink.data.RemoteDevice
import my.fgestudio.chargelink.ui.components.GlassSectionHeader
import my.fgestudio.chargelink.ui.components.LiquidGlassCard
import my.fgestudio.chargelink.ui.components.LiquidGlassPill
import my.fgestudio.chargelink.ui.components.PeerDeviceItem
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette
import java.util.Locale

@Composable
fun DevicesScreen(
    serverConfigured: Boolean,
    firebaseConfigured: Boolean,
    paired: Boolean,
    roomCode: String,
    activeInvite: InviteCodeResult?,
    maxDevices: Int,
    joinCode: String,
    remoteDevices: List<RemoteDevice>,
    busy: Boolean,
    refreshing: Boolean,
    nowMs: Long,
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

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (!serverConfigured) {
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
                Button(
                    onClick = onOpenOneClickDeploy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    Text(stringResource(R.string.deploy_btn_entry), fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onScanQr,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(vertical = 13.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.qr_btn_scan),
                        color = glass.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = onOpenServerSetup,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, glass.divider),
                    contentPadding = PaddingValues(vertical = 13.dp),
                ) {
                    Text(
                        text = stringResource(R.string.setup_banner_action),
                        color = glass.ink,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            return@Column
        }

        if (!firebaseConfigured) {
            LiquidGlassCard {
                Text(
                    text = stringResource(R.string.devices_direct_mode_banner),
                    color = glass.accent,
                    fontSize = 12.5.sp,
                    lineHeight = 18.5.sp,
                )
            }
        }

        if (!paired) {
            LiquidGlassCard(strong = true) {
                GlassSectionHeader(
                    title = stringResource(R.string.pair_title),
                    subtitle = stringResource(R.string.pair_subtitle),
                )

                Button(
                    onClick = onCreateRoom,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(vertical = 15.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (busy) stringResource(R.string.common_working) else stringResource(R.string.pair_btn_create),
                        fontWeight = FontWeight.SemiBold,
                    )
                }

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

                OutlinedButton(
                    onClick = onScanQr,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(vertical = 13.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCodeScanner,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.qr_btn_scan_pair),
                        color = glass.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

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

                OutlinedButton(
                    onClick = onJoinRoom,
                    enabled = !busy && joinCode.length == 8,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(vertical = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.pair_btn_join),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        } else {
            val totalDevices = remoteDevices.size + 1
            val inviteValid = activeInvite != null && activeInvite.expiresAt > nowMs
            val displayCode = when {
                inviteValid -> activeInvite!!.inviteCode
                remoteDevices.isEmpty() -> roomCode
                else -> null
            }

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
                        )
                    },
                )

                if (displayCode != null) {
                    val codeBoxShape = RoundedCornerShape(18.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(codeBoxShape)
                            .background(glass.accentContainer)
                            .border(1.dp, glass.accent.copy(alpha = 0.4f), codeBoxShape)
                            .liquidPressable(onClick = { onCopyCode(displayCode) })
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (inviteValid) {
                                    val minsLeft = (((activeInvite!!.expiresAt - nowMs) / 60_000L) + 1L).coerceAtLeast(1L)
                                    stringResource(R.string.invite_code_hint, minsLeft)
                                } else {
                                    stringResource(R.string.initial_code_hint)
                                },
                                color = glass.inkSecondary,
                                fontSize = 11.5.sp,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = displayCode,
                                color = glass.ink,
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 3.sp,
                            )
                        }
                        IconButton(onClick = { onCopyCode(displayCode) }) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.common_copy),
                                tint = glass.accent,
                            )
                        }
                    }
                } else if (totalDevices < maxDevices) {
                    OutlinedButton(
                        onClick = onGenerateInvite,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.45f)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            tint = glass.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.connected_btn_add_device),
                            color = glass.accent,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // 3-second QR clone & pair shortcut for adding Phone B (Android or iOS)
                OutlinedButton(
                    onClick = onShareQr,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.42f)),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.qr_btn_share),
                        color = glass.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (remoteDevices.isEmpty()) {
                    Text(
                        text = stringResource(R.string.connected_no_peers),
                        color = glass.inkSecondary,
                        fontSize = 13.5.sp,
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !busy && !refreshing,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, glass.divider),
                        contentPadding = PaddingValues(vertical = 13.dp),
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = glass.accent,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.connected_btn_refreshing), color = glass.ink)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = glass.ink,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.connected_btn_refresh), color = glass.ink)
                        }
                    }

                    Button(
                        onClick = onSendTestAlert,
                        enabled = !busy && remoteDevices.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(vertical = 13.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.connected_btn_test),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                OutlinedButton(
                    onClick = onRequestLeave,
                    enabled = !busy && !refreshing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, glass.danger.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = glass.danger),
                ) {
                    Icon(Icons.Rounded.LinkOff, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.connected_btn_unpair), fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

private fun sanitizeCode(raw: String): String = raw
    .uppercase(Locale.ROOT)
    .filter { it in "23456789ABCDEFGHJKLMNPQRSTUVWXYZ" }
    .take(8)
