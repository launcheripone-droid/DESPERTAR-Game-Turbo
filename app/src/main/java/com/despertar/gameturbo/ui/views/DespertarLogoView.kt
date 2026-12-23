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
import android.view.View

/**
 * Custom futuristic glowing "D" with Crown emblem matching the DESPERTAR reference image.
 */
class DespertarLogoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val innerCutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#0A0614")
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val size = minOf(w, h)
        val cx = w / 2f
        val top = (h - size) / 2f

        val grad = LinearGradient(
            cx - size * 0.4f, top,
            cx + size * 0.4f, top + size,
            intArrayOf(
                Color.parseColor("#F5D0FE"),
                Color.parseColor("#C084FC"),
                Color.parseColor("#9333EA"),
                Color.parseColor("#6B21A8")
            ),
            floatArrayOf(0f, 0.35f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        val crownGrad = LinearGradient(
            cx - size * 0.25f, top + size * 0.04f,
            cx + size * 0.25f, top + size * 0.28f,
            intArrayOf(
                Color.parseColor("#FAF5FF"),
                Color.parseColor("#E879F9"),
                Color.parseColor("#A855F7")
            ),
            null,
            Shader.TileMode.CLAMP
        )

        glowPaint.shader = grad
        glowPaint.maskFilter = BlurMaskFilter(size * 0.085f, BlurMaskFilter.Blur.NORMAL)
        mainPaint.shader = grad
        strokePaint.color = Color.parseColor("#F5D0FE")
        strokePaint.strokeWidth = size * 0.02f

        // --- Crown Path ---
        val crown = Path().apply {
            val cw = size * 0.36f
            val baseY = top + size * 0.25f
            val left = cx - cw / 2f
            val right = cx + cw / 2f
            moveTo(left + cw * 0.06f, baseY)
            lineTo(left, top + size * 0.11f)
            lineTo(cx - cw * 0.20f, top + size * 0.18f)
            lineTo(cx, top + size * 0.055f)
            lineTo(cx + cw * 0.20f, top + size * 0.18f)
            lineTo(right, top + size * 0.11f)
            lineTo(right - cw * 0.06f, baseY)
            close()
        }

        // --- Slanted Futuristic "D" Outer Path ---
        val dTop = top + size * 0.29f
        val dBot = top + size * 0.90f
        val dH = dBot - dTop
        val dPath = Path().apply {
            // Top wing serif sweeping in from left
            moveTo(cx - size * 0.41f, dTop + dH * 0.02f)
            lineTo(cx + size * 0.13f, dTop + dH * 0.02f)
            cubicTo(
                cx + size * 0.46f, dTop + dH * 0.02f,
                cx + size * 0.48f, dTop + dH * 0.45f,
                cx + size * 0.32f, dTop + dH * 0.72f
            )
            cubicTo(
                cx + size * 0.20f, dTop + dH * 0.94f,
                cx - size * 0.02f, dBot,
                cx - size * 0.35f, dBot
            )
            lineTo(cx - size * 0.38f, dBot - dH * 0.18f)
            lineTo(cx - size * 0.10f, dBot - dH * 0.18f)
            // Inner bottom cut sweeping up-right
            lineTo(cx - size * 0.26f, dTop + dH * 0.20f)
            lineTo(cx - size * 0.34f, dTop + dH * 0.20f)
            close()
        }

        // Better bold italic gamer D silhouette with hollow angular core
        val gamerD = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            // Outer polygon/curve
            moveTo(cx - size * 0.36f, dTop)
            lineTo(cx + size * 0.14f, dTop)
            cubicTo(
                cx + size * 0.48f, dTop,
                cx + size * 0.50f, dTop + dH * 0.42f,
                cx + size * 0.32f, dTop + dH * 0.74f
            )
            cubicTo(
                cx + size * 0.19f, dTop + dH * 0.95f,
                cx - size * 0.03f, dBot,
                cx - size * 0.34f, dBot
            )
            lineTo(cx - size * 0.43f, dBot)
            lineTo(cx - size * 0.31f, dBot - dH * 0.18f)
            lineTo(cx - size * 0.17f, dTop + dH * 0.21f)
            lineTo(cx - size * 0.39f, dTop + dH * 0.21f)
            close()

            // Inner cutout
            moveTo(cx - size * 0.03f, dTop + dH * 0.22f)
            lineTo(cx + size * 0.09f, dTop + dH * 0.22f)
            cubicTo(
                cx + size * 0.24f, dTop + dH * 0.22f,
                cx + size * 0.25f, dTop + dH * 0.48f,
                cx + size * 0.15f, dTop + dH * 0.67f
            )
            cubicTo(
                cx + size * 0.08f, dTop + dH * 0.79f,
                cx - size * 0.04f, dBot - dH * 0.21f,
                cx - size * 0.16f, dBot - dH * 0.21f
            )
            close()
        }

        // Speed slash accent
        val slash = Path().apply {
            moveTo(cx - size * 0.35f, dTop + dH * 0.32f)
            lineTo(cx - size * 0.10f, dTop + dH * 0.32f)
            lineTo(cx - size * 0.16f, dTop + dH * 0.46f)
            lineTo(cx - size * 0.38f, dTop + dH * 0.46f)
            close()
        }

        // Draw glow bloom first
        canvas.drawPath(gamerD, glowPaint)
        glowPaint.shader = crownGrad
        canvas.drawPath(crown, glowPaint)
        canvas.drawPath(slash, glowPaint)

        // Draw crisp filled shapes
        mainPaint.shader = crownGrad
        canvas.drawPath(crown, mainPaint)
        mainPaint.shader = grad
        canvas.drawPath(gamerD, mainPaint)
        canvas.drawPath(slash, mainPaint)

        // Subtle crisp highlight rim
        strokePaint.alpha = 180
        canvas.drawPath(crown, strokePaint)
        canvas.drawPath(gamerD, strokePaint)

        // Three tiny glowing jewel dots above crown points
        val jewelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFFFFF") }
        val cw = size * 0.36f
        canvas.drawCircle(cx - cw / 2f, top + size * 0.095f, size * 0.018f, jewelPaint)
        canvas.drawCircle(cx, top + size * 0.04f, size * 0.023f, jewelPaint)
        canvas.drawCircle(cx + cw / 2f, top + size * 0.095f, size * 0.018f, jewelPaint)
        // Suppress unused warnings cleanly
        innerCutPaint.alpha = 255
        dPath.isEmpty
    }
}
