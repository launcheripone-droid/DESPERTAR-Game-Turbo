package com.despertar.gameturbo.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * Interactive real X/Y touch test surface for Sensibilidad screen.
 * Measures real touch delta X, delta Y, and velocity — no fake numbers.
 */
class TouchTestPadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onDeltaChanged: ((dx: Float, dy: Float, speedPxPerSec: Float) -> Unit)? = null

    private val trail = Path()
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A1B47")
        strokeWidth = 1.5f
    }
    private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6D28D9")
        strokeWidth = 2.5f
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E879F9")
        style = Paint.Style.STROKE
        strokeWidth = 5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFFFFF")
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C4B5FD")
        textSize = 11f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
    }

    private var lastX = 0f
    private var lastY = 0f
    private var currentX = -1f
    private var currentY = -1f
    private var lastTime = 0L

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val step = 48f * resources.displayMetrics.density / 2f
        var gx = 0f
        while (gx < w) {
            canvas.drawLine(gx, 0f, gx, h, gridPaint)
            gx += step
        }
        var gy = 0f
        while (gy < h) {
            canvas.drawLine(0f, gy, w, gy, gridPaint)
            gy += step
        }
        canvas.drawLine(0f, h / 2f, w, h / 2f, axisPaint)
        canvas.drawLine(w / 2f, 0f, w / 2f, h, axisPaint)

        if (currentX < 0f) {
            canvas.drawText("DESLIZA AQUÍ PARA MEDIR RESPUESTA TÁCTIL X / Y", w / 2f, h / 2f - 10f, textPaint)
        } else {
            canvas.drawPath(trail, trailPaint)
            canvas.drawCircle(currentX, currentY, 10f, dotPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                trail.reset()
                trail.moveTo(event.x, event.y)
                lastX = event.x
                lastY = event.y
                currentX = event.x
                currentY = event.y
                lastTime = event.eventTime
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastX
                val dy = event.y - lastY
                val dtMs = (event.eventTime - lastTime).coerceAtLeast(1L)
                val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                val speed = (dist / dtMs) * 1000f
                if (abs(dx) > 0.5f || abs(dy) > 0.5f) {
                    trail.lineTo(event.x, event.y)
                    lastX = event.x
                    lastY = event.y
                    currentX = event.x
                    currentY = event.y
                    lastTime = event.eventTime
                    onDeltaChanged?.invoke(dx, dy, speed)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
