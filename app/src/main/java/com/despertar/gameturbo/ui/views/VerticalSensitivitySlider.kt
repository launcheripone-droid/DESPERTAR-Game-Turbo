package com.despertar.gameturbo.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * True vertical touch slider dedicated exclusively to Sensibilidad Y (0–100).
 * Bottom = 0, Top = 100.
 */
class VerticalSensitivitySlider @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var max: Int = 100
    var progress: Int = 50
        set(value) {
            field = value.coerceIn(0, max)
            invalidate()
        }

    var onProgressChanged: ((Int) -> Unit)? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A1B47")
        style = Paint.Style.FILL
    }
    private val activeTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val thumbGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55E879F9")
        style = Paint.Style.FILL
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F0ABFC")
        style = Paint.Style.FILL
    }
    private val thumbCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val trackRect = RectF()
    private val activeRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val d = resources.displayMetrics.density
        val padV = 14f * d
        val trackW = 8f * d
        val cx = w / 2f
        val top = padV
        val bot = h - padV
        val usable = (bot - top).coerceAtLeast(1f)

        trackRect.set(cx - trackW / 2f, top, cx + trackW / 2f, bot)
        canvas.drawRoundRect(trackRect, trackW / 2f, trackW / 2f, trackPaint)

        val ratio = progress.toFloat() / max.coerceAtLeast(1).toFloat()
        val thumbY = bot - usable * ratio

        activeTrackPaint.shader = LinearGradient(
            cx, bot, cx, top,
            Color.parseColor("#7E22CE"),
            Color.parseColor("#E879F9"),
            Shader.TileMode.CLAMP
        )
        activeRect.set(cx - trackW / 2f, thumbY, cx + trackW / 2f, bot)
        canvas.drawRoundRect(activeRect, trackW / 2f, trackW / 2f, activeTrackPaint)

        canvas.drawCircle(cx, thumbY, 14f * d, thumbGlowPaint)
        canvas.drawCircle(cx, thumbY, 9f * d, thumbPaint)
        canvas.drawCircle(cx, thumbY, 3.6f * d, thumbCorePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val d = resources.displayMetrics.density
        val padV = 14f * d
        val top = padV
        val bot = (height - padV).coerceAtLeast(top + 1f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val ratio = ((bot - event.y) / (bot - top)).coerceIn(0f, 1f)
                val newVal = (ratio * max).toInt().coerceIn(0, max)
                if (newVal != progress) {
                    progress = newVal
                    onProgressChanged?.invoke(newVal)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
