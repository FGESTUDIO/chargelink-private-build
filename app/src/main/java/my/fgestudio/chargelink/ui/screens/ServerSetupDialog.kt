package my.fgestudio.chargelink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.ApiResult
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.HealthStatus
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftShimmerButton
import my.fgestudio.chargelink.ui.components.LiquidGlassDialog
import my.fgestudio.chargelink.ui.components.glassOutlinedTextFieldColors
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.localizeApiError
import my.fgestudio.chargelink.ui.readClipboardText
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

    LiquidGlassDialog(
        title = stringResource(R.string.server_dialog_title),
        subtitle = stringResource(R.string.server_dialog_desc),
        onDismiss = onDismiss,
        modifier = Modifier.imePadding(),
    ) {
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

        CraftShimmerButton(
            text = stringResource(R.string.deploy_btn_entry),
            icon = Icons.Rounded.CloudUpload,
            shimmer = false,
            onClick = {
                onDismiss()
                onOpenOneClickDeploy()
            },
        )

        CraftGlassButton(
            text = stringResource(R.string.qr_btn_scan),
            icon = Icons.Rounded.QrCodeScanner,
            accent = glass.accent,
            borderColor = glass.accent.copy(alpha = 0.45f),
            onClick = {
                onDismiss()
                onScanQr()
            },
            modifier = Modifier.fillMaxWidth(),
        )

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
            colors = glassOutlinedTextFieldColors(),
            isError = urlInput.isNotBlank() && !urlValid,
            trailingIcon = {
                IconButton(
                    onClick = {
                        val pasted = readClipboardText(context)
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
                        tint = glass.inkSecondary,
                    )
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = glassOutlinedTextFieldColors(),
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
                if (h.webhookConfigured) {
                    Text(
                        text = stringResource(R.string.server_test_webhook_active),
                        color = glass.accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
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

        CraftGlassButton(
            text = stringResource(if (testing) R.string.server_btn_testing else R.string.server_btn_test),
            icon = Icons.Rounded.WifiFind,
            accent = glass.accent,
            borderColor = glass.accent.copy(alpha = 0.45f),
            enabled = urlValid && !testing,
            loading = testing,
            onClick = {
                if (!urlValid || testing) return@CraftGlassButton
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
            modifier = Modifier.fillMaxWidth(),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CraftGlassButton(
                text = stringResource(R.string.common_cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(0.9f),
            )
            CraftShimmerButton(
                text = stringResource(R.string.common_save),
                icon = Icons.Rounded.Check,
                enabled = urlValid,
                shimmer = false,
                onClick = { onSave(normalizedUrl, keyInput.trim()) },
                modifier = Modifier.weight(1.1f),
            )
        }
    }
}
