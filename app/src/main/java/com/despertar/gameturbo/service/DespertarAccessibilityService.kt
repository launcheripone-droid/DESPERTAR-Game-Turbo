package com.despertar.gameturbo.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import com.despertar.gameturbo.util.MediaSaveHelper
import java.util.concurrent.Executors

/**
 * Optional AccessibilityService used STRICTLY for instant global screenshots on Android 11+
 * (API 30+) when the user explicitly enables it in Android Accessibility Settings.
 */
class DespertarAccessibilityService : AccessibilityService() {

    private val executor = Executors.newSingleThreadExecutor()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally no-op: we do not scrape or read screen content.
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        executor.shutdownNow()
        super.onDestroy()
    }

    fun captureScreenshot(callback: (Boolean, String) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                executor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBuffer = screenshot.hardwareBuffer
                        val colorSpace = screenshot.colorSpace
                        val hwBitmap = Bitmap.wrapHardwareBuffer(hwBuffer, colorSpace)
                        val softBitmap = hwBitmap?.copy(Bitmap.Config.ARGB_8888, false)
                        hwBuffer.close()
                        if (softBitmap != null) {
                            val saved = MediaSaveHelper.saveScreenshot(this@DespertarAccessibilityService, softBitmap)
                            softBitmap.recycle()
                            callback(saved.first, saved.second)
                        } else {
                            callback(false, "No se pudo convertir la captura.")
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        callback(false, "Error al capturar pantalla (código $errorCode).")
                    }
                }
            )
        } else {
            callback(false, "La captura directa por accesibilidad requiere Android 11+.")
        }
    }

    companion object {
        @Volatile
        var instance: DespertarAccessibilityService? = null
            private set
    }
}
