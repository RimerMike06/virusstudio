package ai.virus.mobile.model

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Best-effort, privacy-conscious device telemetry for VIRUS Diagnostics 2.0.
 * Prompt text and generated output are deliberately never collected.
 * Unsupported or restricted metrics are represented as N/A with a reason.
 */
class DiagnosticsSnapshot(private val context: Context) {
    private val cpuPrevious: MutableMap<String, LongArray> = readCpuCounters().toMutableMap()

    fun capture(nativeStatus: String = "N/A"): JSONObject {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
        val pss = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val batteryTemp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val batteryLevel = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val batteryScale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryVoltage = battery?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
        val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power.currentThermalStatus else -1
        val cpuNow = readCpuCounters()
        val cpuLoad = calculateCpuLoad(cpuPrevious, cpuNow)
        cpuPrevious.clear()
        cpuPrevious.putAll(cpuNow)

        val root = JSONObject()
        root.put("schema", "virus-diagnostics-2.0")
        root.put("timestamp_utc_ms", System.currentTimeMillis())
        root.put("device", JSONObject()
            .put("manufacturer", Build.MANUFACTURER)
            .put("brand", Build.BRAND)
            .put("model", Build.MODEL)
            .put("device", Build.DEVICE)
            .put("product", Build.PRODUCT)
            .put("hardware", Build.HARDWARE)
            .put("android_release", Build.VERSION.RELEASE)
            .put("sdk_int", Build.VERSION.SDK_INT)
            .put("supported_abis", JSONArray().apply { Build.SUPPORTED_ABIS.forEach { put(it) } }))
        val packageInfo = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        root.put("application", JSONObject()
            .put("package_name", context.packageName)
            .put("version_name", packageInfo?.versionName ?: "N/A")
            .put("version_code", packageInfo?.longVersionCode ?: JSONObject.NULL)
            .put("build_fingerprint", Build.FINGERPRINT))
        root.put("runtime", JSONObject()
            .put("process_id", android.os.Process.myPid())
            .put("available_processors", Runtime.getRuntime().availableProcessors())
            .put("cpu_utilization_percent", cpuLoad ?: JSONObject.NULL)
            .put("cpu_utilization_status", if (cpuLoad == null) "N/A: /proc/stat counters unavailable or first sample" else "available")
            .put("cpu_frequencies_khz", readCpuFrequencies()))
        root.put("memory", JSONObject()
            .put("total_ram_bytes", memory.totalMem)
            .put("available_ram_bytes", memory.availMem)
            .put("low_memory", memory.lowMemory)
            .put("threshold_bytes", memory.threshold)
            .put("process_pss_kb", pss.totalPss)
            .put("process_private_dirty_kb", pss.totalPrivateDirty)
            .put("process_shared_dirty_kb", pss.totalSharedDirty)
            .put("native_heap_allocated_bytes", Debug.getNativeHeapAllocatedSize())
            .put("native_heap_size_bytes", Debug.getNativeHeapSize())
            .put("native_heap_free_bytes", Debug.getNativeHeapFreeSize()))
        root.put("battery", JSONObject()
            .put("temperature_celsius", if (batteryTemp >= 0) batteryTemp / 10.0 else JSONObject.NULL)
            .put("level_percent", if (batteryLevel >= 0 && batteryScale > 0) batteryLevel * 100.0 / batteryScale else JSONObject.NULL)
            .put("voltage_mv", if (batteryVoltage >= 0) batteryVoltage else JSONObject.NULL))
        root.put("thermal", JSONObject()
            .put("android_thermal_status", thermal)
            .put("status_name", thermalName(thermal))
            .put("thermal_zones", readThermalZones()))
        root.put("inference", JSONObject()
            .put("native_status", nativeStatus)
            .put("backend_selected", "CPU (current stabilization baseline)")
            .put("gpu_layers_requested", 0)
            .put("gpu_backend_active", false)
            .put("gpu_telemetry", JSONObject()
                .put("utilization_percent", JSONObject.NULL)
                .put("frequency_hz", JSONObject.NULL)
                .put("status", "N/A: CPU baseline build; Android GPU counters are device/driver restricted")))
        return root
    }

    private fun readCpuCounters(): Map<String, LongArray> {
        return runCatching {
            File("/proc/stat").readLines().filter { it.startsWith("cpu") }.associate { line ->
                val parts = line.trim().split(Regex("\\s+"))
                parts[0] to parts.drop(1).mapNotNull { it.toLongOrNull() }.toLongArray()
            }
        }.getOrDefault(emptyMap())
    }

    private fun calculateCpuLoad(before: Map<String, LongArray>, after: Map<String, LongArray>): Double? {
        val a = before["cpu"] ?: return null
        val b = after["cpu"] ?: return null
        if (a.size < 4 || b.size < 4) return null
        val totalA = a.sum()
        val totalB = b.sum()
        val idleA = a[3] + (a.getOrNull(4) ?: 0L)
        val idleB = b[3] + (b.getOrNull(4) ?: 0L)
        val total = totalB - totalA
        val idle = idleB - idleA
        if (total <= 0L) return null
        return (((total - idle).toDouble() / total) * 100.0).coerceIn(0.0, 100.0)
    }

    private fun readCpuFrequencies(): JSONArray {
        val result = JSONArray()
        val count = Runtime.getRuntime().availableProcessors()
        for (cpu in 0 until count) {
            val value = readLong("/sys/devices/system/cpu/cpu$cpu/cpufreq/scaling_cur_freq")
            result.put(JSONObject()
                .put("cpu", cpu)
                .put("current_khz", value ?: JSONObject.NULL)
                .put("status", if (value == null) "N/A: sysfs access restricted or node absent" else "available"))
        }
        return result
    }

    private fun readThermalZones(): JSONArray {
        val result = JSONArray()
        val root = File("/sys/class/thermal")
        val zones = root.listFiles { file -> file.name.startsWith("thermal_zone") }.orEmpty()
        zones.sortedBy { it.name }.forEach { zone ->
            val type = runCatching { File(zone, "type").readText().trim() }.getOrNull()
            val temp = readLong(File(zone, "temp").path)
            result.put(JSONObject()
                .put("zone", zone.name)
                .put("type", type ?: "unknown")
                .put("temperature_celsius", temp?.let { if (it > 1000) it / 1000.0 else it.toDouble() } ?: JSONObject.NULL)
                .put("status", if (temp == null) "N/A: access restricted or sensor unavailable" else "available"))
        }
        if (zones.isEmpty()) result.put(JSONObject().put("status", "N/A: no readable thermal zones"))
        return result
    }

    private fun readLong(path: String): Long? = runCatching { File(path).readText().trim().toLong() }.getOrNull()

    private fun thermalName(value: Int): String = when (value) {
        0 -> "NONE"
        1 -> "LIGHT"
        2 -> "MODERATE"
        3 -> "SEVERE"
        4 -> "CRITICAL"
        5 -> "EMERGENCY"
        6 -> "SHUTDOWN"
        else -> "N/A"
    }
}
