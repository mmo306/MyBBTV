package com.mmo306.mybbtv.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

class DanmakuView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Line(
        val text: String,
        val timeMs: Long,
        val color: Int,
        val lane: Int,
        val width: Float
    )

    private val lines = ArrayList<Line>()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val density = resources.displayMetrics.density
    private val durationMs = 9000L
    private val laneCount = 12

    var positionProvider: () -> Long = { 0L }
    var playing: Boolean = true
    var danmakuEnabled: Boolean = true

    private val ticker = object : Runnable {
        override fun run() {
            invalidate()
            if (playing) postDelayed(this, 33)
        }
    }

    init {
        val ts = 21f * resources.displayMetrics.scaledDensity
        fillPaint.textSize = ts
        fillPaint.color = Color.WHITE
        strokePaint.textSize = ts
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = 3.5f * density
        strokePaint.color = 0xCC000000.toInt()
    }

    val isEmpty: Boolean get() = lines.isEmpty()

    fun setDanmaku(list: List<Danmaku>) {
        lines.clear()
        if (list.isNotEmpty()) {
            val freeAt = LongArray(laneCount) { -1L }
            val sorted = list.sortedBy { it.timeMs }
            for (d in sorted) {
                if (d.mode == 4 || d.mode == 5) continue
                val w = fillPaint.measureText(d.text)
                var lane = -1
                for (i in 0 until laneCount) {
                    if (freeAt[i] <= d.timeMs) {
                        lane = i
                        break
                    }
                }
                if (lane < 0) continue
                freeAt[lane] = d.timeMs + durationMs + 400
                lines.add(Line(d.text, d.timeMs, d.color, lane, w))
            }
        }
        invalidate()
    }

    fun clear() {
        lines.clear()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        playing = true
        removeCallbacks(ticker)
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!danmakuEnabled || lines.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val now = positionProvider()
        val dur = durationMs.toFloat()
        val top = h * 0.045f
        val lh = fillPaint.textSize * 1.45f
        for (l in lines) {
            val t = now - l.timeMs
            if (t < 0 || t > durationMs) continue
            val x = w - t * (w + l.width) / dur
            val y = top + l.lane * lh + fillPaint.textSize
            canvas.drawText(l.text, x, y, strokePaint)
            fillPaint.color = 0xE6000000.toInt() or (l.color and 0xFFFFFF)
            canvas.drawText(l.text, x, y, fillPaint)
        }
    }
}
