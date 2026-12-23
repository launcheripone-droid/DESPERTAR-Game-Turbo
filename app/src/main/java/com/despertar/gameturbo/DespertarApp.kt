package com.despertar.gameturbo

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.despertar.gameturbo.data.DespertarPrefs

class DespertarApp : Application() {

    lateinit var prefs: DespertarPrefs
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = DespertarPrefs(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return

            val overlayChannel = NotificationChannel(
                CHANNEL_OVERLAY,
                "DESPERTAR Barra Flotante",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantiene activa la barra lateral gamer y el monitor en juego."
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }

            val recordChannel = NotificationChannel(
                CHANNEL_RECORDING,
                "DESPERTAR Grabación de Pantalla",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notificación de grabación y captura de pantalla activa."
                setShowBadge(false)
            }

            val alertChannel = NotificationChannel(
                CHANNEL_ALERTS,
                "DESPERTAR Avisos del Sistema",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Confirmaciones de optimización, capturas y perfiles gamer."
            }

            nm.createNotificationChannels(listOf(overlayChannel, recordChannel, alertChannel))
        }
    }

    companion object {
        const val CHANNEL_OVERLAY = "despertar_overlay"
        const val CHANNEL_RECORDING = "despertar_recording"
        const val CHANNEL_ALERTS = "despertar_alerts"

        lateinit var instance: DespertarApp
            private set
    }
}
