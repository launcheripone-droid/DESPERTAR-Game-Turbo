package com.despertar.gameturbo.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import com.despertar.gameturbo.DespertarApp
import com.despertar.gameturbo.data.OptimizationReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Executes ONLY real, Android-permitted optimization actions.
 * Never claims CPU/GPU overclocking or killing protected system processes.
 */
object PerformanceController {

    suspend fun runOptimization(context: Context): OptimizationReport = withContext(Dispatchers.IO) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val beforeMem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(beforeMem)
        val beforeMb = beforeMem.availMem / (1024L * 1024L)

        val actions = mutableListOf<String>()

        // 1. Clean DESPERTAR's own temporary cache files
        val freedBytes = clearAppCache(context.cacheDir)
        val freedKb = freedBytes / 1024L
        if (freedKb > 0L) {
            actions.add("Caché temporal de DESPERTAR liberada (${freedKb} KB).")
        } else {
            actions.add("Caché de DESPERTAR verificada (ya estaba limpia).")
        }

        // 2. Request Android-permitted background process cleanup for non-essential launcher apps
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = pm.queryIntentActivities(launcherIntent, 0)
        val candidates = resolveInfos
            .mapNotNull { it.activityInfo?.packageName }
            .distinct()
            .filter { pkg ->
                pkg != context.packageName &&
                    !pkg.startsWith("com.android.systemui") &&
                    !pkg.startsWith("com.android.phone") &&
                    !pkg.startsWith("android")
            }

        var requestedCount = 0
        for (pkg in candidates.take(45)) {
            try {
                am.killBackgroundProcesses(pkg)
                requestedCount++
            } catch (_: Exception) {
                // Skip restricted packages
            }
        }
        actions.add("Solicitud real killBackgroundProcesses enviada para $requestedCount apps en segundo plano.")

        // 3. Reclaim DESPERTAR's own unused JVM heap objects
        System.gc()
        actions.add("Recolección de memoria propia de DESPERTAR ejecutada.")

        // 4. Verify active mode telemetry polling cadence
        val mode = DespertarApp.instance.prefs.performanceMode
        actions.add("Modo activo confirmado: ${mode.label} (muestreo cada ${mode.pollIntervalMs} ms).")

        delay(220)
        val afterMem = ActivityManager.MemoryInfo()
        am.getMemoryInfo(afterMem)
        val afterMb = afterMem.availMem / (1024L * 1024L)
        val deltaMb = afterMb - beforeMb

        OptimizationReport(
            timestampMs = System.currentTimeMillis(),
            ramBeforeMb = beforeMb,
            ramAfterMb = afterMb,
            ramDeltaMb = deltaMb,
            backgroundAppsRequested = requestedCount,
            cacheClearedKb = freedKb,
            actionsPerformed = actions,
            limitationsNote = "Nota honesta: Android 10–16 no permite a una app estándar alterar relojes de CPU/GPU ni cerrar procesos protegidos del sistema. Los resultados de RAM dependen del gestor nativo de Android."
        )
    }

    private fun clearAppCache(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var bytes = 0L
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                bytes += clearAppCache(child)
            } else {
                val size = child.length()
                if (child.delete()) bytes += size
            }
        }
        return bytes
    }
}
