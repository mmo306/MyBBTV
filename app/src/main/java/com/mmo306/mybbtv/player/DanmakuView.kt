package com.mmo306.mybbtv.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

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
    private var source: List<Danmaku> = emptyList()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val density = resources.displayMetrics.density
    private val durationMs = 9000L
    private var laneCount = 0

    /** 弹幕显示区域占视图高度比例，默认 0.2（屏幕五分之一） */
    var areaRatio: Float = 0.2f
        set(value) {
            field = value.coerceIn(0.05f, 1f)
            buildLines()
        }

    /** 彩色弹幕开关 */
    var colorful: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    /** 不透明度 0.2-1.0 */
    var opacity: Float = 0.9f
        set(value) {
            field = value.coerceIn(0.2f, 1f)
            invalidate()
        }

    /** 屏蔽词（逗号分隔） */
    var blockWords: String = ""
        set(value) {
            field = value
            buildLines()
        }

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

    fun setTextSizeSp(sp: Float) {
        val ts = sp * resources.displayMetrics.scaledDensity
        fillPaint.textSize = ts
        strokePaint.textSize = ts
        buildLines()
        invalidate()
    }

    fun setDanmaku(list: List<Danmaku>) {
        source = list
        buildLines()
        invalidate()
    }

    fun clear() {
        source = emptyList()
        lines.clear()
        invalidate()
    }

    private fun buildLines() {
        lines.clear()
        if (source.isEmpty() || height <= 0 || width <= 0) return
        val ts = fillPaint.textSize
        val lh = ts * 1.45f
        val area = height * areaRatio
        laneCount = max(1, (area / lh).toInt())
        val freeAt = LongArray(laneCount) { -1L }
        val blocks = blockWords.split(",", "，").map { it.trim() }.filter { it.isNotEmpty() }
        val sorted = source.sortedBy { it.timeMs }
        for (d in sorted) {
            if (d.mode == 4 || d.mode == 5) continue
            if (blocks.any { d.text.contains(it) }) continue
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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildLines()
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
        val ts = fillPaint.textSize
        val lh = ts * 1.45f
        val top = h * 0.03f
        val areaBottom = h * areaRatio
        for (l in lines) {
            val t = now - l.timeMs
            if (t < 0 || t > durationMs) continue
            val y = top + l.lane * lh + ts
            if (y > areaBottom + ts) continue
            val x = w - t * (w + l.width) / dur
            // 描边也跟随不透明度设置，否则拉低透明度时黑边仍不透明，看着像没生效
            strokePaint.alpha = (0xCC * opacity).toInt().coerceIn(24, 0xCC)
            canvas.drawText(l.text, x, y, strokePaint)
            val alpha = (255 * opacity).toInt().coerceIn(30, 255) shl 24
            fillPaint.color = alpha or (if (colorful) (l.color and 0xFFFFFF) else 0xFFFFFF)
            canvas.drawText(l.text, x, y, fillPaint)
        }
    }
}
