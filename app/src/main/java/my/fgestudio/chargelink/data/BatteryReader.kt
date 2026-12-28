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

    // Once any sample observes |current| >= 50,000 (standard µA HAL), latch µA mode so low
    // trickle currents near 99–100% (e.g. 8,000 µA = 8 mA) are never misread as 8 A fast charge.
    @Volatile
    private var detectedMicroAmpsUnit: Boolean = false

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
        val voltageMv = batteryIntent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val (currentRaw, currentAvg) = runCatching {
            val bm = context.applicationContext.getSystemService(BatteryManager::class.java)
            val now = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
            val avg = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE) ?: Int.MIN_VALUE
            now to avg
        }.getOrDefault(Int.MIN_VALUE to Int.MIN_VALUE)
        if ((currentRaw != Int.MIN_VALUE && kotlin.math.abs(currentRaw.toLong()) >= 50_000L) ||
            (currentAvg != Int.MIN_VALUE && kotlin.math.abs(currentAvg.toLong()) >= 50_000L)
        ) {
            detectedMicroAmpsUnit = true
        }
        val snapshot = parse(
            level = level,
            scale = scale,
            plugged = plugged,
            status = status,
            tempTenths = tempTenths,
            voltageMv = voltageMv,
            currentRaw = currentRaw,
            preferMicroAmps = detectedMicroAmpsUnit,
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
        voltageMv: Int = -1,
        currentRaw: Int = Int.MIN_VALUE,
        preferMicroAmps: Boolean = false,
    ): BatterySnapshot {
        val percentage = if (level >= 0 && scale > 0) (level * 100 / scale).coerceIn(0, 100) else 0
        val temperatureC = if (tempTenths in -200..1000) tempTenths / 10f else null
        val effectiveCharging = plugged != 0
        val powerWatts = estimatePowerWatts(
            voltageMv = voltageMv,
            currentRaw = currentRaw,
            charging = effectiveCharging,
            status = status,
            preferMicroAmps = preferMicroAmps,
        )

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
            powerWatts = powerWatts,
            plugged = plugged,
            status = status,
        )
    }

    /**
     * Normalizes Android's BatteryManager voltage (mV) and instantaneous current (standard µA,
     * with guarded fallback for legacy OEM HALs reporting mA or inverted sign) into live charging watts.
     */
    fun estimatePowerWatts(
        voltageMv: Int,
        currentRaw: Int,
        charging: Boolean,
        status: Int = STATUS_CHARGING,
        preferMicroAmps: Boolean = false,
    ): Float? {
        // Require STATUS_CHARGING so plugged-in Smart Charge pauses (NOT_CHARGING/FULL/DISCHARGING)
        // never misreport system discharge current as active charging wattage.
        if (!charging || status != STATUS_CHARGING) return null
        if (voltageMv !in 2_500..25_000) return null
        if (currentRaw == Int.MIN_VALUE || currentRaw == 0) return null
        val absCurrent = kotlin.math.abs(currentRaw.toLong())
        if (absCurrent > 500_000_000L) return null // > 500 A is nonsensical and prevents overflow
        val divisor = when {
            absCurrent >= 50_000L -> 1_000_000_000.0
            preferMicroAmps -> 1_000_000_000.0
            absCurrent in 150L..15_000L -> 1_000_000.0
            else -> return null
        }
        val rawProduct = voltageMv.toLong() * absCurrent
        val watts = rawProduct.toDouble() / divisor
        if (watts < 0.5 || watts > 260.0) return null
        val tenths = kotlin.math.floor((rawProduct.toDouble() * 10.0) / divisor + 0.5).toLong()
        return tenths.toFloat() / 10f
    }
}
