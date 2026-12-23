package com.despertar.gameturbo.core

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings
import com.despertar.gameturbo.DespertarApp

data class FocusModeState(
    val active: Boolean,
    val dndPermissionGranted: Boolean,
    val notificationListenerGranted: Boolean,
    val dndCurrentlyOn: Boolean,
    val suppressedCount: Int,
    val ringerModeLabel: String
)

object FocusModeController {

    fun getState(context: Context): FocusModeState {
        val prefs = DespertarApp.instance.prefs
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val filter = nm.currentInterruptionFilter
        val dndOn = filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        val ringerLabel = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silencio"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibración"
            else -> "Normal"
        }
        return FocusModeState(
            active = prefs.focusModeActive,
            dndPermissionGranted = nm.isNotificationPolicyAccessGranted,
            notificationListenerGranted = CompatibilityDetector.isNotificationListenerEnabled(context),
            dndCurrentlyOn = dndOn,
            suppressedCount = prefs.focusSuppressedCount,
            ringerModeLabel = ringerLabel
        )
    }

    fun setFocusMode(context: Context, enable: Boolean): Pair<Boolean, String> {
        val prefs = DespertarApp.instance.prefs
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        if (enable) {
            val msgs = mutableListOf<String>()
            prefs.focusSuppressedCount = 0
            prefs.focusModeActive = true

            if (prefs.focusAutoDnd) {
                if (nm.isNotificationPolicyAccessGranted) {
                    prefs.focusPreviousInterruptionFilter = nm.currentInterruptionFilter
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    msgs.add("No Molestar activado (Prioridad).")
                } else {
                    msgs.add("Falta permiso de No Molestar; abre Acceso a No Molestar para activarlo automáticamente.")
                }
            }

            if (prefs.focusMuteNotifications && nm.isNotificationPolicyAccessGranted) {
                val curNotif = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
                prefs.focusPreviousNotifVolume = curNotif
                runCatching { am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 0, 0) }
                msgs.add("Volumen de notificaciones silenciado.")
            }

            if (msgs.isEmpty()) msgs.add("Modo Concentración activado.")
            return true to msgs.joinToString(" ")
        } else {
            prefs.focusModeActive = false
            val msgs = mutableListOf<String>()
            if (prefs.autoRestoreFocusSettings && nm.isNotificationPolicyAccessGranted) {
                val prev = prefs.focusPreviousInterruptionFilter
                if (prev != -1) {
                    runCatching { nm.setInterruptionFilter(prev) }
                    prefs.focusPreviousInterruptionFilter = -1
                    msgs.add("No Molestar restaurado.")
                }
                val prevVol = prefs.focusPreviousNotifVolume
                if (prevVol != -1) {
                    runCatching { am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, prevVol, 0) }
                    prefs.focusPreviousNotifVolume = -1
                    msgs.add("Volumen de notificaciones restaurado.")
                }
            }
            if (msgs.isEmpty()) msgs.add("Modo Concentración desactivado.")
            return true to msgs.joinToString(" ")
        }
    }

    fun openDndSettings(context: Context) {
        val intent = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val targets = listOf(
            Intent("android.settings.ZEN_MODE_SETTINGS"),
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
            Intent(Settings.ACTION_SOUND_SETTINGS)
        )
        for (i in targets) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (context.packageManager.resolveActivity(i, 0) != null) {
                runCatching { context.startActivity(i); return }
            }
        }
        runCatching { context.startActivity(intent) }
    }

    fun openSoundSettings(context: Context) {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openNotificationSettings(context: Context) {
        runCatching {
            context.startActivity(Intent("android.settings.ALL_APPS_NOTIFICATION_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
