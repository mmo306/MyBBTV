package com.mmo306.mybbtv.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.widget.TextView

/** 带描边的文字（先画黑色描边再画填充），保证在亮画面/封面/视频上的可读性 */
class StrokeTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : TextView(context, attrs) {

    var strokeWidthPx: Float = 4f * context.resources.displayMetrics.density
    var strokeColor: Int = Color.BLACK

    override fun onDraw(canvas: Canvas) {
        val tp: Paint = paint
        val textStr = text?.toString() ?: ""
        if (textStr.isNotEmpty()) {
            val oldColor = tp.color
            val oldStyle = tp.style
            val oldStrokeW = tp.strokeWidth
            val oldStrokeJoin = tp.strokeJoin
            tp.style = Paint.Style.STROKE
            tp.strokeWidth = strokeWidthPx
            tp.strokeJoin = Paint.Join.ROUND
            tp.color = strokeColor
            super.onDraw(canvas)
            tp.style = oldStyle
            tp.strokeWidth = oldStrokeW
            tp.strokeJoin = oldStrokeJoin
            tp.color = oldColor
        }
        super.onDraw(canvas)
    }
}
