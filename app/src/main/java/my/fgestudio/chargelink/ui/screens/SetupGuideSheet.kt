package my.fgestudio.chargelink.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.ui.components.liquidPressable
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

@Composable
fun SetupGuideSheet(
    serverConfigured: Boolean,
    paired: Boolean,
    notificationsReady: Boolean,
    onDismiss: () -> Unit,
    onOpenServerSetup: () -> Unit,
    onOpenOneClickDeploy: () -> Unit = {},
    onOpenDevicesTab: () -> Unit,
    onOpenSettingsTab: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val guideUrl = stringResource(R.string.guide_url)
    var expandedStep by remember {
        mutableIntStateOf(
            when {
                !serverConfigured -> 1
                !paired -> 3
                !notificationsReady -> 4
                else -> 1
            },
        )
    }
    var linkCopied by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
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
                        text = stringResource(R.string.guide_title),
                        color = glass.ink,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.guide_subtitle),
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

            // 10-second plain-language flow summary pill
            val flowShape = RoundedCornerShape(14.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(flowShape)
                    .background(glass.accentContainer)
                    .border(0.85.dp, glass.accent.copy(alpha = 0.28f), flowShape)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(
                    text = stringResource(R.string.guide_flow_hint),
                    color = glass.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.5.sp,
                )
            }

            GuideStepAccordion(
                stepNumber = 1,
                title = stringResource(R.string.guide_step1_title),
                summary = stringResource(R.string.guide_step1_summary),
                done = serverConfigured,
                expanded = expandedStep == 1,
                onToggle = { expandedStep = if (expandedStep == 1) 0 else 1 },
            ) {
                Text(
                    text = stringResource(R.string.guide_step1_detail),
                    color = glass.inkSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.5.sp,
                )
                Button(
                    onClick = {
                        onDismiss()
                        onOpenOneClickDeploy()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    contentPadding = PaddingValues(vertical = 11.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudUpload,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.deploy_btn_entry),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(guideUrl)))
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
                        text = stringResource(R.string.guide_step1_open_doc),
                        color = glass.accent,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("ChargeLink Guide", guideUrl))
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        linkCopied = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.45f)),
                ) {
                    Icon(
                        imageVector = if (linkCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.guide_step1_copy_link),
                        color = glass.accent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (linkCopied) {
                    Text(
                        text = stringResource(R.string.guide_step1_copied),
                        color = glass.accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            GuideStepAccordion(
                stepNumber = 2,
                title = stringResource(R.string.guide_step2_title),
                summary = stringResource(R.string.guide_step2_summary),
                done = serverConfigured,
                expanded = expandedStep == 2,
                onToggle = { expandedStep = if (expandedStep == 2) 0 else 2 },
            ) {
                Text(
                    text = stringResource(R.string.guide_step2_detail),
                    color = glass.inkSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                val urlSampleShape = RoundedCornerShape(11.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(urlSampleShape)
                        .background(glass.chipFill)
                        .border(0.8.dp, glass.divider, urlSampleShape)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "https://charge-link-api.xxxx.workers.dev",
                        color = glass.inkSecondary,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Button(
                    onClick = {
                        onDismiss()
                        onOpenServerSetup()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    contentPadding = PaddingValues(vertical = 11.dp),
                ) {
                    Text(
                        text = stringResource(R.string.guide_step2_action),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            GuideStepAccordion(
                stepNumber = 3,
                title = stringResource(R.string.guide_step3_title),
                summary = stringResource(R.string.guide_step3_summary),
                done = paired,
                expanded = expandedStep == 3,
                onToggle = { expandedStep = if (expandedStep == 3) 0 else 3 },
            ) {
                Text(
                    text = stringResource(R.string.guide_step3_detail),
                    color = glass.inkSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenDevicesTab()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, glass.divider),
                ) {
                    Text(
                        text = stringResource(R.string.guide_step3_action),
                        color = glass.ink,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            GuideStepAccordion(
                stepNumber = 4,
                title = stringResource(R.string.guide_step4_title),
                summary = stringResource(R.string.guide_step4_summary),
                done = notificationsReady,
                expanded = expandedStep == 4,
                onToggle = { expandedStep = if (expandedStep == 4) 0 else 4 },
            ) {
                Text(
                    text = stringResource(R.string.guide_step4_detail),
                    color = glass.inkSecondary,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenSettingsTab()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(13.dp),
                    border = BorderStroke(1.dp, glass.divider),
                ) {
                    Text(
                        text = stringResource(R.string.guide_step4_action),
                        color = glass.ink,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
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
private fun GuideStepAccordion(
    stepNumber: Int,
    title: String,
    summary: String,
    done: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    body: @Composable () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val cardShape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(if (expanded) glass.chipFill else Color.Transparent)
            .border(
                width = 0.85.dp,
                color = if (expanded) glass.accent.copy(alpha = 0.35f) else glass.divider,
                shape = cardShape,
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidPressable(onClick = onToggle, pressedScale = 0.985f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .background(
                        color = if (done) glass.accent else glass.accentContainer,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (done) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (glass.isDark) Color(0xFF041C13) else Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Text(
                        text = "$stepNumber",
                        color = glass.accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = glass.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = summary,
                    color = glass.inkSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = glass.inkSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                body()
            }
        }
    }
}
