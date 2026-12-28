package my.fgestudio.chargelink.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import my.fgestudio.chargelink.monitor.MonitorRuntime

object BatteryReader {
    // Raw BatteryManager constants mirrored so pure JVM tests can invoke parse() without Android stubs.
    const val PLUGGED_AC = 1
    const val PLUGGED_USB = 2
    const val PLUGGED_WIRELESS = 4
    const val STATUS_UNKNOWN = 1
    const val STATUS_CHARGING = 2
    const val STATUS_DISCHARGING = 3
    const val STATUS_NOT_CHARGING = 4
    const val STATUS_FULL = 5

    fun read(context: Context, intent: Intent? = null): BatterySnapshot {
        val batteryIntent = intent ?: context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )
        if (batteryIntent == null) {
            return MonitorRuntime.lastKnownBattery ?: BatterySnapshot(level = 0, charging = false)
        }

        val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val plugged = batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, STATUS_UNKNOWN)
        val tempTenths = batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val snapshot = parse(
            level = level,
            scale = scale,
            plugged = plugged,
            status = status,
            tempTenths = tempTenths,
        )
        MonitorRuntime.lastKnownBattery = snapshot
        return snapshot
    }

    /**
     * Pure JVM battery intent parser.
     *
     * Treat any physically connected power source (plugged != 0) as charging even if an OEM HAL
     * (such as Honor MagicOS Smart Charge / thermal pause / 97–100% trickle float) briefly reports
     * BATTERY_STATUS_NOT_CHARGING, BATTERY_STATUS_FULL, or BATTERY_STATUS_DISCHARGING while the
     * cable is still attached. True unplugs fire ACTION_POWER_DISCONNECTED (enforced immediately
     * via MonitorRuntime.disconnectedGuardUntilMs) and clear EXTRA_PLUGGED to 0.
     */
    fun parse(
        level: Int,
        scale: Int,
        plugged: Int,
        status: Int,
        tempTenths: Int = Int.MIN_VALUE,
    ): BatterySnapshot {
        val percentage = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else 0
        val temperatureC = if (tempTenths in -200..1000) tempTenths / 10f else null
        val effectiveCharging = plugged != 0

        val source = when {
            !effectiveCharging -> ChargeSource.NONE
            (plugged and PLUGGED_WIRELESS) != 0 -> ChargeSource.WIRELESS
            (plugged and PLUGGED_AC) != 0 -> ChargeSource.AC
            (plugged and PLUGGED_USB) != 0 -> ChargeSource.USB
            else -> ChargeSource.AC
        }

        return BatterySnapshot(
            level = percentage,
            charging = effectiveCharging,
            chargeSource = source,
            temperatureC = temperatureC,
            plugged = plugged,
            status = status,
        )
    }
}
