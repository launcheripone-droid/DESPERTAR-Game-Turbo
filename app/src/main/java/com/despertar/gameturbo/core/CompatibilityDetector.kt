package com.despertar.gameturbo.core

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.despertar.gameturbo.data.DeviceCompatibility
import com.despertar.gameturbo.data.OemShortcut
import com.despertar.gameturbo.data.PermissionStatus
import com.despertar.gameturbo.service.DespertarAccessibilityService
import com.despertar.gameturbo.service.DespertarNotificationListener
import java.io.File

object CompatibilityDetector {

    fun detect(context: Context): DeviceCompatibility {
        val manufacturer = Build.MANUFACTURER ?: "Desconocido"
        val brand = Build.BRAND ?: manufacturer
        val model = Build.MODEL ?: "Desconocido"
        val device = Build.DEVICE ?: "Desconocido"
        val api = Build.VERSION.SDK_INT
        val androidVer = Build.VERSION.RELEASE ?: api.toString()

        val oemSkin = detectOemSkin(manufacturer, brand)
        val socInfo = if (api >= Build.VERSION_CODES.S) {
            val soc = Build.SOC_MODEL
            if (!soc.isNullOrBlank() && soc != Build.UNKNOWN) soc else Build.HARDWARE ?: "N/D"
        } else {
            Build.HARDWARE ?: "N/D"
        }

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val (refreshRate, supportedRates, resolution) = getDisplayInfo(context, wm)

        val supportsFreeform = context.packageManager.hasSystemFeature(
            PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT
        ) || oemSkin.contains("One UI") || oemSkin.contains("HyperOS") ||
            oemSkin.contains("MIUI") || oemSkin.contains("MagicOS") || oemSkin.contains("HiOS")

        val freeformFlag = try {
            Settings.Global.getInt(context.contentResolver, "enable_freeform_support", 0) == 1
        } catch (_: Exception) {
            false
        }

        val hasWriteSecure = ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

        val hasThermalZone = try {
            val dir = File("/sys/class/thermal")
            dir.exists() && dir.listFiles()?.any { f ->
                f.name.startsWith("thermal_zone") && File(f, "temp").canRead()
            } == true
        } catch (_: Exception) {
            false
        }

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isPowerSave = pm?.isPowerSaveMode == true

        val (guide, restrictions) = getOemGuidance(oemSkin)

        return DeviceCompatibility(
            manufacturer = manufacturer,
            brand = brand,
            model = model,
            device = device,
            androidVersion = androidVer,
            apiLevel = api,
            oemSkin = oemSkin,
            socInfo = socInfo,
            refreshRateHz = refreshRate,
            supportedRefreshRates = supportedRates,
            screenResolution = resolution,
            supportsFreeform = supportsFreeform,
            freeformEnabledFlag = freeformFlag,
            hasWriteSecureSettings = hasWriteSecure,
            hasThermalZoneAccess = hasThermalZone,
            isPowerSaveMode = isPowerSave,
            oemKeepAliveGuide = guide,
            restrictionsNote = restrictions
        )
    }

    private fun detectOemSkin(manufacturer: String, brand: String): String {
        val m = "${manufacturer.lowercase()} ${brand.lowercase()}"
        val display = Build.DISPLAY?.lowercase() ?: ""
        return when {
            m.contains("honor") -> "HONOR MagicOS"
            m.contains("huawei") -> "Huawei EMUI"
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> {
                if (hasSystemProp("ro.mi.os.version.name")) "Xiaomi HyperOS" else "Xiaomi MIUI / HyperOS"
            }
            m.contains("samsung") -> "Samsung One UI"
            m.contains("tecno") -> "TECNO HiOS"
            m.contains("infinix") -> "Infinix XOS"
            m.contains("itel") -> "itel OS"
            m.contains("motorola") || m.contains("moto") -> "Motorola MyUX / Hello UI"
            m.contains("oneplus") -> "OnePlus OxygenOS"
            m.contains("oppo") -> "OPPO ColorOS"
            m.contains("realme") -> "Realme UI"
            m.contains("vivo") || m.contains("iqoo") -> "vivo FuntouchOS / OriginOS"
            m.contains("asus") -> "ASUS ZenUI / ROG UI"
            m.contains("google") -> "Android Puro (Pixel)"
            display.contains("magicos") -> "HONOR MagicOS"
            display.contains("hios") -> "TECNO HiOS"
            display.contains("hyperos") -> "Xiaomi HyperOS"
            else -> "Android ($manufacturer)"
        }
    }

    private fun hasSystemProp(key: String): Boolean = try {
        val proc = Runtime.getRuntime().exec(arrayOf("getprop", key))
        val value = proc.inputStream.bufferedReader().readText().trim()
        proc.destroy()
        value.isNotBlank()
    } catch (_: Exception) {
        false
    }

