package my.fgestudio.chargelink.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

object BatteryReader {
    fun read(context: Context, intent: Intent? = null): BatterySnapshot {
        val batteryIntent = intent ?: context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )

        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percentage = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val temperatureC = if (tempTenths in -200..1000) tempTenths / 10f else null

        // If Android explicitly reports DISCHARGING, power is off even if USB-C EXTRA_PLUGGED lags briefly.
        // Keep reminding during NOT_CHARGING/FULL while still plugged in (e.g. adaptive charge pause).
        val isDischarging = status == BatteryManager.BATTERY_STATUS_DISCHARGING
        val effectiveCharging = plugged != 0 && !isDischarging

        val source = when {
            !effectiveCharging -> ChargeSource.NONE
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> ChargeSource.WIRELESS
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> ChargeSource.AC
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> ChargeSource.USB
            else -> ChargeSource.AC
        }

        return BatterySnapshot(
            level = percentage.coerceIn(0, 100),
            charging = effectiveCharging,
            chargeSource = source,
            temperatureC = temperatureC,
        )
    }
}
