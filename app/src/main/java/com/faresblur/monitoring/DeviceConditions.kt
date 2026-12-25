package com.faresblur.monitoring

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat

/**
 * Real device conditions used for adaptive sampling.
 *
 * Nothing is simulated: thermal status comes from [PowerManager.getCurrentThermalStatus]
 * (API 29+), battery level from a sticky battery broadcast, and power-save state from
 * [PowerManager.isPowerSaveMode].
 */
class DeviceConditions(private val context: Context) {

    data class Snapshot(
        val interactive: Boolean,
        val powerSaveMode: Boolean,
        val batteryPercent: Int,
        val thermalStatus: Int,
        val throttled: Boolean,
        val throttleReason: String?,
    )

    private val powerManager: PowerManager? =
        context.getSystemService(Context.POWER_SERVICE) as? PowerManager

    fun snapshot(): Snapshot {
        val interactive = powerManager?.isInteractive ?: true
        val powerSave = powerManager?.isPowerSaveMode ?: false
        val battery = batteryPercent()
        val thermal = thermalStatus()

        val reason = when {
            thermal >= THERMAL_STATUS_SEVERE -> "thermal_severe"
            thermal >= THERMAL_STATUS_MODERATE -> "thermal_moderate"
            powerSave -> "power_save"
            battery in 0..LOW_BATTERY_PERCENT -> "low_battery"
            else -> null
        }
        return Snapshot(
            interactive = interactive,
            powerSaveMode = powerSave,
            batteryPercent = battery,
            thermalStatus = thermal,
            throttled = reason != null,
            throttleReason = reason,
        )
    }

    fun isInteractive(): Boolean = powerManager?.isInteractive ?: true

    fun batteryPercent(): Int {
        val intent: Intent? = ContextCompat.registerReceiver(
            context,
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        intent ?: return 100
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return 100
        return (level * 100 / scale).coerceIn(0, 100)
    }

    fun thermalStatus(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            powerManager?.currentThermalStatus ?: THERMAL_STATUS_NONE
        } else {
            THERMAL_STATUS_NONE
        }

    /** Coarse tier used to pick default sampling settings on first run. */
    fun deviceTier(): DeviceTier {
        val cores = Runtime.getRuntime().availableProcessors()
        val memoryMb = runCatching {
            val info = android.app.ActivityManager.MemoryInfo()
            (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager)
                .getMemoryInfo(info)
            info.totalMem / (1024 * 1024)
        }.getOrDefault(2048L)

        return when {
            cores >= 8 && memoryMb >= 5_000 -> DeviceTier.HIGH
            cores >= 6 && memoryMb >= 3_000 -> DeviceTier.MID
            else -> DeviceTier.LOW
        }
    }

    companion object {
        // Mirrors PowerManager.THERMAL_STATUS_* constants.
        const val THERMAL_STATUS_NONE = 0
        const val THERMAL_STATUS_MODERATE = 2
        const val THERMAL_STATUS_SEVERE = 3
        private const val LOW_BATTERY_PERCENT = 15
    }
}

enum class DeviceTier { LOW, MID, HIGH }
