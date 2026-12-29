package ai.virus.mobile.thermal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/**
 * Foreground thermal safety monitor. Battery temperature is a proxy, not SoC temperature.
 * The Android thermal API is authoritative when available.
 */
class ThermalGuard(
    context: Context,
    private val onCritical: (reason: String) -> Unit
) {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private var tripped = false
    private var registered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
            if (tenths >= 480) trip("Температура батареи достигла ${tenths / 10f} °C")
            ThermalWidgetProvider.updateAll(appContext)
        }
    }

    private val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
        if (status >= PowerManager.THERMAL_STATUS_SEVERE) {
            trip("Android сообщил о критическом тепловом состоянии: ${thermalStatusName(status)}")
        }
    }

    fun start() {
        if (registered) return
        registered = true
        appContext.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            powerManager.addThermalStatusListener(thermalListener)
            if (powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) {
                trip("Устройство уже находится в критическом тепловом состоянии")
            }
        }
        ThermalWidgetProvider.updateAll(appContext)
    }

    fun stop() {
        if (!registered) return
        registered = false
        try { appContext.unregisterReceiver(batteryReceiver) } catch (_: IllegalArgumentException) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            powerManager.removeThermalStatusListener(thermalListener)
        }
    }

    private fun trip(reason: String) {
        if (tripped) return
        tripped = true
        onCritical(reason)
    }

    private fun thermalStatusName(status: Int): String = when (status) {
        PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE"
        PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN"
        else -> "status=$status"
    }
}