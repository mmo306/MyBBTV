package com.mmo306.mybbtv.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.widget.FrameLayout

/** 16:9 封面容器：按宽度算高度（不依赖布局完成后的回调），子 View 圆角裁切 */
class CoverBox @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    var ratio = 9f / 16f
        set(v) {
            field = v
            requestLayout()
        }
    private val path = Path()
    private val rect = RectF()
    private val radius = 12f * resources.displayMetrics.density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = if (w > 0) (w * ratio).toInt() else MeasureSpec.getSize(heightMeasureSpec)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (width > 0 && height > 0 && radius > 0f) {
            path.reset()
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            path.addRoundRect(rect, radius, radius, Path.Direction.CW)
            val save = canvas.save()
            canvas.clipPath(path)
            super.dispatchDraw(canvas)
            canvas.restoreToCount(save)
        } else {
            super.dispatchDraw(canvas)
        }
    }
}
