package com.despertar.gameturbo.service

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.despertar.gameturbo.DespertarApp
import com.despertar.gameturbo.R
import com.despertar.gameturbo.util.MediaSaveHelper

class ScreenRecordService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaRecorder: MediaRecorder? = null
    private var pfd: ParcelFileDescriptor? = null
    private var imageReader: ImageReader? = null
    private var savedName: String = ""
    private var savedUri: Uri? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRecordingAndFinish(showToast = true)
                return START_NOT_STICKY
            }
            ACTION_START_RECORD, ACTION_TAKE_SCREENSHOT -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_DATA)
                }
                if (resultCode != Activity.RESULT_OK || data == null) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val isScreenshot = intent.action == ACTION_TAKE_SCREENSHOT
                promoteForeground(isScreenshot)

                val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjection = mpm.getMediaProjection(resultCode, data)
                mediaProjection?.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        stopRecordingAndFinish(showToast = false)
                    }
                }, mainHandler)

                if (isScreenshot) {
                    captureSingleFrame()
                } else {
                    startVideoRecording(intent.getBooleanExtra(EXTRA_INCLUDE_AUDIO, false))
                }
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun promoteForeground(isScreenshot: Boolean) {
        val stopIntent = Intent(this, ScreenRecordService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 42, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, DespertarApp.CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_stat_despertar)
            .setContentTitle(if (isScreenshot) "DESPERTAR • Captura de pantalla" else "DESPERTAR • Grabando pantalla")
            .setContentText(if (isScreenshot) "Guardando imagen…" else "Toca Detener para guardar en Movies/DESPERTAR")
            .setOngoing(!isScreenshot)
            .apply {
                if (!isScreenshot) addAction(0, "Detener", stopPi)
            }
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @Suppress("DEPRECATION")
    private fun getScreenMetrics(): Triple<Int, Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(dm)
        val w = (dm.widthPixels / 2) * 2
        val h = (dm.heightPixels / 2) * 2
        return Triple(w.coerceAtLeast(480), h.coerceAtLeast(480), dm.densityDpi)
    }

    private fun captureSingleFrame() {
        val (w, h, dpi) = getScreenMetrics()
        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "DespertarShot",
            w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            mainHandler
        )
        mainHandler.postDelayed({
            val image = try {
                imageReader?.acquireLatestImage()
            } catch (_: Exception) {
                null
            }
            if (image != null) {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * w
                val padded = Bitmap.createBitmap(w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888)
                padded.copyPixelsFromBuffer(buffer)
                image.close()
                val cropped = Bitmap.createBitmap(padded, 0, 0, w, h)
                if (padded != cropped) padded.recycle()
                val (_, msg) = MediaSaveHelper.saveScreenshot(this, cropped)
                cropped.recycle()
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "No se pudo obtener fotograma de pantalla.", Toast.LENGTH_SHORT).show()
            }
            cleanup()
            stopSelf()
        }, 320L)
    }

    private fun startVideoRecording(includeAudio: Boolean) {
        try {
            val (rawW, rawH, dpi) = getScreenMetrics()
            // Scale cleanly to max ~1280 on long edge for smooth H.264 compatibility across all devices
            val scale = minOf(1f, 1280f / maxOf(rawW, rawH).toFloat())
            val w = (((rawW * scale).toInt() / 2) * 2).coerceAtLeast(480)
            val h = (((rawH * scale).toInt() / 2) * 2).coerceAtLeast(480)

            val (uri, fileName) = MediaSaveHelper.createVideoMediaEntry(this)
            savedUri = uri
            savedName = fileName
            if (uri == null) {
                Toast.makeText(this, "No se pudo crear el archivo de video.", Toast.LENGTH_SHORT).show()
                stopSelf()
                return
            }
            pfd = contentResolver.openFileDescriptor(uri, "rw")
            val fd = pfd?.fileDescriptor ?: run {
                Toast.makeText(this, "Error abriendo destino MP4.", Toast.LENGTH_SHORT).show()
                stopSelf()
                return
            }

            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                if (includeAudio) setAudioSource(MediaRecorder.AudioSource.MIC)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(fd)
                setVideoSize(w, h)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                if (includeAudio) setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setVideoEncodingBitRate(6_000_000)
                setVideoFrameRate(30)
                prepare()
            }
            mediaRecorder = recorder

            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "DespertarRecord",
                w, h, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                recorder.surface,
                null,
                mainHandler
            )
            recorder.start()
            isRecording = true
            recordingStartTimeMs = System.currentTimeMillis()
            Toast.makeText(this, "Grabando pantalla: $savedName", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Error al iniciar grabación: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            cleanup()
            stopSelf()
        }
    }

    private fun stopRecordingAndFinish(showToast: Boolean) {
        val wasRecording = isRecording
        isRecording = false
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
            // May fail if stopped immediately (<0.5s)
        }
        cleanup()
        if (wasRecording && showToast) {
            Toast.makeText(this, "Video guardado en Movies/DESPERTAR/$savedName", Toast.LENGTH_LONG).show()
        }
        stopSelf()
    }

    private fun cleanup() {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaRecorder?.reset() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        runCatching { pfd?.close() }
        pfd = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        isRecording = false
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_RECORD = "com.despertar.gameturbo.action.START_RECORD"
        const val ACTION_TAKE_SCREENSHOT = "com.despertar.gameturbo.action.TAKE_SCREENSHOT"
        const val ACTION_STOP = "com.despertar.gameturbo.action.STOP_RECORD"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "result_data"
        const val EXTRA_INCLUDE_AUDIO = "include_audio"
        private const val NOTIF_ID = 2002

        @Volatile
        var isRecording: Boolean = false
            private set

        @Volatile
        var recordingStartTimeMs: Long = 0L
            private set

        fun stopRecording(context: Context) {
            val intent = Intent(context, ScreenRecordService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }

        fun startWithResult(
            context: Context,
            resultCode: Int,
            data: Intent,
            screenshotOnly: Boolean,
            includeAudio: Boolean
        ) {
            val intent = Intent(context, ScreenRecordService::class.java).apply {
                action = if (screenshotOnly) ACTION_TAKE_SCREENSHOT else ACTION_START_RECORD
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_DATA, data)
                putExtra(EXTRA_INCLUDE_AUDIO, includeAudio)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