    @Suppress("DEPRECATION")
    private fun getDisplayInfo(
        context: Context,
        wm: WindowManager
    ): Triple<Int, List<Int>, String> {
        val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display ?: wm.defaultDisplay
        } else {
            wm.defaultDisplay
        }
        val currentHz = display?.refreshRate?.toInt()?.coerceAtLeast(30) ?: 60
        val modes = display?.supportedModes
            ?.map { it.refreshRate.toInt() }
            ?.distinct()
            ?.sorted()
            ?: listOf(currentHz)

        val metrics = DisplayMetrics()
        display?.getRealMetrics(metrics)
        val res = "${metrics.widthPixels} × ${metrics.heightPixels}"
        return Triple(currentHz, modes, res)
    }

    private fun getOemGuidance(oemSkin: String): Pair<String, String> = when {
        oemSkin.contains("MagicOS") -> Pair(
            "En HONOR MagicOS: Ajustes > Aplicaciones > Inicio de aplicaciones > DESPERTAR > Gestionar manualmente (activar Inicio automático, secundario y segundo plano).",
            "MagicOS puede cerrar superposiciones si el ahorro agresivo está activo. Los ajustes físicos X/Y requieren API del sistema."
        )
        oemSkin.contains("HiOS") || oemSkin.contains("XOS") -> Pair(
            "En TECNO/Infinix: Phone Master / Ajustes > Batería > Protección de apps > Permitir actividad en segundo plano y desactivar optimización para DESPERTAR.",
            "HiOS limita ventanas libres nativas según el modelo; usa las mini-ventanas integradas de DESPERTAR como alternativa."
        )
        oemSkin.contains("HyperOS") || oemSkin.contains("MIUI") -> Pair(
            "En Xiaomi HyperOS/MIUI: Ajustes > Apps > DESPERTAR > Inicio automático (Activado) y Ahorro de batería: Sin restricciones. Permite 'Mostrar ventanas emergentes mientras se ejecuta en segundo plano'.",
            "HyperOS requiere permiso explícito para ventanas emergentes en segundo plano y puede restringir lectura de temperatura térmica."
        )
        oemSkin.contains("One UI") -> Pair(
            "En Samsung One UI: Ajustes > Aplicaciones > DESPERTAR > Batería > Sin restricciones. Evita que 'Cuidado del dispositivo' la ponga en suspensión profunda.",
            "One UI soporta muy bien ventanas emergentes. La sensibilidad táctil X/Y independiente está bloqueada por Android estándar."
        )
        oemSkin.contains("Motorola") -> Pair(
            "En Motorola: Ajustes > Aplicaciones > DESPERTAR > Batería > Sin restricciones.",
            "Android cercano a stock; activa 'Habilitar ventanas de forma libre' en Opciones de desarrollador para mejores ventanas emergentes."
        )
        else -> Pair(
            "Desactiva la optimización de batería para DESPERTAR en Ajustes > Aplicaciones > DESPERTAR > Batería > Sin restricciones.",
            "En Android 10–16 estándar, las apps normales no pueden leer GPU FPS globales ni cambiar la sensibilidad física X/Y del digitalizador."
        )
    }

    fun getPermissionStatuses(context: Context): List<PermissionStatus> {
        val list = mutableListOf<PermissionStatus>()
        list.add(
            PermissionStatus(
                key = "overlay",
                title = "Superposición sobre apps",
                description = "Permite mostrar la barra lateral gamer, el monitor en juego, el bloqueo táctil y las mini-ventanas.",
                granted = Settings.canDrawOverlays(context),
                requiredFor = "Barra lateral y Monitor"
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(
                PermissionStatus(
                    key = "notifications",
                    title = "Notificaciones (Android 13+)",
                    description = "Muestra el estado del servicio en primer plano, capturas y controles de grabación.",
                    granted = ContextCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED,
                    requiredFor = "Servicio estable y avisos"
                )
            )
        }
        list.add(
            PermissionStatus(
                key = "write_settings",
                title = "Modificar ajustes del sistema",
                description = "Permite cambiar brillo, rotación automática y velocidad del puntero real de Android.",
                granted = Settings.System.canWrite(context),
                requiredFor = "Brillo, Rotación y Puntero"
            )
        )
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        list.add(
            PermissionStatus(
                key = "dnd",
                title = "Acceso a No Molestar",
                description = "Permite activar y desactivar el modo No Molestar desde Modo Concentración.",
                granted = nm.isNotificationPolicyAccessGranted,
                requiredFor = "Modo Concentración"
            )
        )
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        list.add(
            PermissionStatus(
                key = "battery",
                title = "Sin optimización de batería",
                description = "Evita que Android cierre la barra lateral o el monitor durante partidas largas.",
                granted = pm.isIgnoringBatteryOptimizations(context.packageName),
                requiredFor = "Estabilidad en segundo plano"
            )
        )
        list.add(
            PermissionStatus(
                key = "usage_stats",
                title = "Estadísticas de uso",
                description = "Ayuda a detectar qué juego o app está en primer plano.",
                granted = hasUsageStatsPermission(context),
                requiredFor = "Detección de app activa",
                isOptional = true
            )
        )
        list.add(
            PermissionStatus(
                key = "notification_listener",
                title = "Acceso a notificaciones",
                description = "Permite contar y silenciar alertas intrusivas durante el Modo Concentración.",
                granted = isNotificationListenerEnabled(context),
                requiredFor = "Control avanzado de alertas",
                isOptional = true
            )
        )
        list.add(
            PermissionStatus(
                key = "accessibility",
                title = "Accesibilidad (solo captura)",
                description = "Opcional: habilita captura de pantalla instantánea en Android 11+ con un toque.",
                granted = isAccessibilityServiceEnabled(context),
                requiredFor = "Captura rápida",
                isOptional = true
            )
        )
        list.add(
            PermissionStatus(
                key = "record_audio",
                title = "Micrófono (grabación)",
                description = "Opcional: permite incluir audio al grabar pantalla.",
                granted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED,
                requiredFor = "Grabación con audio",
                isOptional = true
            )
        )
        return list
    }

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            ?: return false
        val target = ComponentName(context, DespertarNotificationListener::class.java).flattenToString()
        return flat.split(":").any { it.equals(target, ignoreCase = true) }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val target = ComponentName(context, DespertarAccessibilityService::class.java).flattenToString()
        val shortTarget = ComponentName(context, DespertarAccessibilityService::class.java).flattenToShortString()
        return flat.split(":").any {
            it.equals(target, ignoreCase = true) || it.equals(shortTarget, ignoreCase = true)
        }
    }

    fun getManufacturerPerformanceIntent(context: Context): Pair<Intent, String>? {
        val pm = context.packageManager
        val candidates = listOf(
            // Xiaomi HyperOS / MIUI Game Turbo & Security
            Triple("com.miui.securitycenter", "com.miui.gamebooster.ui.WelcomActivity", "Game Turbo (Xiaomi)"),
            Triple("com.miui.securitycenter", "com.miui.powercenter.PowerMainActivity", "Rendimiento / Batería (Xiaomi)"),
            // HONOR MagicOS
            Triple("com.hihonor.systemmanager", "com.hihonor.systemmanager.power.ui.HwPowerManagerActivity", "Batería / Rendimiento (HONOR)"),
            // Huawei EMUI
            Triple("com.huawei.systemmanager", "com.huawei.systemmanager.power.ui.HwPowerManagerActivity", "Batería / Rendimiento (Huawei)"),
            // Samsung One UI Device Care
            Triple("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity", "Cuidado del dispositivo (Samsung)"),
            // TECNO / Infinix Phone Master
            Triple("com.transsion.phonemaster", "com.cyin.himgr.application.ui.MainActivity", "Phone Master (TECNO/Infinix)")
        )
        for ((pkg, cls, label) in candidates) {
            val intent = Intent().apply {
                component = ComponentName(pkg, cls)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (pm.resolveActivity(intent, 0) != null) {
                return intent to label
            }
        }
        // Universal fallback to standard Android Battery Saver / Battery Settings
        val fallback = Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pm.resolveActivity(fallback, 0) != null) {
            return fallback to "Ajustes de batería (Android)"
        }
        return null
    }

    fun getOemShortcuts(context: Context): List<OemShortcut> {
        val perf = getManufacturerPerformanceIntent(context)
        return listOf(
            OemShortcut(
                title = perf?.second ?: "Ajustes de batería",
                subtitle = "Configuración real del fabricante o Android",
                intentAvailable = perf != null,
                category = "Rendimiento"
            ),
            OemShortcut(
                title = "Opciones de desarrollador",
                subtitle = "Habilitar ventanas libres y perfilado GPU",
                intentAvailable = context.packageManager.resolveActivity(
                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), 0
                ) != null,
                category = "Sistema"
            ),
            OemShortcut(
                title = "Ajustes de pantalla",
                subtitle = "Frecuencia Hz, brillo y tiempo de espera",
                intentAvailable = true,
                category = "Pantalla"
            ),
            OemShortcut(
                title = "Idioma y entrada / Puntero",
                subtitle = "Configuración táctil y velocidad de puntero",
                intentAvailable = true,
                category = "Sensibilidad"
            )
        )
    }

    fun openPermissionSettings(context: Context, key: String) {
        val pkgUri = Uri.parse("package:${context.packageName}")
        val intent = when (key) {
            "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)
            "write_settings" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkgUri)
            "dnd" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            "battery" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
            "usage_stats" -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            "notification_listener" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "notifications" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
            }
            else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
