package com.despertar.gameturbo.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import com.despertar.gameturbo.data.TelemetrySnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Real, honest telemetry engine.
 * - NEVER fabricates game FPS or reports screen refresh Hz as game FPS!
 * - Uses genuine battery temperature + readable thermal zones + PowerManager thermal status.
 * - Uses genuine ActivityManager.MemoryInfo for RAM.
 * - Uses real TCP connect latency measurement to measure network ping.
 */
class TelemetryEngine(private val context: Context) {

    private var smoothedPingMs: Int? = null
    private var lastPingCheckMs: Long = 0L
    private var cachedFps: Int? = null
    private var cachedFpsSource: String = "Sin fuente"
    private var lastFpsCheckMs: Long = 0L

    suspend fun sample(pingHost: String = "1.1.1.1"): TelemetrySnapshot = withContext(Dispatchers.IO) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val ramAvailMb = memInfo.availMem / (1024L * 1024L)
        val ramTotalMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        val ramUsedPct = (((ramTotalMb - ramAvailMb).toDouble() / ramTotalMb.toDouble()) * 100.0)
            .toInt().coerceIn(0, 100)

        val runtime = Runtime.getRuntime()
        val appHeapMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).toInt()

        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val rawBattTemp = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?: Int.MIN_VALUE
        val battTempC = if (rawBattTemp != Int.MIN_VALUE && rawBattTemp in -200..1200) {
            rawBattTemp / 10f
        } else null
        val voltageMv = batteryIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val health = batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthLabel = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Buena"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Sobrecalentada"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dañada"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobrevoltaje"
            BatteryManager.BATTERY_HEALTH_COLD -> "Fría"
            else -> "Normal"
        }

        val (tempC, tempSrc) = readBestTemperature(battTempC)
        val (thermalLevel, thermalLabel) = readThermalStatus()
        val hz = readDisplayRefreshRate()

        val networkAvailable = isNetworkAvailable()
        val now = System.currentTimeMillis()
        if (networkAvailable && (now - lastPingCheckMs > 1800L || smoothedPingMs == null)) {
            lastPingCheckMs = now
            val rawPing = measureTcpPingMs(pingHost)
            smoothedPingMs = when {
                rawPing == null -> smoothedPingMs
                smoothedPingMs == null -> rawPing
                else -> ((smoothedPingMs!! * 0.45) + (rawPing * 0.55)).toInt()
            }
        } else if (!networkAvailable) {
            smoothedPingMs = null
        }

        // Honest real game FPS probe (cached briefly to avoid overhead)
        if (now - lastFpsCheckMs > 1500L) {
            lastFpsCheckMs = now
            val (fpsVal, fpsSrc) = probeRealFps()
            cachedFps = fpsVal
            cachedFpsSource = fpsSrc
        }

        TelemetrySnapshot(
            fps = cachedFps,
            fpsSourceLabel = cachedFpsSource,
            displayRefreshHz = hz,
            temperatureCelsius = tempC,
            tempSourceLabel = tempSrc,
            thermalStatusLabel = thermalLabel,
            thermalStatusLevel = thermalLevel,
            pingMs = if (networkAvailable) smoothedPingMs else null,
            pingHost = pingHost,
            networkAvailable = networkAvailable,
            ramAvailableMb = ramAvailMb,
            ramTotalMb = ramTotalMb,
            ramUsedPercent = ramUsedPct,
            lowMemory = memInfo.lowMemory,
            appHeapMb = appHeapMb,
            batteryPercent = batteryPct,
            isCharging = isCharging,
            batteryTempCelsius = battTempC,
            batteryHealthLabel = healthLabel,
            batteryVoltageMv = voltageMv,
            timestampMs = now
        )
    }

    private fun readBestTemperature(batteryTempC: Float?): Pair<Float?, String> {
        // Attempt readable SoC/CPU/skin thermal zone first (often restricted by SELinux on Android 10+)
        val sysTemp = readThermalZoneTemp()
        if (sysTemp != null) return sysTemp
        if (batteryTempC != null) return batteryTempC to "Batería"
        return null to "No disponible"
    }

    private fun readThermalZoneTemp(): Pair<Float, String>? {
        return try {
            val base = File("/sys/class/thermal")
            if (!base.exists()) return null
            val zones = base.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return null
            var bestTemp: Float? = null
            var bestLabel = "Sensor"
            for (zone in zones) {
                val tempFile = File(zone, "temp")
                val typeFile = File(zone, "type")
                if (!tempFile.canRead()) continue
                val type = runCatching { typeFile.readText().trim().lowercase() }.getOrDefault("")
                val raw = runCatching { tempFile.readText().trim().toDouble() }.getOrNull() ?: continue
                val celsius = when {
                    raw > 1000.0 -> (raw / 1000.0).toFloat()
                    raw > 120.0 -> (raw / 10.0).toFloat()
                    else -> raw.toFloat()
                }
                if (celsius !in 5f..115f) continue
                if (type.contains("cpu") || type.contains("soc") || type.contains("tsens") || type.contains("skin")) {
                    bestTemp = celsius
                    bestLabel = if (type.contains("skin")) "Superficie" else "SoC/CPU"
                    break
                } else if (bestTemp == null && type.contains("batt")) {
                    bestTemp = celsius
                    bestLabel = "Batería"
                }
            }
            if (bestTemp != null) bestTemp to bestLabel else null
        } catch (_: Exception) {
            null
        }
    }

    private fun readThermalStatus(): Pair<Int, String> {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return 0 to "Normal"
        val status = pm.currentThermalStatus
        val label = when (status) {
            PowerManager.THERMAL_STATUS_NONE -> "Óptima"
            PowerManager.THERMAL_STATUS_LIGHT -> "Tibia"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderada"
            PowerManager.THERMAL_STATUS_SEVERE -> "Alta"
            PowerManager.THERMAL_STATUS_CRITICAL -> "Crítica"
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Extrema"
            else -> "Normal"
        }
        return status to label
    }

    @Suppress("DEPRECATION")
    private fun readDisplayRefreshRate(): Int {
        return try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display ?: wm.defaultDisplay
            } else {
                wm.defaultDisplay
            }
            display?.refreshRate?.toInt()?.coerceAtLeast(30) ?: 60
        } catch (_: Exception) {
            60
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun measureTcpPingMs(host: String): Int? {
        val targets = listOf(host to 443, host to 53, "8.8.8.8" to 443)
        for ((targetHost, port) in targets) {
            try {
                val startNs = System.nanoTime()
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(targetHost, port), 1400)
                }
                val ms = ((System.nanoTime() - startNs) / 1_000_000L).toInt()
                if (ms in 1..2000) return ms
            } catch (_: Exception) {
                // try next target
            }
        }
        return null
    }

    /**
     * Probes genuine game FPS sources when accessible (e.g., SurfaceFlinger via privileged shell).
     * On standard non-root Android 10–16 devices without ADB/Shizuku, Android blocks cross-app
     * GPU frame timestamps. In that case we return null and explicitly explain why — NEVER
     * substituting the display refresh rate (Hz) as fake game FPS.
     */
    private fun probeRealFps(): Pair<Int?, String> {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", "dumpsys SurfaceFlinger --latency 2>/dev/null | head -n 64"))
            val output = proc.inputStream.bufferedReader().readText()
            val exit = proc.waitFor()
            if (exit == 0 && output.isNotBlank()) {
                val timestamps = output.lineSequence()
                    .drop(1)
                    .mapNotNull { line ->
                        val parts = line.trim().split(Regex("\\s+"))
                        if (parts.size >= 2) parts[1].toLongOrNull() else null
                    }
                    .filter { it > 0L && it < Long.MAX_VALUE / 2 }
                    .toList()
                if (timestamps.size >= 4) {
                    val spanNs = timestamps.last() - timestamps.first()
                    if (spanNs > 0L) {
                        val fps = ((timestamps.size - 1) * 1_000_000_000.0 / spanNs).toInt()
                        if (fps in 1..240) return fps to "SurfaceFlinger"
                    }
                }
            }
            null to "Requiere permiso ADB/sistema"
        } catch (_: Exception) {
            null to "No disponible en Android estándar"
        }
    }
}
