package com.despertar.gameturbo.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat

data class SensitivityStatus(
    val canWriteSystemSettings: Boolean,
    val hasWriteSecureSettings: Boolean,
    val currentPointerSpeed: Int,
    val longPressTimeoutMs: Int,
    val tapTimeoutMs: Int,
    val touchSlopPx: Int,
    val honestySummary: String
)

data class SensitivityApplyResult(
    val success: Boolean,
    val appliedChanges: List<String>,
    val limitations: List<String>
)

/**
 * Dedicated EXCLUSIVELY to DEVICE touch response settings (NO game-specific sensitivities).
 * Honestly exposes what Android allows vs. what requires system/OEM/root APIs.
 */
object SensitivityController {

    private const val POINTER_SPEED_KEY = "pointer_speed"

    fun readStatus(context: Context): SensitivityStatus {
        val canWrite = Settings.System.canWrite(context)
        val hasSecure = ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED

        val currentSpeed = try {
            Settings.System.getInt(context.contentResolver, POINTER_SPEED_KEY, 0).coerceIn(-7, 7)
        } catch (_: Exception) {
            0
        }
        val vc = ViewConfiguration.get(context)
        val longPress = ViewConfiguration.getLongPressTimeout()
        val tapTimeout = ViewConfiguration.getTapTimeout()
        val touchSlop = vc.scaledTouchSlop

        val summary = buildString {
            if (canWrite) {
                append("Permiso WRITE_SETTINGS activo: se puede modificar la velocidad real del puntero (-7 a +7). ")
            } else {
                append("Sin permiso WRITE_SETTINGS: solo lectura hasta otorgar permiso. ")
            }
            append("Android estándar no permite ajustar por separado la sensibilidad física X/Y del digitalizador táctil sin acceso de sistema/OEM o root.")
        }

        return SensitivityStatus(
            canWriteSystemSettings = canWrite,
            hasWriteSecureSettings = hasSecure,
            currentPointerSpeed = currentSpeed,
            longPressTimeoutMs = longPress,
            tapTimeoutMs = tapTimeout,
            touchSlopPx = touchSlop,
            honestySummary = summary
        )
    }

    /**
     * Maps saved X/Y calibration profile to the real Android pointer_speed (-7..7) when permitted,
     * while transparently stating that independent hardware X/Y gain requires OEM/system/root APIs.
     */
    fun applyCompatibleSettings(
        context: Context,
        sensX: Int,
        sensY: Int,
        explicitPointerSpeed: Int? = null
    ): SensitivityApplyResult {
        val applied = mutableListOf<String>()
        val limits = mutableListOf<String>()

        val avg = (sensX + sensY) / 2.0
        val computedSpeed = explicitPointerSpeed?.coerceIn(-7, 7)
            ?: (((avg - 50.0) / 50.0) * 7.0).toInt().coerceIn(-7, 7)

        if (Settings.System.canWrite(context)) {
            val wrote = try {
                Settings.System.putInt(context.contentResolver, POINTER_SPEED_KEY, computedSpeed)
            } catch (_: Exception) {
                false
            }
            if (wrote) {
                applied.add("Velocidad del puntero real de Android ajustada a ${if (computedSpeed >= 0) "+$computedSpeed" else "$computedSpeed"} (rango -7 a +7).")
            } else {
                limits.add("El fabricante bloqueó la escritura directa de pointer_speed en este dispositivo.")
            }
        } else {
            limits.add("No se aplicó velocidad de puntero porque falta el permiso 'Modificar ajustes del sistema' (WRITE_SETTINGS).")
        }

        applied.add("Perfil táctil guardado localmente: X=$sensX, Y=$sensY.")
        limits.add("El ajuste físico independiente del eje X y eje Y del digitalizador táctil requiere API de sistema del fabricante, Shizuku/ADB avanzado o root. DESPERTAR NO simula cambios inexistentes.")

        return SensitivityApplyResult(
            success = applied.isNotEmpty(),
            appliedChanges = applied,
            limitations = limits
        )
    }

    fun openTouchOrInputSettings(context: Context) {
        val intents = listOf(
            Intent("android.settings.POINTER_SPEED_SETTINGS"),
            Intent(Settings.ACTION_INPUT_METHOD_SETTINGS),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (context.packageManager.resolveActivity(intent, 0) != null) {
                runCatching { context.startActivity(intent); return }
            }
        }
    }
}
