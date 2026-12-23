package com.despertar.gameturbo.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.despertar.gameturbo.service.ScreenRecordService

/**
 * Lightweight transparent activity solely for requesting Android's MediaProjection user consent
 * when triggered from the floating gamer sidebar or quick tools.
 */
class MediaProjectionRequestActivity : AppCompatActivity() {

    private var screenshotOnly = false
    private var includeAudio = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screenshotOnly = intent.getBooleanExtra(EXTRA_SCREENSHOT_ONLY, false)
        includeAudio = intent.getBooleanExtra(EXTRA_INCLUDE_AUDIO, false)

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_MEDIA_PROJECTION && resultCode == Activity.RESULT_OK && data != null) {
            ScreenRecordService.startWithResult(
                this,
                resultCode,
                data,
                screenshotOnly = screenshotOnly,
                includeAudio = includeAudio
            )
        }
        finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        private const val REQ_MEDIA_PROJECTION = 9101
        private const val EXTRA_SCREENSHOT_ONLY = "screenshot_only"
        private const val EXTRA_INCLUDE_AUDIO = "include_audio"

        fun launch(context: Context, screenshotOnly: Boolean, includeAudio: Boolean = false) {
            val intent = Intent(context, MediaProjectionRequestActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_SCREENSHOT_ONLY, screenshotOnly)
                putExtra(EXTRA_INCLUDE_AUDIO, includeAudio)
            }
            context.startActivity(intent)
        }
    }
}
