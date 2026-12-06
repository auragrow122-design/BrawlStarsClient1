package com.asxar.azam.projection

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.min
import kotlin.math.roundToInt

class EnemyHighlightOverlay(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var overlayView: HighlightCanvasView? = null
    private var attached = false

    fun update(
        boxes: List<DetectedVisualBox>,
        enabled: Boolean,
        alertPulse: Boolean
    ) {
        if (!enabled || !Settings.canDrawOverlays(context)) {
            hide()
            return
        }

        if (!attached) {
            attach()
        }
        overlayView?.updateDetections(boxes, alertPulse)
    }

    private fun attach() {
        if (attached || !Settings.canDrawOverlays(context)) return

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val view = HighlightCanvasView(context)
        runCatching {
            windowManager.addView(view, params)
            overlayView = view
            attached = true
        }
    }

    fun hide() {
        val view = overlayView
        if (attached && view != null) {
            runCatching { windowManager.removeView(view) }
        }
        overlayView = null
        attached = false
    }

    private class HighlightCanvasView(context: Context) : View(context) {

        private var boxes: List<DetectedVisualBox> = emptyList()
        private var showAlert: Boolean = false

        private val redStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF2E4C")
            style = Paint.Style.STROKE
            strokeWidth = dp(2.5f)
        }

        private val blueInnerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#00D2FF")
            style = Paint.Style.STROKE
            strokeWidth = dp(1.4f)
        }

        private val fillTint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(34, 255, 46, 76)
            style = Paint.Style.FILL
        }

        private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 10, 14, 23)
            style = Paint.Style.FILL
        }

        private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F1F5F9")
            textSize = sp(11f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        private val alertBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(225, 18, 8, 16)
            style = Paint.Style.FILL
        }

        private val alertBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF2E4C")
            style = Paint.Style.STROKE
            strokeWidth = dp(1.8f)
        }

        private val alertText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF2E4C")
            textSize = sp(12f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        fun updateDetections(newBoxes: List<DetectedVisualBox>, alertPulse: Boolean) {
            boxes = newBoxes
            showAlert = alertPulse
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            for (box in boxes) {
                val left = box.leftNorm * w
                val top = box.topNorm * h
                val right = box.rightNorm * w
                val bottom = box.bottomNorm * h
                val rect = RectF(left, top, right, bottom)

                canvas.drawRect(rect, fillTint)
                canvas.drawRect(rect, blueInnerStroke)

                val corner = min((right - left), (bottom - top)) * 0.28f
                // Top-left bracket
                canvas.drawLine(left, top, left + corner, top, redStroke)
                canvas.drawLine(left, top, left, top + corner, redStroke)
                // Top-right bracket
                canvas.drawLine(right, top, right - corner, top, redStroke)
                canvas.drawLine(right, top, right, top + corner, redStroke)
                // Bottom-left bracket
                canvas.drawLine(left, bottom, left + corner, bottom, redStroke)
                canvas.drawLine(left, bottom, left, bottom - corner, redStroke)
                // Bottom-right bracket
                canvas.drawLine(right, bottom, right - corner, bottom, redStroke)
                canvas.drawLine(right, bottom, right, bottom - corner, redStroke)

                val badge = "TARGET #${box.id} ${(box.confidence * 100).roundToInt()}%"
                val textW = labelText.measureText(badge)
                val padX = dp(6f)
                val pillTop = (top - dp(20f)).coerceAtLeast(dp(4f))
                val pillRect = RectF(left, pillTop, left + textW + padX * 2, pillTop + dp(17f))
                canvas.drawRoundRect(pillRect, dp(4f), dp(4f), labelBg)
                canvas.drawRoundRect(pillRect, dp(4f), dp(4f), blueInnerStroke)
                canvas.drawText(badge, left + padX, pillTop + dp(12.5f), labelText)
            }

            if (showAlert && boxes.isNotEmpty()) {
                val bannerW = dp(236f)
                val bannerH = dp(30f)
                val bx = (w - bannerW) / 2f
                val by = dp(38f)
                val bannerRect = RectF(bx, by, bx + bannerW, by + bannerH)
                canvas.drawRoundRect(bannerRect, dp(10f), dp(10f), alertBg)
                canvas.drawRoundRect(bannerRect, dp(10f), dp(10f), alertBorder)
                canvas.drawText(
                    "DETECTION ALERT · ${boxes.size} ENEMY",
                    w / 2f,
                    by + dp(19.5f),
                    alertText
                )
            }
        }

        private fun dp(value: Float): Float =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

        private fun sp(value: Float): Float =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
    }
}
