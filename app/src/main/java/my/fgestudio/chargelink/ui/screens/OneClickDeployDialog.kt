package my.fgestudio.chargelink.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.CloudflareDeployRequest
import my.fgestudio.chargelink.data.CloudflareDeployResult
import my.fgestudio.chargelink.data.CloudflareDeployer
import my.fgestudio.chargelink.data.FirebaseServiceAccount
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftShimmerButton
import my.fgestudio.chargelink.ui.components.LiquidGlassDialog
import my.fgestudio.chargelink.ui.components.glassOutlinedTextFieldColors
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.readClipboardText
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

private const val CF_TOKEN_URL = "https://dash.cloudflare.com/profile/api-tokens"

@Composable
fun OneClickDeployDialog(
    initialWorkerName: String,
    initialAccessKey: String,
    onDismiss: () -> Unit,
    onDeployed: (workerUrl: String, accessKey: String, upgraded: Boolean, webhookConfigured: Boolean) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var apiToken by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var workerName by remember { mutableStateOf(initialWorkerName.ifBlank { "charge-link-api" }) }
    var accessKey by remember { mutableStateOf(initialAccessKey) }
    var webhookExpanded by remember { mutableStateOf(false) }
    var webhookUrl by remember { mutableStateOf("") }
    var webhookSecret by remember { mutableStateOf("") }
    var firebaseAccount by remember { mutableStateOf<FirebaseServiceAccount?>(null) }
    var firebaseFileError by remember { mutableStateOf<String?>(null) }
    var deploying by remember { mutableStateOf(false) }
    var deployJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var progressText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun cancelAndDismiss() {
        deployJob?.cancel()
        deployJob = null
        deploying = false
        progressText = null
        onDismiss()
    }

    val jsonPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        val parsed = raw?.let { CloudflareDeployer.parseFirebaseServiceAccountJson(it) }
        if (parsed != null) {
            firebaseAccount = parsed
            firebaseFileError = null
        } else {
            firebaseAccount = null
            firebaseFileError = context.getString(R.string.deploy_firebase_json_invalid)
        }
    }

    LiquidGlassDialog(
        title = stringResource(R.string.deploy_dialog_title),
        subtitle = stringResource(R.string.deploy_dialog_subtitle),
        onDismiss = { cancelAndDismiss() },
        modifier = Modifier.imePadding(),
    ) {
        CraftGlassButton(
            text = stringResource(R.string.deploy_btn_get_token),
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            accent = glass.accent,
            borderColor = glass.accent.copy(alpha = 0.45f),
            enabled = !deploying,
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CF_TOKEN_URL)))
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            text = stringResource(R.string.deploy_token_tip),
            color = glass.inkSecondary,
            fontSize = 11.5.sp,
            lineHeight = 16.5.sp,
        )

        OutlinedTextField(
            value = apiToken,
            onValueChange = {
                apiToken = it
                errorText = null
            },
            enabled = !deploying,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.deploy_token_label)) },
            placeholder = { Text(stringResource(R.string.deploy_token_placeholder)) },
            singleLine = true,
            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
            shape = RoundedCornerShape(14.dp),
            colors = glassOutlinedTextFieldColors(),
            trailingIcon = {
                Row {
                    IconButton(
                        onClick = {
                            val pasted = readClipboardText(context)
                            if (pasted.isNotEmpty()) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                apiToken = pasted
                                errorText = null
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = stringResource(R.string.common_paste),
                            tint = glass.accent,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(onClick = { showToken = !showToken }) {
                        Icon(
                            imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = glass.inkSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            },
        )

        OutlinedTextField(
            value = workerName,
            onValueChange = { workerName = it },
            enabled = !deploying,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.deploy_worker_name_label)) },
            placeholder = { Text("charge-link-api") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = glassOutlinedTextFieldColors(),
            supportingText = { Text(stringResource(R.string.deploy_worker_name_hint)) },
        )

        OutlinedTextField(
            value = accessKey,
            onValueChange = { accessKey = it },
            enabled = !deploying,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.deploy_access_key_label)) },
            placeholder = { Text(stringResource(R.string.deploy_access_key_placeholder)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = glassOutlinedTextFieldColors(),
            trailingIcon = {
                IconButton(
                    enabled = !deploying,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        accessKey = CloudflareDeployer.generateRandomAccessKey()
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = stringResource(R.string.deploy_btn_gen_key),
                        tint = glass.accent,
                    )
                }
            },
        )

        CraftGlassButton(
            text = if (firebaseAccount != null) {
                stringResource(R.string.deploy_firebase_loaded, firebaseAccount!!.projectId)
            } else {
                stringResource(R.string.deploy_btn_pick_firebase)
            },
            icon = if (firebaseAccount != null) Icons.Rounded.CheckCircle else Icons.Rounded.FileOpen,
            accent = if (firebaseAccount != null) glass.accent else glass.ink,
            borderColor = if (firebaseAccount != null) glass.accent.copy(alpha = 0.55f) else glass.divider,
            enabled = !deploying,
            onClick = { jsonPicker.launch(arrayOf("application/json", "*/*")) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (firebaseFileError != null) {
            Text(
                text = firebaseFileError!!,
                color = glass.danger,
                fontSize = 11.5.sp,
            )
        }

        // Expandable optional Smart-Plug Webhook configuration (preserved automatically if left blank on upgrade)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(glass.chipFill)
                .liquidPressable(onClick = { webhookExpanded = !webhookExpanded }, enabled = !deploying)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Power,
                contentDescription = null,
                tint = glass.accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.deploy_webhook_section_title),
                color = glass.ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (webhookExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = glass.inkSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        AnimatedVisibility(visible = webhookExpanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = webhookUrl,
                    onValueChange = {
                        webhookUrl = it
                        errorText = null
                    },
                    enabled = !deploying,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.deploy_webhook_url_label)) },
                    placeholder = { Text("https://ha.example.com/api/webhook/...") },
                    singleLine = true,
                    isError = webhookUrl.isNotBlank() && !CloudflareDeployer.isValidWebhookUrl(webhookUrl),
                    shape = RoundedCornerShape(14.dp),
                    colors = glassOutlinedTextFieldColors(),
                    supportingText = { Text(stringResource(R.string.deploy_webhook_hint)) },
                )
                OutlinedTextField(
                    value = webhookSecret,
                    onValueChange = { webhookSecret = it },
                    enabled = !deploying,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.deploy_webhook_secret_label)) },
                    placeholder = { Text(stringResource(R.string.deploy_webhook_secret_placeholder)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = glassOutlinedTextFieldColors(),
                )
            }
        }

        val privacyShape = RoundedCornerShape(12.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(privacyShape)
                .background(glass.chipFill)
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = glass.accent,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.deploy_privacy_note),
                color = glass.inkSecondary,
                fontSize = 11.sp,
                lineHeight = 15.5.sp,
            )
        }

        if (progressText != null) {
            val panelShape = RoundedCornerShape(13.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(panelShape)
                    .background(glass.accentContainer)
                    .padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = glass.accent,
                )
                Text(
                    text = progressText!!,
                    color = glass.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (errorText != null) {
            val panelShape = RoundedCornerShape(13.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(panelShape)
                    .background(glass.dangerSurface)
                    .padding(11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = glass.danger,
                    modifier = Modifier.size(17.dp),
                )
                Text(
                    text = errorText!!,
                    color = glass.danger,
                    fontSize = 12.sp,
                    lineHeight = 16.5.sp,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CraftGlassButton(
                text = stringResource(R.string.common_cancel),
                onClick = { cancelAndDismiss() },
                modifier = Modifier.weight(0.8f),
            )
            CraftShimmerButton(
                text = stringResource(if (deploying) R.string.deploy_btn_working else R.string.deploy_btn_start),
                icon = Icons.Rounded.CloudUpload,
                enabled = !deploying &&
                    apiToken.trim().length >= 16 &&
                    (webhookUrl.isBlank() || CloudflareDeployer.isValidWebhookUrl(webhookUrl)),
                loading = deploying,
                shimmer = false,
                onClick = {
                    if (deploying) return@CraftShimmerButton
                    deploying = true
                    errorText = null
                    progressText = context.getString(R.string.deploy_starting)
                    deployJob = scope.launch {
                        try {
                            val result = CloudflareDeployer.deployFromAssets(
                                context = context,
                                request = CloudflareDeployRequest(
                                    apiToken = apiToken,
                                    workerName = workerName,
                                    accessKey = accessKey,
                                    firebaseAccount = firebaseAccount,
                                    webhookUrl = webhookUrl,
                                    webhookSecret = webhookSecret,
                                ),
                                onProgress = { msg -> progressText = msg },
                            )
                            when (result) {
                                is CloudflareDeployResult.Success -> {
                                    progressText = null
                                    val effectiveKey = accessKey.trim().ifEmpty { if (result.upgraded) initialAccessKey else "" }
                                    onDeployed(result.workerUrl, effectiveKey, result.upgraded, result.webhookConfigured)
                                }
                                is CloudflareDeployResult.Error -> {
                                    progressText = null
                                    errorText = result.message
                                }
                            }
                        } finally {
                            deploying = false
                            deployJob = null
                        }
                    }
                },
                modifier = Modifier.weight(1.2f),
            )
        }
    }
}
