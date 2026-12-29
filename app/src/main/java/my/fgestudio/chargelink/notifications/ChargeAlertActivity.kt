package my.fgestudio.chargelink.notifications

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.monitor.MonitorRuntime
import my.fgestudio.chargelink.ui.components.CraftGlassButton
import my.fgestudio.chargelink.ui.components.CraftShimmerButton
import my.fgestudio.chargelink.ui.components.LiquidGlassCard
import my.fgestudio.chargelink.ui.components.magicBorderBeam
import my.fgestudio.chargelink.ui.theme.ChargeLinkTheme
import my.fgestudio.chargelink.ui.theme.LocalGlassPalette

/**
 * High-visibility lockscreen alert activity invoked via `setFullScreenIntent()` ONLY when a
 * threshold, overheat, or test alert arrives while the screen is dark/locked (especially critical
 * on Silent-Mode phones and vibrationless tablets like HONOR Pad).
 *
 * Automatically closes after 45s or immediately when the charging peer unplugs.
 */
class ChargeAlertActivity : ComponentActivity() {
    private var alertTitle by mutableStateOf("")
    private var alertBody by mutableStateOf("")
    private var sourceId by mutableStateOf<String?>(null)
    private var sessionId by mutableStateOf<String?>(null)
    private var notificationId by mutableStateOf(0)
    private var isOverheat by mutableStateOf(false)
    private var includeSilenceActions by mutableStateOf(false)
    private var alertNonce by mutableStateOf(0)
    private var alertReceivedElapsedMs by mutableStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockscreenWindow()
        readExtras(intent)

        setContent {
            ChargeLinkTheme(darkTheme = true) {
                // Auto-dismiss the millisecond the charging peer unplugs (including unplugs during activity startup).
                LaunchedEffect(sourceId, alertNonce) {
                    val activeSource = sourceId
                    if (!activeSource.isNullOrBlank()) {
                        if (MonitorRuntime.wasRecentlyDismissed(activeSource, alertReceivedElapsedMs - 2_000L)) {
                            finishAndRemoveTaskSafely()
                            return@LaunchedEffect
                        }
                        MonitorRuntime.alertDismissEvents
                            .filter { it == activeSource }
                            .collect {
                                finishAndRemoveTaskSafely()
                            }
                    }
                }
                // Auto-release wake screen after 45 seconds (reset whenever a fresher alert arrives via onNewIntent).
                LaunchedEffect(alertNonce) {
                    delay(AUTO_DISMISS_MS)
                    ChargeAlertNotifier.stopAlarmCue()
                    finishAndRemoveTaskSafely()
                }
                LockscreenAlertScreen(
                    title = alertTitle,
                    body = alertBody,
                    isOverheat = isOverheat,
                    includeSilenceActions = includeSilenceActions && !sourceId.isNullOrBlank(),
                    onDismiss = {
                        ChargeAlertNotifier.stopAlarmCue()
                        if (notificationId != 0) {
                            ChargeAlertNotifier.cancel(this, notificationId)
                        }
                        finishAndRemoveTaskSafely()
                    },
                    onSnooze10m = {
                        sourceId?.let { RemoteAlertTracker.snooze(this, it, 10 * 60_000L) }
                        finishAndRemoveTaskSafely()
                    },
                    onMuteCycle = {
                        sourceId?.let { RemoteAlertTracker.muteSession(this, it, sessionId) }
                        finishAndRemoveTaskSafely()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readExtras(intent)
    }

    override fun onDestroy() {
        if (!isChangingConfigurations) {
            ChargeAlertNotifier.stopAlarmCue()
        }
        super.onDestroy()
    }

    private fun readExtras(intent: Intent?) {
        if (intent == null) return
        alertTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        alertBody = intent.getStringExtra(EXTRA_BODY).orEmpty()
        sourceId = intent.getStringExtra(EXTRA_SOURCE_ID)
        sessionId = intent.getStringExtra(EXTRA_SESSION_ID)
        notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        isOverheat = intent.getBooleanExtra(EXTRA_IS_OVERHEAT, false)
        includeSilenceActions = intent.getBooleanExtra(EXTRA_INCLUDE_ACTIONS, false)
        alertReceivedElapsedMs = android.os.SystemClock.elapsedRealtime()
        alertNonce += 1
    }

    private fun configureLockscreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun finishAndRemoveTaskSafely() {
        if (!isFinishing) {
            runCatching { finishAndRemoveTask() }.onFailure { finish() }
        }
    }

    companion object {
        const val EXTRA_TITLE = "extra_alert_title"
        const val EXTRA_BODY = "extra_alert_body"
        const val EXTRA_SOURCE_ID = "extra_alert_source_id"
        const val EXTRA_SESSION_ID = "extra_alert_session_id"
        const val EXTRA_NOTIFICATION_ID = "extra_alert_notif_id"
        const val EXTRA_IS_OVERHEAT = "extra_alert_overheat"
        const val EXTRA_INCLUDE_ACTIONS = "extra_alert_include_actions"
        private const val AUTO_DISMISS_MS = 45_000L
    }
}

@Composable
private fun LockscreenAlertScreen(
    title: String,
    body: String,
    isOverheat: Boolean,
    includeSilenceActions: Boolean,
    onDismiss: () -> Unit,
    onSnooze10m: () -> Unit,
    onMuteCycle: () -> Unit,
) {
    val glass = LocalGlassPalette.current
    val accent = if (isOverheat) glass.danger else glass.warning
    val surfaceTint = if (isOverheat) glass.dangerSurface else glass.warningSurface

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF060B10),
                        if (isOverheat) Color(0xFF1F0C0F) else Color(0xFF1A1508),
                        Color(0xFF05080D),
                    ),
                ),
            )
            .systemBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassCard(
            strong = true,
            contentPadding = 24.dp,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .magicBorderBeam(
                    cornerRadius = 26.dp,
                    beamColor = accent,
                    strokeWidth = 2.dp,
                    durationMillis = 2000,
                    active = true,
                ),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(surfaceTint)
                        .border(1.2.dp, accent.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isOverheat) Icons.Rounded.LocalFireDepartment else Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(34.dp),
                    )
                }

                Text(
                    text = stringResource(R.string.app_name),
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                )

                Text(
                    text = title.ifBlank { stringResource(R.string.lockscreen_alert_fallback_title) },
                    color = glass.ink,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    lineHeight = 30.sp,
                )

                Text(
                    text = body,
                    color = glass.inkSecondary,
                    fontSize = 14.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 21.sp,
                )

                Spacer(Modifier.height(6.dp))

                CraftShimmerButton(
                    text = stringResource(R.string.lockscreen_alert_btn_dismiss),
                    icon = Icons.Rounded.NotificationsActive,
                    onClick = onDismiss,
                )

                if (includeSilenceActions) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CraftGlassButton(
                            text = stringResource(R.string.alert_action_snooze_10m),
                            accent = glass.ink,
                            borderColor = glass.divider,
                            onClick = onSnooze10m,
                            modifier = Modifier.weight(1f),
                        )
                        CraftGlassButton(
                            text = stringResource(R.string.alert_action_mute_cycle),
                            accent = accent,
                            tintSurface = surfaceTint,
                            borderColor = accent.copy(alpha = 0.45f),
                            onClick = onMuteCycle,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
