package my.fgestudio.chargelink.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BackendClient
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.monitor.DiagnosticLevel
import my.fgestudio.chargelink.monitor.MonitorController
import my.fgestudio.chargelink.monitor.MonitorRuntime
import my.fgestudio.chargelink.monitor.WatchdogAlarmReceiver
import my.fgestudio.chargelink.ui.format.TelemetryFormatters

/**
 * Native Android Quick Settings Tile allowing 1-tap pause/resume of anti-overcharge monitoring
 * directly from the system control center without opening the app.
 */
class ChargeLinkTileService : TileService() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        MonitorRuntime.recordEvent("TILE", DiagnosticLevel.WARN, "Tile error: ${throwable.javaClass.simpleName}")
    }
    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { handleToggle() }
        } else {
            handleToggle()
        }
    }

    private fun handleToggle() {
        val prefs = AppPreferences(this)
        if (!prefs.isPaired || !prefs.isBackendConfigured) {
            openApp()
            return
        }
        val nextEnabled = !prefs.monitorEnabled
        prefs.monitorEnabled = nextEnabled
        if (nextEnabled) {
            val started = runCatching { MonitorController.start(this, refreshConfig = true) }.isSuccess
            if (!started) {
                // Android 12+ may restrict FGS launch if battery exemption is not yet granted:
                // arm watchdog and foreground the app so monitoring starts cleanly.
                WatchdogAlarmReceiver.schedule(this, 45_000L)
                openApp()
            }
        } else {
            val wasRunning = MonitorRuntime.running
            prefs.endChargingSession()
            MonitorController.stopGracefully(this)
            if (!wasRunning) {
                // Service wasn't running to flush stop state; upload charging=false directly.
                val appCtx = applicationContext
                val appPrefs = AppPreferences(appCtx)
                val raw = BatteryReader.read(appCtx).copy(charging = false, powerWatts = null)
                tileScope.launch {
                    val stopped = appPrefs.pendingStoppedSessions
                    MonitorRuntime.syncMutex.withLock {
                        if (!appPrefs.monitorEnabled && appPrefs.isPaired && appPrefs.isBackendConfigured) {
                            runCatching {
                                BackendClient.from(appPrefs, requestTimeoutMs = 6_000).updateDevice(
                                    preferences = appPrefs,
                                    battery = raw,
                                    stoppedSessions = stopped,
                                )
                            }
                        }
                    }
                }
            }
        }
        ChargeLinkWidgetProvider.refreshFromRuntime(this)
        MonitorRuntime.requestUiRefresh()
        refreshTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                9002,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            runCatching { startActivityAndCollapse(pi) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { startActivityAndCollapse(intent) }
        }
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val prefs = AppPreferences(this)
        val rawBattery = BatteryReader.read(this)
        val battery = if (MonitorRuntime.isInDisconnectGuard()) {
            rawBattery.copy(charging = false, powerWatts = null)
        } else {
            rawBattery
        }
        val ready = prefs.isPaired && prefs.isBackendConfigured
        tile.label = getString(R.string.qs_tile_label)
        tile.state = when {
            !ready -> Tile.STATE_INACTIVE
            prefs.monitorEnabled -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val watts = battery.powerWatts
            tile.subtitle = when {
                !ready -> getString(R.string.qs_tile_setup_needed)
                !prefs.monitorEnabled -> getString(R.string.qs_tile_paused)
                battery.charging && watts != null && watts >= 1.0f -> getString(
                    R.string.qs_tile_charging_watts,
                    battery.level,
                    prefs.threshold,
                    TelemetryFormatters.formatWatts(watts, decimals = 0),
                )
                else -> getString(R.string.qs_tile_active_sub, battery.level, prefs.threshold)
            }
        }
        runCatching { tile.updateTile() }
    }

    companion object {
        fun requestSync(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, ChargeLinkTileService::class.java),
                )
            }
        }
    }
}
