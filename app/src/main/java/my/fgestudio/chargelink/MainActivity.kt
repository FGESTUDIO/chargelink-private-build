package my.fgestudio.chargelink

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.monitor.MonitorController
import my.fgestudio.chargelink.notifications.ChargeAlertNotifier
import my.fgestudio.chargelink.ui.ChargeLinkApp
import my.fgestudio.chargelink.ui.theme.ChargeLinkTheme

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val preferences = AppPreferences(this)
        var themeMode by mutableStateOf(preferences.themeMode)
        var screenShieldEnabled by mutableStateOf(preferences.screenShieldEnabled)

        setContent {
            val useDark = when (themeMode) {
                AppPreferences.THEME_DARK -> true
                AppPreferences.THEME_LIGHT -> false
                else -> isSystemInDarkTheme()
            }
            SideEffect {
                if (screenShieldEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                enableEdgeToEdge(
                    statusBarStyle = if (useDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                    navigationBarStyle = if (useDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                )
            }
            ChargeLinkTheme(darkTheme = useDark) {
                ChargeLinkApp(
                    preferences = preferences,
                    themeMode = themeMode,
                    onThemeModeChange = { next ->
                        themeMode = next
                        preferences.themeMode = next
                    },
                    screenShieldEnabled = screenShieldEnabled,
                    onScreenShieldChange = { enabled ->
                        screenShieldEnabled = enabled
                        preferences.screenShieldEnabled = enabled
                    },
                )
            }
        }

        askNotificationPermission()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        ChargeAlertNotifier.stopAlarmCue()
    }

    override fun onResume() {
        super.onResume()
        ChargeAlertNotifier.stopAlarmCue()
        val preferences = AppPreferences(this)
        if (preferences.monitorEnabled && preferences.isPaired && preferences.isBackendConfigured) {
            runCatching { MonitorController.start(this) }
        }
        PushTokenRegistrar.refresh(this)
    }

    private fun askNotificationPermission() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
