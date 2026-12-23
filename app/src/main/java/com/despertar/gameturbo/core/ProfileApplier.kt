package com.despertar.gameturbo.core

import android.content.Context
import android.provider.Settings
import com.despertar.gameturbo.DespertarApp
import com.despertar.gameturbo.data.GamerProfile
import com.despertar.gameturbo.service.DespertarOverlayService

data class ProfileApplyReport(
    val profileName: String,
    val appliedItems: List<String>,
    val skippedItems: List<String>
)

object ProfileApplier {

    fun applyProfile(context: Context, profile: GamerProfile): ProfileApplyReport {
        val prefs = DespertarApp.instance.prefs
        val applied = mutableListOf<String>()
        val skipped = mutableListOf<String>()

        prefs.activeProfileId = profile.id
        prefs.performanceMode = profile.performanceMode
        applied.add("Modo: ${profile.performanceMode.label}")

        prefs.sensitivityX = profile.sensitivityX
        prefs.sensitivityY = profile.sensitivityY
        prefs.pointerSpeedOffset = profile.pointerSpeed
        SensitivityController.applyCompatibleSettings(
            context, profile.sensitivityX, profile.sensitivityY, profile.pointerSpeed
        )
        applied.add("Perfil táctil guardado (X=${profile.sensitivityX}, Y=${profile.sensitivityY})")
        if (Settings.System.canWrite(context)) {
            applied.add("Velocidad puntero Android: ${profile.pointerSpeed}")
        } else {
            skipped.add("Velocidad puntero (falta WRITE_SETTINGS)")
        }

        val currentMon = prefs.getMonitorConfig()
        prefs.saveMonitorConfig(
            currentMon.copy(
                enabled = profile.monitorEnabled,
                style = profile.monitorStyle,
                soloFps = profile.soloFps
            )
        )
        applied.add("Monitor en juego: ${if (profile.monitorEnabled) "${profile.monitorStyle.label}${if (profile.soloFps) " (SOLO FPS)" else ""}" else "Oculto"}")

        prefs.sidebarSide = profile.sidebarSide
        applied.add("Lado de barra lateral: ${profile.sidebarSide.label}")

        prefs.focusAutoDnd = profile.focusAutoDnd
        prefs.focusMuteNotifications = profile.focusMuteNotifications
        if (profile.focusAutoDnd) {
            val (_, msg) = FocusModeController.setFocusMode(context, true)
            applied.add("Concentración: $msg")
        }

        if (profile.targetBrightness in 5..255) {
            if (QuickToolsController.setScreenBrightness(context, profile.targetBrightness)) {
                applied.add("Brillo ajustado a ${(profile.targetBrightness * 100) / 255}%")
            } else {
                skipped.add("Brillo (falta WRITE_SETTINGS)")
            }
        }

        if (Settings.System.canWrite(context)) {
            QuickToolsController.setAutoRotate(context, !profile.lockRotation)
            applied.add("Rotación: ${if (profile.lockRotation) "Bloqueada" else "Automática"}")
        } else if (profile.lockRotation) {
            skipped.add("Bloqueo de rotación (falta WRITE_SETTINGS)")
        }

        // Notify live overlay service if running
        if (DespertarOverlayService.isRunning) {
            DespertarOverlayService.sendAction(context, DespertarOverlayService.ACTION_REFRESH_CONFIG)
        }

        return ProfileApplyReport(
            profileName = profile.name,
            appliedItems = applied,
            skippedItems = skipped
        )
    }
}
