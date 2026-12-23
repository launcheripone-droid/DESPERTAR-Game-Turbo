package com.despertar.gameturbo.data

import android.graphics.drawable.Drawable

enum class PerformanceMode(val label: String, val subtitle: String, val pollIntervalMs: Long) {
    BALANCED("Equilibrado", "Balance entre fluidez y batería", 1200L),
    PERFORMANCE("Rendimiento", "Monitoreo rápido y prioridad visual", 700L),
    POWER_SAVER("Ahorro de recursos", "Bajo consumo de la superposición", 2500L)
}

enum class MonitorStyle(val label: String) {
    COMPACT("Compacto"),
    MINIMALIST("Minimalista"),
    GAMER("Gamer"),
    TRANSPARENT("Transparente")
}

enum class SidebarSide(val label: String) {
    LEFT("Izquierda"),
    RIGHT("Derecha")
}

enum class SidebarCategory(val title: String, val subtitle: String) {
    PERFORMANCE("Rendimiento", "Control y telemetría"),
    SENSITIVITY("Sensibilidad", "Ajusta tu tacto"),
    POPUP_WINDOWS("Ventanas Emergentes", "Abre apps en pantalla"),
    MONITOR("Monitor en Juego", "FPS, Temp. y más"),
    FOCUS_MODE("Modo Concentración", "Bloquea distracciones"),
    QUICK_TOOLS("Herramientas Rápidas", "Captura, grabación y más"),
    PROFILES("Perfiles Gamer", "Guarda tus ajustes"),
    SETTINGS("Ajustes Generales", "Compatibilidad y barra")
}

data class GamerProfile(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val performanceMode: PerformanceMode,
    val sensitivityX: Int,
    val sensitivityY: Int,
    val pointerSpeed: Int, // -7..7 real Android Settings.System.POINTER_SPEED
    val monitorEnabled: Boolean,
    val monitorStyle: MonitorStyle,
    val soloFps: Boolean,
    val focusAutoDnd: Boolean,
    val focusMuteNotifications: Boolean,
    val targetBrightness: Int, // -1 means do not change, 0..255 real brightness
    val lockRotation: Boolean,
    val sidebarSide: SidebarSide
)

data class TelemetrySnapshot(
    val fps: Int?, // null = no real game FPS source available (never faked with Hz!)
    val fpsSourceLabel: String,
    val displayRefreshHz: Int,
    val temperatureCelsius: Float?,
    val tempSourceLabel: String,
    val thermalStatusLabel: String,
    val thermalStatusLevel: Int, // PowerManager.THERMAL_STATUS_*
    val pingMs: Int?,
    val pingHost: String,
    val networkAvailable: Boolean,
    val ramAvailableMb: Long,
    val ramTotalMb: Long,
    val ramUsedPercent: Int,
    val lowMemory: Boolean,
    val appHeapMb: Int,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val batteryTempCelsius: Float?,
    val batteryHealthLabel: String,
    val batteryVoltageMv: Int,
    val timestampMs: Long = System.currentTimeMillis()
)

data class OemShortcut(
    val title: String,
    val subtitle: String,
    val intentAvailable: Boolean,
    val category: String
)

data class PermissionStatus(
    val key: String,
    val title: String,
    val description: String,
    val granted: Boolean,
    val requiredFor: String,
    val isOptional: Boolean = false
)

data class DeviceCompatibility(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val androidVersion: String,
    val apiLevel: Int,
    val oemSkin: String,
    val socInfo: String,
    val refreshRateHz: Int,
    val supportedRefreshRates: List<Int>,
    val screenResolution: String,
    val supportsFreeform: Boolean,
    val freeformEnabledFlag: Boolean,
    val hasWriteSecureSettings: Boolean,
    val hasThermalZoneAccess: Boolean,
    val isPowerSaveMode: Boolean,
    val oemKeepAliveGuide: String,
    val restrictionsNote: String
)

data class OptimizationReport(
    val timestampMs: Long,
    val ramBeforeMb: Long,
    val ramAfterMb: Long,
    val ramDeltaMb: Long,
    val backgroundAppsRequested: Int,
    val cacheClearedKb: Long,
    val actionsPerformed: List<String>,
    val limitationsNote: String
)

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?,
    val isPinnedQuickApp: Boolean,
    val isInstalled: Boolean = true,
    val webFallbackUrl: String? = null
)

data class MonitorConfig(
    val enabled: Boolean = false,
    val soloFps: Boolean = false,
    val style: MonitorStyle = MonitorStyle.GAMER,
    val scalePercent: Int = 100, // 70..150
    val alphaPercent: Int = 92, // 25..100
    val showFps: Boolean = true,
    val showTemp: Boolean = true,
    val showPing: Boolean = true,
    val showHz: Boolean = false,
    val showRam: Boolean = false,
    val showBattery: Boolean = false,
    val posX: Int = 24,
    val posY: Int = 80
)
