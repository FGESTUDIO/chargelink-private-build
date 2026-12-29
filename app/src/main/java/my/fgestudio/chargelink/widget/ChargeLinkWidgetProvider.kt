package my.fgestudio.chargelink.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import my.fgestudio.chargelink.MainActivity
import my.fgestudio.chargelink.R
import my.fgestudio.chargelink.data.AppPreferences
import my.fgestudio.chargelink.data.BatteryReader
import my.fgestudio.chargelink.data.RemoteDevice
import my.fgestudio.chargelink.monitor.MonitorRuntime
import my.fgestudio.chargelink.ui.format.TelemetryFormatters
import org.json.JSONObject

/**
 * Zero-drain Home-Screen Live Glance widget.
 * Never schedules its own network polling (`updatePeriodMillis="0"`); instead, it re-renders
 * instantaneously whenever [MonitorRuntime] records a battery change or room status refresh,
 * and persists a lightweight JSON snapshot so it survives process death cleanly.
 */
class ChargeLinkWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snapshot = readSnapshot(context) ?: buildLiveSnapshot(context)
        for (widgetId in appWidgetIds) {
            appWidgetManager.updateAppWidget(widgetId, buildRemoteViews(context, snapshot))
        }
    }

    data class WidgetSnapshot(
        val localName: String,
        val localLevel: Int,
        val localCharging: Boolean,
        val localThreshold: Int,
        val localEtaMinutes: Int?,
        val localTempC: Float?,
        val localPowerW: Float?,
        val monitorEnabled: Boolean,
        val overheatThresholdC: Int,
        val paired: Boolean,
        val peerName: String?,
        val peerLevel: Int?,
        val peerCharging: Boolean,
        val peerThreshold: Int,
        val peerEtaMinutes: Int?,
        val peerTempC: Float?,
        val peerPowerW: Float?,
        val peerCount: Int,
    )

    companion object {
        private const val PREFS_NAME = "chargelink_widget_snapshot"
        private const val KEY_JSON = "snapshot_v1"

        fun refreshFromRuntime(context: Context) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(appCtx, ChargeLinkWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val snapshot = buildLiveSnapshot(appCtx)
            saveSnapshot(appCtx, snapshot)
            val views = buildRemoteViews(appCtx, snapshot)
            for (id in ids) {
                runCatching { manager.updateAppWidget(id, views) }
            }
        }

        private fun buildLiveSnapshot(context: Context): WidgetSnapshot {
            val prefs = AppPreferences(context)
            val battery = MonitorRuntime.lastKnownBattery ?: BatteryReader.read(context)
            val room = MonitorRuntime.latestRoomStatus.value?.status
            val peers = room?.devices?.filter { it.id != prefs.deviceId }.orEmpty()
            val primaryPeer: RemoteDevice? = peers.maxWithOrNull(
                compareBy<RemoteDevice>(
                    { it.charging && it.batteryLevel >= it.threshold },
                    { it.charging },
                    { it.lastSeen },
                ),
            )
            return WidgetSnapshot(
                localName = prefs.deviceName,
                localLevel = battery.level,
                localCharging = battery.charging,
                localThreshold = prefs.threshold,
                localEtaMinutes = MonitorRuntime.localEtaMinutes.value,
                localTempC = battery.temperatureC,
                localPowerW = battery.powerWatts,
                monitorEnabled = prefs.monitorEnabled,
                overheatThresholdC = prefs.overheatThresholdC,
                paired = prefs.isPaired,
                peerName = primaryPeer?.name,
                peerLevel = primaryPeer?.batteryLevel,
                peerCharging = primaryPeer?.charging == true,
                peerThreshold = primaryPeer?.threshold ?: 95,
                peerEtaMinutes = primaryPeer?.etaMinutes,
                peerTempC = primaryPeer?.temperatureC,
                peerPowerW = primaryPeer?.powerWatts,
                peerCount = peers.size,
            )
        }

        private fun buildRemoteViews(context: Context, s: WidgetSnapshot): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_chargelink)
            val launchIntent = PendingIntent.getActivity(
                context,
                9001,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.widget_root, launchIntent)

            val hotLimit = s.overheatThresholdC.toFloat()
            val localReached = s.monitorEnabled && s.localCharging && s.localLevel >= s.localThreshold
            val peerReached = s.peerCharging && (s.peerLevel ?: 0) >= s.peerThreshold
            val badgeText = when {
                !s.monitorEnabled && s.paired -> context.getString(R.string.widget_status_paused)
                localReached || peerReached -> context.getString(R.string.widget_status_unplug)
                s.localCharging || s.peerCharging -> context.getString(R.string.widget_status_charging)
                s.paired -> context.getString(R.string.widget_status_linked, s.peerCount)
                else -> context.getString(R.string.widget_status_standby)
            }
            val badgeColor = when {
                !s.monitorEnabled && s.paired -> Color.parseColor("#94A3B8")
                localReached || peerReached -> Color.parseColor("#F59E0B")
                s.localCharging || s.peerCharging -> Color.parseColor("#34D399")
                else -> Color.parseColor("#38BDF8")
            }
            views.setTextViewText(R.id.widget_badge, badgeText)
            views.setTextColor(R.id.widget_badge, badgeColor)

            views.setTextViewText(R.id.widget_local_name, s.localName.ifBlank { context.getString(R.string.widget_this_device) })
            views.setTextViewText(R.id.widget_local_level, "${s.localLevel}%")
            val localMeta = if (!s.monitorEnabled) {
                context.getString(R.string.widget_status_paused)
            } else {
                buildMetaLine(
                    context = context,
                    charging = s.localCharging,
                    reached = localReached,
                    threshold = s.localThreshold,
                    etaMinutes = s.localEtaMinutes,
                    tempC = s.localTempC,
                    powerW = s.localPowerW,
                    overheatThresholdC = hotLimit,
                )
            }
            views.setTextViewText(R.id.widget_local_meta, localMeta)
            views.setTextColor(
                R.id.widget_local_meta,
                when {
                    !s.monitorEnabled -> Color.parseColor("#94A3B8")
                    (s.localTempC ?: 0f) >= hotLimit -> Color.parseColor("#FB7185")
                    localReached -> Color.parseColor("#FBBF24")
                    s.localCharging -> Color.parseColor("#34D399")
                    else -> Color.parseColor("#94A3B8")
                },
            )

            if (s.paired && s.peerName != null && s.peerLevel != null) {
                views.setTextViewText(R.id.widget_peer_name, s.peerName)
                views.setTextViewText(R.id.widget_peer_level, "${s.peerLevel}%")
                val peerMeta = buildMetaLine(
                    context = context,
                    charging = s.peerCharging,
                    reached = peerReached,
                    threshold = s.peerThreshold,
                    etaMinutes = s.peerEtaMinutes,
                    tempC = s.peerTempC,
                    powerW = s.peerPowerW,
                    overheatThresholdC = hotLimit,
                )
                views.setTextViewText(R.id.widget_peer_meta, peerMeta)
                views.setTextColor(
                    R.id.widget_peer_meta,
                    when {
                        (s.peerTempC ?: 0f) >= hotLimit -> Color.parseColor("#FB7185")
                        peerReached -> Color.parseColor("#FBBF24")
                        s.peerCharging -> Color.parseColor("#34D399")
                        else -> Color.parseColor("#94A3B8")
                    },
                )
            } else {
                views.setTextViewText(R.id.widget_peer_name, context.getString(R.string.widget_peer_none))
                views.setTextViewText(R.id.widget_peer_level, "--%")
                views.setTextViewText(
                    R.id.widget_peer_meta,
                    if (s.paired) context.getString(R.string.widget_waiting_sync) else context.getString(R.string.widget_not_paired),
                )
                views.setTextColor(R.id.widget_peer_meta, Color.parseColor("#94A3B8"))
            }
            return views
        }

        private fun buildMetaLine(
            context: Context,
            charging: Boolean,
            reached: Boolean,
            threshold: Int,
            etaMinutes: Int?,
            tempC: Float?,
            powerW: Float?,
            overheatThresholdC: Float,
        ): String {
            val parts = mutableListOf<String>()
            when {
                reached -> parts += context.getString(R.string.widget_reached_target, threshold)
                charging && etaMinutes != null && etaMinutes > 0 -> parts += context.getString(R.string.widget_eta_short, etaMinutes)
                charging -> parts += context.getString(R.string.widget_charging_target, threshold)
                else -> parts += context.getString(R.string.widget_target_short, threshold)
            }
            if (tempC != null && tempC >= overheatThresholdC && tempC <= 90f) {
                parts += TelemetryFormatters.formatTemperature(tempC, decimals = 0)
            } else if (charging && powerW != null && powerW >= 1.0f) {
                parts += TelemetryFormatters.formatWatts(powerW, decimals = 0)
            } else if (tempC != null && tempC in 10f..90f) {
                parts += TelemetryFormatters.formatTemperature(tempC, decimals = 0)
            }
            return parts.joinToString(" · ")
        }

        private fun saveSnapshot(context: Context, s: WidgetSnapshot) {
            val obj = JSONObject()
                .put("ln", s.localName)
                .put("ll", s.localLevel)
                .put("lc", s.localCharging)
                .put("lt", s.localThreshold)
                .put("le", s.localEtaMinutes ?: JSONObject.NULL)
                .put("ltemp", s.localTempC?.toDouble() ?: JSONObject.NULL)
                .put("lpw", s.localPowerW?.toDouble() ?: JSONObject.NULL)
                .put("mon", s.monitorEnabled)
                .put("oh", s.overheatThresholdC)
                .put("paired", s.paired)
                .put("pn", s.peerName ?: JSONObject.NULL)
                .put("pl", s.peerLevel ?: JSONObject.NULL)
                .put("pc", s.peerCharging)
                .put("pt", s.peerThreshold)
                .put("pe", s.peerEtaMinutes ?: JSONObject.NULL)
                .put("ptemp", s.peerTempC?.toDouble() ?: JSONObject.NULL)
                .put("ppw", s.peerPowerW?.toDouble() ?: JSONObject.NULL)
                .put("pcnt", s.peerCount)
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_JSON, obj.toString())
                .apply()
        }

        private fun readSnapshot(context: Context): WidgetSnapshot? {
            val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_JSON, null) ?: return null
            return runCatching {
                val obj = JSONObject(raw)
                WidgetSnapshot(
                    localName = obj.optString("ln", ""),
                    localLevel = obj.optInt("ll", 0),
                    localCharging = obj.optBoolean("lc", false),
                    localThreshold = obj.optInt("lt", 95),
                    localEtaMinutes = if (!obj.isNull("le")) obj.optInt("le") else null,
                    localTempC = if (!obj.isNull("ltemp")) obj.optDouble("ltemp").toFloat() else null,
                    localPowerW = if (!obj.isNull("lpw")) obj.optDouble("lpw").toFloat() else null,
                    monitorEnabled = obj.optBoolean("mon", true),
                    overheatThresholdC = obj.optInt("oh", 42),
                    paired = obj.optBoolean("paired", false),
                    peerName = if (!obj.isNull("pn")) obj.optString("pn") else null,
                    peerLevel = if (!obj.isNull("pl")) obj.optInt("pl") else null,
                    peerCharging = obj.optBoolean("pc", false),
                    peerThreshold = obj.optInt("pt", 95),
                    peerEtaMinutes = if (!obj.isNull("pe")) obj.optInt("pe") else null,
                    peerTempC = if (!obj.isNull("ptemp")) obj.optDouble("ptemp").toFloat() else null,
                    peerPowerW = if (!obj.isNull("ppw")) obj.optDouble("ppw").toFloat() else null,
                    peerCount = obj.optInt("pcnt", 0),
                )
            }.getOrNull()
        }
    }
}
