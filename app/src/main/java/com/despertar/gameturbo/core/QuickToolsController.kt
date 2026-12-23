package com.despertar.gameturbo.core

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.Settings

object QuickToolsController {

    fun getScreenBrightness(context: Context): Int = try {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            .coerceIn(0, 255)
    } catch (_: Exception) {
        128
    }

    fun isAutoBrightness(context: Context): Boolean = try {
        Settings.System.getInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        ) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    } catch (_: Exception) {
        true
    }

    fun setScreenBrightness(context: Context, value: Int): Boolean {
        if (!Settings.System.canWrite(context)) return false
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value.coerceIn(5, 255)
            )
        } catch (_: Exception) {
            false
        }
    }

    fun setAutoBrightness(context: Context, enabled: Boolean): Boolean {
        if (!Settings.System.canWrite(context)) return false
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                if (enabled) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
        } catch (_: Exception) {
            false
        }
    }

    fun isAutoRotateEnabled(context: Context): Boolean = try {
        Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
    } catch (_: Exception) {
        true
    }

    fun setAutoRotate(context: Context, enabled: Boolean): Boolean {
        if (!Settings.System.canWrite(context)) return false
        return try {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (enabled) 1 else 0
            )
        } catch (_: Exception) {
            false
        }
    }

    fun getVolume(context: Context, streamType: Int): Pair<Int, Int> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getStreamVolume(streamType) to am.getStreamMaxVolume(streamType).coerceAtLeast(1)
    }

    fun setVolume(context: Context, streamType: Int, value: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(streamType)
        runCatching { am.setStreamVolume(streamType, value.coerceIn(0, max), 0) }
    }

    fun openQuickSystemSetting(context: Context, action: String) {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (context.packageManager.resolveActivity(intent, 0) != null) {
            runCatching { context.startActivity(intent) }
        } else {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
