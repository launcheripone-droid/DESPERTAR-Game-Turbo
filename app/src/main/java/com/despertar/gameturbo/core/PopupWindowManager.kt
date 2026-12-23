package com.despertar.gameturbo.core

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import com.despertar.gameturbo.data.InstalledAppInfo

data class LaunchResult(
    val launched: Boolean,
    val usedFreeform: Boolean,
    val message: String,
    val webFallbackUrl: String? = null
)

object PopupWindowManager {

    private data class QuickPin(val pkg: String, val fallbackLabel: String, val webUrl: String?)

    private val quickPins = listOf(
        QuickPin("com.whatsapp", "WhatsApp", "https://web.whatsapp.com"),
        QuickPin("com.google.android.youtube", "YouTube", "https://m.youtube.com"),
        QuickPin("com.android.chrome", "Chrome", "https://www.google.com"),
        QuickPin("com.discord", "Discord", "https://discord.com/app"),
        QuickPin("org.telegram.messenger", "Telegram", "https://web.telegram.org")
    )

    fun loadApps(context: Context, query: String = ""): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(mainIntent, 0)

        val installedMap = mutableMapOf<String, InstalledAppInfo>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName) continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
            val pin = quickPins.find { it.pkg == pkg }
            installedMap[pkg] = InstalledAppInfo(
                packageName = pkg,
                label = label,
                icon = icon,
                isPinnedQuickApp = pin != null,
                isInstalled = true,
                webFallbackUrl = pin?.webUrl
            )
        }

        val result = mutableListOf<InstalledAppInfo>()
        // Ensure pinned quick apps always appear at the top (showing web option if not installed)
        for (pin in quickPins) {
            val existing = installedMap.remove(pin.pkg)
            if (existing != null) {
                result.add(existing)
            } else {
                result.add(
                    InstalledAppInfo(
                        packageName = pin.pkg,
                        label = "${pin.fallbackLabel} (Web)",
                        icon = null,
                        isPinnedQuickApp = true,
                        isInstalled = false,
                        webFallbackUrl = pin.webUrl
                    )
                )
            }
        }
        result.addAll(installedMap.values.sortedBy { it.label.lowercase() })

        return if (query.isBlank()) result else result.filter {
            it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
    }

    /**
     * Launches an installed app attempting native Android Freeform floating window mode first.
     * Gracefully reports when a manufacturer/app blocks freeform and suggests DESPERTAR's floating web window.
     */
    fun launchInFloatingWindow(context: Context, app: InstalledAppInfo): LaunchResult {
        if (!app.isInstalled) {
            return LaunchResult(
                launched = false,
                usedFreeform = false,
                message = "${app.label.replace(" (Web)", "")} no está instalada. Puedes abrirla en la mini-ventana flotante integrada.",
                webFallbackUrl = app.webFallbackUrl
            )
        }
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(app.packageName)
            ?: return LaunchResult(
                launched = false,
                usedFreeform = false,
                message = "No se encontró una actividad compatible para ${app.label}.",
                webFallbackUrl = app.webFallbackUrl
            )

        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT
        )

        val dm = context.resources.displayMetrics
        val w = (dm.widthPixels * 0.62f).toInt().coerceIn(480, 960)
        val h = (dm.heightPixels * 0.56f).toInt().coerceIn(520, 1180)
        val left = (dm.widthPixels - w) / 2
        val top = (dm.heightPixels - h) / 2
        val bounds = Rect(left, top, left + w, top + h)

        val options = ActivityOptions.makeBasic()
        options.launchBounds = bounds
        var freeformRequested = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                // WINDOWING_MODE_FREEFORM = 5 (hidden constant in AOSP ActivityConfiguration)
                val method = ActivityOptions::class.java.getMethod(
                    "setLaunchWindowingMode", Int::class.javaPrimitiveType
                )
                method.invoke(options, 5)
                freeformRequested = true
            } catch (_: Exception) {
                freeformRequested = false
            }
        }

        return try {
            context.startActivity(launchIntent, options.toBundle())
            if (freeformRequested) {
                LaunchResult(
                    launched = true,
                    usedFreeform = true,
                    message = "Se solicitó ventana flotante para ${app.label}. Si tu capa Android la abre en pantalla completa, activa 'Ventanas de forma libre' en Opciones de desarrollador o usa la Mini-Ventana DESPERTAR.",
                    webFallbackUrl = app.webFallbackUrl
                )
            } else {
                LaunchResult(
                    launched = true,
                    usedFreeform = false,
                    message = "${app.label} se abrió en modo estándar porque este dispositivo restringe ventanas flotantes nativas.",
                    webFallbackUrl = app.webFallbackUrl
                )
            }
        } catch (e: Exception) {
            // Fallback normal launch
            try {
                val normal = pm.getLaunchIntentForPackage(app.packageName)
                    ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (normal != null) {
                    context.startActivity(normal)
                    LaunchResult(
                        launched = true,
                        usedFreeform = false,
                        message = "${app.label} no permitió modo flotante y se abrió normalmente.",
                        webFallbackUrl = app.webFallbackUrl
                    )
                } else {
                    LaunchResult(false, false, "Error al abrir ${app.label}: ${e.localizedMessage}", app.webFallbackUrl)
                }
            } catch (ex: Exception) {
                LaunchResult(false, false, "No se pudo abrir ${app.label}: ${ex.localizedMessage}", app.webFallbackUrl)
            }
        }
    }
}
