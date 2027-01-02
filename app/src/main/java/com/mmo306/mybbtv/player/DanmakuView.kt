package com.mmo306.mybbtv.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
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
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val density = resources.displayMetrics.density
    private val durationMs = 9000L
    private var laneCount = 0

    // 平滑时间基准：播放器 position 更新是跳变的，这里用系统时钟插值，避免弹幕一跳一跳/闪烁
    private var anchorMediaMs = -1L
    private var anchorRealMs = 0L
    private var lastRawPos = -1L

    /** 弹幕显示区域占视图高度比例，默认 0.2（屏幕五分之一） */
    var areaRatio: Float = 0.2f
        set(value) {
            field = value.coerceIn(0.05f, 1f)
            buildLines()
        }

    /** 原版弹幕颜色开关（关=统一柔和亮白色） */
    var colorful: Boolean = false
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
        set(value) {
            field = value
            removeCallbacks(ticker)
            if (isAttachedToWindow) post(ticker)
            invalidate()
        }
    var danmakuEnabled: Boolean = true

    private var tickerRunning = false
    private val ticker = object : Runnable {
        override fun run() {
            tickerRunning = true
            invalidate()
            if (isAttachedToWindow) {
                postDelayed(this, if (playing) 16 else 120)
            } else {
                tickerRunning = false
            }
        }
    }

    init {
        try {
            // 圆润字体（设备不支持时回退默认字体）
            fillPaint.typeface = Typeface.create("sans-serif-rounded", Typeface.NORMAL)
        } catch (_: Exception) {
        }
        val ts = 21f * resources.displayMetrics.scaledDensity
        applyTextSize(ts)
        fillPaint.color = Color.WHITE
    }

    private fun applyTextSize(ts: Float) {
        fillPaint.textSize = ts
        strokePaint.textSize = ts
        strokePaint.strokeWidth = ts * 0.07f
    }

    val isEmpty: Boolean get() = lines.isEmpty()

    fun setTextSizeSp(sp: Float) {
        val ts = sp * resources.displayMetrics.scaledDensity
        applyTextSize(ts)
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
        removeCallbacks(ticker)
        post(ticker)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(ticker)
        super.onDetachedFromWindow()
    }

    private fun smoothNow(): Long {
        val raw = positionProvider()
        val real = SystemClock.elapsedRealtime()
        if (!playing) {
            lastRawPos = raw
            anchorMediaMs = raw
            anchorRealMs = real
            return raw
        }
        if (anchorMediaMs < 0 || raw != lastRawPos) {
            // 播放器上报了新的位置（正常推进/跳转）：重新对齐
            lastRawPos = raw
            anchorMediaMs = raw
            anchorRealMs = real
            return raw
        }
        val est = anchorMediaMs + (real - anchorRealMs)
        // 偏差超过 400ms（暂停恢复/卡顿）就直接用播放器值
        if (kotlin.math.abs(est - raw) > 400) {
            anchorMediaMs = raw
            anchorRealMs = real
            return raw
        }
        return est
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!danmakuEnabled || lines.isEmpty()) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val now = smoothNow()
        val dur = durationMs.toFloat()
        val ts = fillPaint.textSize
        val lh = ts * 1.45f
        val top = h * 0.03f
        val areaBottom = h * areaRatio
        val alpha = ((255 * opacity).toInt().coerceIn(30, 255)) shl 24
        val white = Color.rgb(0xF5, 0xF7, 0xFA)
        // 亮背景下的可读性：用浅灰色描边（不再垫底色），描边同样跟随不透明度
        val strokeAlpha = ((255 * opacity).toInt().coerceIn(30, 255)) shl 24
        val lightGray = Color.rgb(0xD2, 0xD6, 0xDA)
        strokePaint.color = strokeAlpha or lightGray
        for (l in lines) {
            val t = now - l.timeMs
            if (t < 0 || t > durationMs) continue
            val y = top + l.lane * lh + ts
            if (y > areaBottom + ts) continue
            val x = w - t * (w + l.width) / dur
            canvas.drawText(l.text, x, y, strokePaint)
            fillPaint.color = alpha or (if (colorful) (l.color and 0xFFFFFF) else white)
            canvas.drawText(l.text, x, y, fillPaint)
        }
    }
}
