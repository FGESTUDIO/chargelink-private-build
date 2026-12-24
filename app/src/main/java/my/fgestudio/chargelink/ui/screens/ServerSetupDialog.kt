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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.HealthStatus
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.localizeApiError
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

@Composable
fun ServerSetupDialog(
    initialUrl: String,
    initialAccessKey: String,
    onDismiss: () -> Unit,
    onOpenGuide: () -> Unit = {},
    onScanQr: () -> Unit = {},
    onOpenOneClickDeploy: () -> Unit = {},
    onSave: (url: String, accessKey: String) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var urlInput by remember { mutableStateOf(initialUrl) }
    var keyInput by remember { mutableStateOf(initialAccessKey) }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var healthResult by remember { mutableStateOf<HealthStatus?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val normalizedUrl = AppPreferences.normalizeBackendUrl(urlInput)
    val urlValid = AppPreferences.isValidBackendUrl(normalizedUrl)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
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
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(glass.glassBorderStart, glass.glassBorderMid, glass.glassBorderEnd),
                    ),
                    shape = shape,
                )
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(R.string.server_dialog_title),
                color = glass.ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.server_dialog_desc),
                color = glass.inkSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )

            // Beginner-friendly zero-code guide banner inside dialog
            val guideChipShape = RoundedCornerShape(14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(guideChipShape)
                    .background(glass.accentContainer)
                    .border(0.8.dp, glass.accent.copy(alpha = 0.35f), guideChipShape)
                    .liquidPressable(
                        onClick = {
                            onDismiss()
                            onOpenGuide()
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = null,
                    tint = glass.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.server_need_help_guide),
                    color = glass.accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }

            // In-app 1-click deploy or upgrade Worker shortcut
            Button(
                onClick = {
                    onDismiss()
                    onOpenOneClickDeploy()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(vertical = 11.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudUpload,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.deploy_btn_entry),
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // 3-second QR setup shortcut (scan from another phone or PC helper)
            OutlinedButton(
                onClick = {
                    onDismiss()
                    onScanQr()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.55f)),
                contentPadding = PaddingValues(vertical = 11.dp),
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

            OutlinedTextField(
                value = urlInput,
                onValueChange = {
                    urlInput = it
                    healthResult = null
                    errorText = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.server_url_label)) },
                placeholder = { Text("https://charge-link-api.your-name.workers.dev") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(14.dp),
                isError = urlInput.isNotBlank() && !urlValid,
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            val clip = cm?.primaryClip
                            val pasted = if (clip != null && clip.itemCount > 0) {
                                clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
                            } else {
                                ""
                            }
                            if (pasted.isNotEmpty()) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                urlInput = pasted
                                healthResult = null
                                errorText = null
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.common_paste),
                            tint = glass.accent,
                        )
                    }
                },
                supportingText = if (urlInput.isNotBlank() && !urlValid) {
                    { Text(stringResource(R.string.server_url_https_only)) }
                } else null,
            )

            OutlinedTextField(
                value = keyInput,
                onValueChange = { keyInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.server_key_label)) },
                placeholder = { Text(stringResource(R.string.server_key_placeholder)) },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                        )
                    }
                },
                shape = RoundedCornerShape(14.dp),
            )

            if (healthResult != null) {
                val h = healthResult!!
                val panelShape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(panelShape)
                        .background(if (h.firebaseConfigured) glass.accentContainer else glass.warningSurface)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (h.firebaseConfigured) glass.accent else glass.warning,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.server_test_ok, h.protocolVersion),
                            color = if (h.firebaseConfigured) glass.accent else glass.warning,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                    }
                    if (!h.firebaseConfigured) {
                        Text(
                            text = stringResource(R.string.server_test_firebase_warn),
                            color = glass.warning,
                            fontSize = 12.sp,
                        )
                    }
                    if (h.accessKeyRequired && keyInput.trim().isBlank()) {
                        Text(
                            text = stringResource(R.string.server_test_key_warn),
                            color = glass.warning,
                            fontSize = 12.sp,
                        )
                    } else if (!h.accessKeyRequired) {
                        Text(
                            text = stringResource(R.string.server_test_key_recommend),
                            color = glass.inkSecondary,
                            fontSize = 11.5.sp,
                        )
                    }
                }
            }

            if (errorText != null) {
                val panelShape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(panelShape)
                        .background(glass.dangerSurface)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = glass.danger,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = errorText!!,
                        color = glass.danger,
                        fontSize = 12.5.sp,
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    if (!urlValid || testing) return@OutlinedButton
                    testing = true
                    healthResult = null
                    errorText = null
                    scope.launch {
                        when (val res = BackendClient(normalizedUrl, keyInput.trim()).checkHealth()) {
                            is ApiResult.Success -> {
                                if (res.value.ok) {
                                    healthResult = res.value
                                } else {
                                    errorText = context.getString(R.string.server_test_invalid_response)
                                }
                            }
                            is ApiResult.Error -> errorText = localizeApiError(context, res)
                        }
                        testing = false
                    }
                },
                enabled = urlValid && !testing,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.5f)),
            ) {
                if (testing) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.server_btn_testing))
                } else {
                    Text(stringResource(R.string.server_btn_test))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.common_cancel))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onSave(normalizedUrl, keyInput.trim()) },
                    enabled = urlValid,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 11.dp),
                ) {
                    Text(stringResource(R.string.common_save), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
