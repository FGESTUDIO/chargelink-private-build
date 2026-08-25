package my.fgestudio.chargelink

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.PushTokenRegistrar
import my.fgestudio.chargelink.monitor.MonitorController
import my.fgestudio.chargelink.ui.ChargeLinkScreen
import my.fgestudio.chargelink.ui.ChargeLinkTheme

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = AppPreferences(this)

        setContent {
            ChargeLinkTheme {
                ChargeLinkScreen(preferences)
            }
        }

        askNotificationPermission()
        if (preferences.monitorEnabled) {
            runCatching { MonitorController.start(this) }
        }
    }

    override fun onResume() {
        super.onResume()
        val preferences = AppPreferences(this)
        if (preferences.monitorEnabled) {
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
