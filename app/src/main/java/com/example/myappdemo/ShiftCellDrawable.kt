package com.example.myappdemo

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * 日历格子背景：圆角单色，或左右平分的双色（左 A 右 B）；
 * 今天时额外描一圈高亮边框。
 */
class ShiftCellDrawable(
    private val leftColor: Int,
    private val rightColor: Int?,
    private val borderColor: Int?,
    private val cornerRadius: Float,
    private val borderWidth: Float
) : Drawable() {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = borderWidth
    }
    private val rect = RectF()
    private val clipPath = Path()

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        val inset = if (borderColor != null) borderWidth / 2f else 0f
        rect.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        clipPath.reset()
        clipPath.addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)

        val save = canvas.save()
        canvas.clipPath(clipPath)
        fillPaint.color = leftColor
        if (rightColor == null) {
            canvas.drawRect(rect, fillPaint)
        } else {
            val middle = rect.centerX()
            canvas.drawRect(rect.left, rect.top, middle, rect.bottom, fillPaint)
            fillPaint.color = rightColor
            canvas.drawRect(middle, rect.top, rect.right, rect.bottom, fillPaint)
        }
        canvas.restoreToCount(save)

        if (borderColor != null) {
            borderPaint.color = borderColor
            canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        borderPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        borderPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
