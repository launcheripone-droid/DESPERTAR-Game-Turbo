package com.despertar.gameturbo.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class DespertarPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // --- Sidebar & general settings ---
    var sidebarSide: SidebarSide
        get() = runCatching {
            SidebarSide.valueOf(prefs.getString(KEY_SIDEBAR_SIDE, SidebarSide.LEFT.name)!!)
        }.getOrDefault(SidebarSide.LEFT)
        set(value) = prefs.edit().putString(KEY_SIDEBAR_SIDE, value.name).apply()

    var sidebarAlphaPercent: Int
        get() = prefs.getInt(KEY_SIDEBAR_ALPHA, 94).coerceIn(50, 100)
        set(value) = prefs.edit().putInt(KEY_SIDEBAR_ALPHA, value.coerceIn(50, 100)).apply()

    var showCollapsedIndicator: Boolean
        get() = prefs.getBoolean(KEY_SHOW_INDICATOR, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_INDICATOR, value).apply()

    var indicatorY: Int
        get() = prefs.getInt(KEY_INDICATOR_Y, 260)
        set(value) = prefs.edit().putInt(KEY_INDICATOR_Y, value).apply()

    var keepScreenOnOverlay: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var autoRestoreFocusSettings: Boolean
        get() = prefs.getBoolean(KEY_AUTO_RESTORE_FOCUS, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_RESTORE_FOCUS, value).apply()

    var pingHost: String
        get() = prefs.getString(KEY_PING_HOST, "1.1.1.1") ?: "1.1.1.1"
        set(value) = prefs.edit().putString(KEY_PING_HOST, value.ifBlank { "1.1.1.1" }).apply()

    // --- Performance mode ---
    var performanceMode: PerformanceMode
        get() = runCatching {
            PerformanceMode.valueOf(prefs.getString(KEY_PERF_MODE, PerformanceMode.BALANCED.name)!!)
        }.getOrDefault(PerformanceMode.BALANCED)
        set(value) = prefs.edit().putString(KEY_PERF_MODE, value.name).apply()

    // --- Device Touch Sensitivity (NOT game-specific!) ---
    var sensitivityX: Int
        get() = prefs.getInt(KEY_SENS_X, 50).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_SENS_X, value.coerceIn(0, 100)).apply()

    var sensitivityY: Int
        get() = prefs.getInt(KEY_SENS_Y, 50).coerceIn(0, 100)
        set(value) = prefs.edit().putInt(KEY_SENS_Y, value.coerceIn(0, 100)).apply()

    var pointerSpeedOffset: Int
        get() = prefs.getInt(KEY_POINTER_SPEED, 0).coerceIn(-7, 7)
        set(value) = prefs.edit().putInt(KEY_POINTER_SPEED, value.coerceIn(-7, 7)).apply()

    // --- Focus Mode ---
    var focusModeActive: Boolean
        get() = prefs.getBoolean(KEY_FOCUS_ACTIVE, false)
        set(value) = prefs.edit().putBoolean(KEY_FOCUS_ACTIVE, value).apply()

    var focusAutoDnd: Boolean
        get() = prefs.getBoolean(KEY_FOCUS_AUTO_DND, true)
        set(value) = prefs.edit().putBoolean(KEY_FOCUS_AUTO_DND, value).apply()

    var focusMuteNotifications: Boolean
        get() = prefs.getBoolean(KEY_FOCUS_MUTE_NOTIF, true)
        set(value) = prefs.edit().putBoolean(KEY_FOCUS_MUTE_NOTIF, value).apply()

    var focusPreviousInterruptionFilter: Int
        get() = prefs.getInt(KEY_FOCUS_PREV_DND, -1)
        set(value) = prefs.edit().putInt(KEY_FOCUS_PREV_DND, value).apply()

    var focusPreviousNotifVolume: Int
        get() = prefs.getInt(KEY_FOCUS_PREV_NOTIF_VOL, -1)
        set(value) = prefs.edit().putInt(KEY_FOCUS_PREV_NOTIF_VOL, value).apply()

    var focusSuppressedCount: Int
        get() = prefs.getInt(KEY_FOCUS_SUPPRESSED, 0)
        set(value) = prefs.edit().putInt(KEY_FOCUS_SUPPRESSED, value).apply()

    // --- In-game Monitor ---
    fun getMonitorConfig(): MonitorConfig {
        val style = runCatching {
            MonitorStyle.valueOf(prefs.getString(KEY_MON_STYLE, MonitorStyle.GAMER.name)!!)
        }.getOrDefault(MonitorStyle.GAMER)
        return MonitorConfig(
            enabled = prefs.getBoolean(KEY_MON_ENABLED, false),
            soloFps = prefs.getBoolean(KEY_MON_SOLO_FPS, false),
            style = style,
            scalePercent = prefs.getInt(KEY_MON_SCALE, 100).coerceIn(70, 150),
            alphaPercent = prefs.getInt(KEY_MON_ALPHA, 92).coerceIn(25, 100),
            showFps = prefs.getBoolean(KEY_MON_SHOW_FPS, true),
            showTemp = prefs.getBoolean(KEY_MON_SHOW_TEMP, true),
            showPing = prefs.getBoolean(KEY_MON_SHOW_PING, true),
            showHz = prefs.getBoolean(KEY_MON_SHOW_HZ, false),
            showRam = prefs.getBoolean(KEY_MON_SHOW_RAM, false),
            showBattery = prefs.getBoolean(KEY_MON_SHOW_BATTERY, false),
            posX = prefs.getInt(KEY_MON_POS_X, 24),
            posY = prefs.getInt(KEY_MON_POS_Y, 80)
        )
    }

    fun saveMonitorConfig(config: MonitorConfig) {
        prefs.edit()
            .putBoolean(KEY_MON_ENABLED, config.enabled)
            .putBoolean(KEY_MON_SOLO_FPS, config.soloFps)
            .putString(KEY_MON_STYLE, config.style.name)
            .putInt(KEY_MON_SCALE, config.scalePercent.coerceIn(70, 150))
            .putInt(KEY_MON_ALPHA, config.alphaPercent.coerceIn(25, 100))
            .putBoolean(KEY_MON_SHOW_FPS, config.showFps)
            .putBoolean(KEY_MON_SHOW_TEMP, config.showTemp)
            .putBoolean(KEY_MON_SHOW_PING, config.showPing)
            .putBoolean(KEY_MON_SHOW_HZ, config.showHz)
            .putBoolean(KEY_MON_SHOW_RAM, config.showRam)
            .putBoolean(KEY_MON_SHOW_BATTERY, config.showBattery)
            .putInt(KEY_MON_POS_X, config.posX)
            .putInt(KEY_MON_POS_Y, config.posY)
            .apply()
    }

    // --- Active Profile ---
    var activeProfileId: String
        get() = prefs.getString(KEY_ACTIVE_PROFILE, DEFAULT_PROFILE_BALANCED) ?: DEFAULT_PROFILE_BALANCED
        set(value) = prefs.edit().putString(KEY_ACTIVE_PROFILE, value).apply()

    fun getProfiles(): List<GamerProfile> {
        val raw = prefs.getString(KEY_PROFILES_JSON, null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultProfiles()
            saveProfiles(defaults)
            return defaults
        }
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<GamerProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(profileFromJson(obj))
            }
            if (list.isEmpty()) defaultProfiles().also { saveProfiles(it) } else list
        } catch (_: Exception) {
            defaultProfiles().also { saveProfiles(it) }
        }
    }

    fun saveProfiles(profiles: List<GamerProfile>) {
        val arr = JSONArray()
        profiles.forEach { arr.put(profileToJson(it)) }
        prefs.edit().putString(KEY_PROFILES_JSON, arr.toString()).apply()
    }

    fun upsertProfile(profile: GamerProfile) {
        val current = getProfiles().toMutableList()
        val idx = current.indexOfFirst { it.id == profile.id }
        if (idx >= 0) current[idx] = profile else current.add(profile)
        saveProfiles(current)
    }

    fun deleteProfile(id: String): Boolean {
        val current = getProfiles().toMutableList()
        val target = current.find { it.id == id } ?: return false
        if (target.isBuiltIn) return false
        current.removeAll { it.id == id }
        saveProfiles(current)
        if (activeProfileId == id) activeProfileId = DEFAULT_PROFILE_BALANCED
        return true
    }

    fun newCustomProfileId(): String = "custom_${UUID.randomUUID().toString().take(8)}"

    fun getActiveProfile(): GamerProfile {
        val all = getProfiles()
        return all.find { it.id == activeProfileId } ?: all.first()
    }

    private fun defaultProfiles(): List<GamerProfile> = listOf(
        GamerProfile(
            id = DEFAULT_PROFILE_BALANCED,
            name = "PERFIL EQUILIBRADO",
            isBuiltIn = true,
            performanceMode = PerformanceMode.BALANCED,
            sensitivityX = 50,
            sensitivityY = 50,
            pointerSpeed = 0,
            monitorEnabled = true,
            monitorStyle = MonitorStyle.COMPACT,
            soloFps = false,
            focusAutoDnd = false,
            focusMuteNotifications = false,
            targetBrightness = -1,
            lockRotation = false,
            sidebarSide = SidebarSide.LEFT
        ),
        GamerProfile(
            id = "builtin_competitive",
            name = "PERFIL COMPETITIVO",
            isBuiltIn = true,
            performanceMode = PerformanceMode.PERFORMANCE,
            sensitivityX = 65,
            sensitivityY = 60,
            pointerSpeed = 3,
            monitorEnabled = true,
            monitorStyle = MonitorStyle.GAMER,
            soloFps = true,
            focusAutoDnd = true,
            focusMuteNotifications = true,
            targetBrightness = 210,
            lockRotation = true,
            sidebarSide = SidebarSide.LEFT
        ),
        GamerProfile(
            id = "builtin_max_perf",
            name = "PERFIL MÁXIMO RENDIMIENTO",
            isBuiltIn = true,
            performanceMode = PerformanceMode.PERFORMANCE,
            sensitivityX = 72,
            sensitivityY = 68,
            pointerSpeed = 5,
            monitorEnabled = true,
            monitorStyle = MonitorStyle.GAMER,
            soloFps = false,
            focusAutoDnd = true,
            focusMuteNotifications = true,
            targetBrightness = 235,
            lockRotation = true,
            sidebarSide = SidebarSide.LEFT
        ),
        GamerProfile(
            id = "builtin_custom",
            name = "PERFIL PERSONALIZADO",
            isBuiltIn = false,
            performanceMode = PerformanceMode.BALANCED,
            sensitivityX = 55,
            sensitivityY = 55,
            pointerSpeed = 1,
            monitorEnabled = true,
            monitorStyle = MonitorStyle.TRANSPARENT,
            soloFps = false,
            focusAutoDnd = false,
            focusMuteNotifications = false,
            targetBrightness = -1,
            lockRotation = false,
            sidebarSide = SidebarSide.LEFT
        )
    )

    private fun profileToJson(p: GamerProfile): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("isBuiltIn", p.isBuiltIn)
        put("performanceMode", p.performanceMode.name)
        put("sensitivityX", p.sensitivityX)
        put("sensitivityY", p.sensitivityY)
        put("pointerSpeed", p.pointerSpeed)
        put("monitorEnabled", p.monitorEnabled)
        put("monitorStyle", p.monitorStyle.name)
        put("soloFps", p.soloFps)
        put("focusAutoDnd", p.focusAutoDnd)
        put("focusMuteNotifications", p.focusMuteNotifications)
        put("targetBrightness", p.targetBrightness)
        put("lockRotation", p.lockRotation)
        put("sidebarSide", p.sidebarSide.name)
    }

    private fun profileFromJson(obj: JSONObject): GamerProfile = GamerProfile(
        id = obj.optString("id", newCustomProfileId()),
        name = obj.optString("name", "PERFIL PERSONALIZADO"),
        isBuiltIn = obj.optBoolean("isBuiltIn", false),
        performanceMode = runCatching {
            PerformanceMode.valueOf(obj.optString("performanceMode", PerformanceMode.BALANCED.name))
        }.getOrDefault(PerformanceMode.BALANCED),
        sensitivityX = obj.optInt("sensitivityX", 50).coerceIn(0, 100),
        sensitivityY = obj.optInt("sensitivityY", 50).coerceIn(0, 100),
        pointerSpeed = obj.optInt("pointerSpeed", 0).coerceIn(-7, 7),
        monitorEnabled = obj.optBoolean("monitorEnabled", true),
        monitorStyle = runCatching {
            MonitorStyle.valueOf(obj.optString("monitorStyle", MonitorStyle.GAMER.name))
        }.getOrDefault(MonitorStyle.GAMER),
        soloFps = obj.optBoolean("soloFps", false),
        focusAutoDnd = obj.optBoolean("focusAutoDnd", false),
        focusMuteNotifications = obj.optBoolean("focusMuteNotifications", false),
        targetBrightness = obj.optInt("targetBrightness", -1).coerceIn(-1, 255),
        lockRotation = obj.optBoolean("lockRotation", false),
        sidebarSide = runCatching {
            SidebarSide.valueOf(obj.optString("sidebarSide", SidebarSide.LEFT.name))
        }.getOrDefault(SidebarSide.LEFT)
    )

    companion object {
        private const val PREFS_NAME = "despertar_prefs"
        const val DEFAULT_PROFILE_BALANCED = "builtin_balanced"

        private const val KEY_SIDEBAR_SIDE = "sidebar_side"
        private const val KEY_SIDEBAR_ALPHA = "sidebar_alpha"
        private const val KEY_SHOW_INDICATOR = "show_indicator"
        private const val KEY_INDICATOR_Y = "indicator_y"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_AUTO_RESTORE_FOCUS = "auto_restore_focus"
        private const val KEY_PING_HOST = "ping_host"

        private const val KEY_PERF_MODE = "perf_mode"
        private const val KEY_SENS_X = "sens_x"
        private const val KEY_SENS_Y = "sens_y"
        private const val KEY_POINTER_SPEED = "pointer_speed"

        private const val KEY_FOCUS_ACTIVE = "focus_active"
        private const val KEY_FOCUS_AUTO_DND = "focus_auto_dnd"
        private const val KEY_FOCUS_MUTE_NOTIF = "focus_mute_notif"
        private const val KEY_FOCUS_PREV_DND = "focus_prev_dnd"
        private const val KEY_FOCUS_PREV_NOTIF_VOL = "focus_prev_notif_vol"
        private const val KEY_FOCUS_SUPPRESSED = "focus_suppressed"

        private const val KEY_MON_ENABLED = "mon_enabled"
        private const val KEY_MON_SOLO_FPS = "mon_solo_fps"
        private const val KEY_MON_STYLE = "mon_style"
        private const val KEY_MON_SCALE = "mon_scale"
        private const val KEY_MON_ALPHA = "mon_alpha"
        private const val KEY_MON_SHOW_FPS = "mon_show_fps"
        private const val KEY_MON_SHOW_TEMP = "mon_show_temp"
        private const val KEY_MON_SHOW_PING = "mon_show_ping"
        private const val KEY_MON_SHOW_HZ = "mon_show_hz"
        private const val KEY_MON_SHOW_RAM = "mon_show_ram"
        private const val KEY_MON_SHOW_BATTERY = "mon_show_battery"
        private const val KEY_MON_POS_X = "mon_pos_x"
        private const val KEY_MON_POS_Y = "mon_pos_y"

        private const val KEY_ACTIVE_PROFILE = "active_profile_id"
        private const val KEY_PROFILES_JSON = "profiles_json"
    }
}
