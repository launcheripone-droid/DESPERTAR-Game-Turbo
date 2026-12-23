package com.despertar.gameturbo.ui.views

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * Chamfered angular cyberpunk panel frame matching the DESPERTAR Game Turbo reference image.
 */
class CyberFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var chamferPx: Float = 26f * resources.displayMetrics.density
    var panelAlpha: Int = 236
        set(value) {
            field = value.coerceIn(120, 255)
            invalidate()
        }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f * resources.displayMetrics.density
        color = Color.parseColor("#9333EA")
    }
    private val outerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * resources.displayMetrics.density
    }
    private val innerHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.0f * resources.displayMetrics.density
        color = Color.parseColor("#66E9D5FF")
    }

    init {
        setWillNotDraw(false)
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        glowBorderPaint.maskFilter = BlurMaskFilter(8f * resources.displayMetrics.density, BlurMaskFilter.Blur.NORMAL)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) {
            super.onDraw(canvas)
            return
        }
        val pad = 6f * resources.displayMetrics.density
        val c = minOf(chamferPx, w * 0.14f, h * 0.08f)

        val path = Path().apply {
            moveTo(pad + c, pad)
            lineTo(w - pad - c, pad)
            lineTo(w - pad, pad + c)
            lineTo(w - pad, h - pad - c)
            lineTo(w - pad - c, h - pad)
            lineTo(pad + c, h - pad)
            lineTo(pad, h - pad - c)
            lineTo(pad, pad + c)
            close()
        }

        val innerPad = pad + 4f * resources.displayMetrics.density
        val ic = (c * 0.85f)
        val innerPath = Path().apply {
            moveTo(innerPad + ic, innerPad)
            lineTo(w - innerPad - ic, innerPad)
            lineTo(w - innerPad, innerPad + ic)
            lineTo(w - innerPad, h - innerPad - ic)
            lineTo(w - innerPad - ic, h - innerPad)
            lineTo(innerPad + ic, h - innerPad)
            lineTo(innerPad, h - innerPad - ic)
            lineTo(innerPad, innerPad + ic)
            close()
        }

        bgPaint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(
                Color.argb(panelAlpha, 14, 7, 28),
                Color.argb(panelAlpha, 6, 3, 14),
                Color.argb(panelAlpha, 18, 7, 36)
            ),
            null,
            Shader.TileMode.CLAMP
        )

        outerBorderPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.parseColor("#E879F9"),
                Color.parseColor("#A855F7"),
                Color.parseColor("#6D28D9"),
                Color.parseColor("#C084FC")
            ),
            null,
            Shader.TileMode.CLAMP
        )

        canvas.drawPath(path, glowBorderPaint)
        canvas.drawPath(path, bgPaint)
        canvas.drawPath(path, outerBorderPaint)
        canvas.drawPath(innerPath, innerHighlightPaint)

        super.onDraw(canvas)
    }
}
