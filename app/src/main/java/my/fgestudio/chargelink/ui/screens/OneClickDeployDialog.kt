package my.fgestudio.chargelink.ui.screens

import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Security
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.CloudflareDeployRequest
import my.fgestudio.chargelink.data.CloudflareDeployResult
import my.fgestudio.chargelink.data.CloudflareDeployer
import my.fgestudio.chargelink.data.FirebaseServiceAccount
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

private const val CF_TOKEN_URL = "https://dash.cloudflare.com/profile/api-tokens"

@Composable
fun OneClickDeployDialog(
    initialWorkerName: String,
    initialAccessKey: String,
    onDismiss: () -> Unit,
    onDeployed: (workerUrl: String, accessKey: String, upgraded: Boolean) -> Unit,
) {
    val glass = LocalGlassPalette.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var apiToken by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var workerName by remember { mutableStateOf(initialWorkerName.ifBlank { "charge-link-api" }) }
    var accessKey by remember { mutableStateOf(initialAccessKey) }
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

    Dialog(
        onDismissRequest = { cancelAndDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp)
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.deploy_dialog_title),
                        color = glass.ink,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.deploy_dialog_subtitle),
                        color = glass.inkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
                IconButton(onClick = { if (!deploying) onDismiss() }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.common_cancel),
                        tint = glass.inkSecondary,
                    )
                }
            }

            // Token creation shortcut
            OutlinedButton(
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(CF_TOKEN_URL)))
                    }
                },
                enabled = !deploying,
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
                    text = stringResource(R.string.deploy_btn_get_token),
                    color = glass.accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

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
                trailingIcon = {
                    Row {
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

            // Optional Firebase Service Account JSON picker
            OutlinedButton(
                onClick = { jsonPicker.launch(arrayOf("application/json", "*/*")) },
                enabled = !deploying,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(13.dp),
                border = BorderStroke(
                    1.dp,
                    if (firebaseAccount != null) glass.accent.copy(alpha = 0.55f) else glass.divider,
                ),
            ) {
                Icon(
                    imageVector = if (firebaseAccount != null) Icons.Rounded.CheckCircle else Icons.Rounded.FileOpen,
                    contentDescription = null,
                    tint = if (firebaseAccount != null) glass.accent else glass.inkSecondary,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (firebaseAccount != null) {
                        stringResource(R.string.deploy_firebase_loaded, firebaseAccount!!.projectId)
                    } else {
                        stringResource(R.string.deploy_btn_pick_firebase)
                    },
                    color = if (firebaseAccount != null) glass.accent else glass.ink,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            if (firebaseFileError != null) {
                Text(
                    text = firebaseFileError!!,
                    color = glass.danger,
                    fontSize = 11.5.sp,
                )
            }

            // Privacy guarantee pill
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
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = { cancelAndDismiss() },
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (deploying) return@Button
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
                                    ),
                                    onProgress = { msg -> progressText = msg },
                                )
                                when (result) {
                                    is CloudflareDeployResult.Success -> {
                                        progressText = null
                                        val effectiveKey = accessKey.trim().ifEmpty { if (result.upgraded) initialAccessKey else "" }
                                        onDeployed(result.workerUrl, effectiveKey, result.upgraded)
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
                    enabled = !deploying && apiToken.trim().length >= 16,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = stringResource(if (deploying) R.string.deploy_btn_working else R.string.deploy_btn_start),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
