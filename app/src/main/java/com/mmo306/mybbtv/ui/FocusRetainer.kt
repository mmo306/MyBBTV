package com.mmo306.mybbtv.ui

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import androidx.recyclerview.widget.RecyclerView

/**
 * 列表快速连续按键时，焦点项可能在滚动/复用中被回收或移出窗口，
 * 系统于是把焦点回退给窗口里的第一个可聚焦控件（或列表第一个条目）。
 * 这里记住最后获得焦点的列表项位置，焦点被意外清掉/跑偏时把它拉回来。
 */
class FocusRetainer(private val rv: RecyclerView) {

    private val handler = Handler(Looper.getMainLooper())
    private var lastPos = 0
    private var lastChild: View? = null
    private var suppressed = false
    private var pending: Runnable? = null

    private fun itemOf(v: View?): View? {
        var item: View? = v
        while (item != null && item.parent !== rv) item = item.parent as? View
        return item
    }

    private fun focusedItemPos(): Int {
        val item = itemOf(rv.findFocus()) ?: return -1
        return try {
            rv.getChildAdapterPosition(item)
        } catch (_: Exception) {
            -1
        }
    }

    private val globalFocus = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
        // 只认 RecyclerView 的直接条目子 View（焦点落在 rv 自身或更深层子 View 时不能当条目查位置）
        val item = itemOf(newFocus) ?: return@OnGlobalFocusChangeListener
        lastChild = item
        val p = try {
            rv.getChildAdapterPosition(item)
        } catch (_: Exception) {
            -1
        }
        if (p >= 0) {
            lastPos = p
            pending?.let { handler.removeCallbacks(it); pending = null }
        }
    }

    private val detach = object : RecyclerView.OnChildAttachStateChangeListener {
        override fun onChildViewAttachedToWindow(view: View) {}
        override fun onChildViewDetachedFromWindow(view: View) {
            if (view !== lastChild) return
            lastChild = null
            if (suppressed) return
            scheduleRestore(90)
        }
    }

    private val rootAttach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            v.viewTreeObserver.addOnGlobalFocusChangeListener(globalFocus)
        }

        override fun onViewDetachedFromWindow(v: View) {
            v.viewTreeObserver.removeOnGlobalFocusChangeListener(globalFocus)
            pending?.let { handler.removeCallbacks(it); pending = null }
        }
    }

    init {
        rv.addOnChildAttachStateChangeListener(detach)
        rv.addOnAttachStateChangeListener(rootAttach)
        if (rv.isAttachedToWindow) {
            rv.viewTreeObserver.addOnGlobalFocusChangeListener(globalFocus)
        }
    }

    /** 列表头部插入/删除条目后同步记住的位置 */
    fun offset(delta: Int) {
        lastPos = (lastPos + delta).coerceAtLeast(0)
    }

    /** 数据整体换掉/切换页签时调用：不把旧焦点拉回来 */
    fun reset(pos: Int = 0, holdMs: Long = 180) {
        pending?.let { handler.removeCallbacks(it); pending = null }
        lastPos = pos
        lastChild = null
        suppressed = true
        handler.postDelayed({ suppressed = false }, holdMs)
    }

    /** 数据控件处于切换中，暂时不要自动拉回焦点 */
    fun hold(ms: Long = 180) {
        suppressed = true
        handler.postDelayed({ suppressed = false }, ms)
    }

    /** 主动把焦点放回指定条目（数据刷新后保留焦点用） */
    fun refocus(pos: Int, delay: Long = 50) {
        lastPos = pos
        suppressed = false
        pending?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            pending = null
            if (!rv.isAttachedToWindow || rv.windowVisibility != View.VISIBLE || !rv.isShown) return@Runnable
            val n = rv.adapter?.itemCount ?: 0
            if (n <= 0) return@Runnable
            tryFocus(lastPos.coerceIn(0, n - 1), 8)
        }
        pending = r
        handler.postDelayed(r, delay)
    }

    fun lastPosition(): Int = lastPos

    private fun scheduleRestore(delay: Long) {
        pending?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            pending = null
            if (suppressed) return@Runnable
            if (!rv.isAttachedToWindow || rv.windowVisibility != View.VISIBLE || !rv.isShown) return@Runnable
            val n = rv.adapter?.itemCount ?: 0
            if (n <= 0) return@Runnable
            tryFocus(lastPos.coerceIn(0, n - 1), 8)
        }
        pending = r
        handler.postDelayed(r, delay)
    }

    private fun tryFocus(pos: Int, tries: Int) {
        if (suppressed) return
        if (!rv.isShown) return
        val n = rv.adapter?.itemCount ?: 0
        if (n <= 0) return
        val p = pos.coerceIn(0, n - 1)
        // 只看当前焦点是不是就在目标条目上（rv.hasFocus() 可能在错误条目上时也为 true）
        if (focusedItemPos() == p) return
        val vh = rv.findViewHolderForAdapterPosition(p)
        if (vh != null) {
            vh.itemView.requestFocus()
            return
        }
        // 条目已被滚出屏幕：滚回去再试（只滚一次，避免反复跳动）
        if (tries == 8) rv.scrollToPosition(p)
        if (tries > 0) handler.postDelayed({ tryFocus(p, tries - 1) }, 40)
    }
}

internal fun isInside(parent: View, child: View?): Boolean {
    var v: Any? = child
    while (v is View) {
        if (v === parent) return true
        v = v.parent
    }
    return false
}
