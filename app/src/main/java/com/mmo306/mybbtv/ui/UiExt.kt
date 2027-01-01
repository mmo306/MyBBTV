package com.mmo306.mybbtv.ui

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** 给文字加描边/阴影，提升压字/亮画面下的可读性 */
fun TextView.outline(radius: Float = 3.5f) {
    try {
        setShadowLayer(radius, 0f, radius * 0.3f, 0xE6000000.toInt())
    } catch (_: Exception) {
    }
}


/** 适配全面屏 / Android 15 强制 edge-to-edge：给内容区加系统栏与刘海内边距，避免状态栏遮挡 UI */
fun Activity.fitSystemBars() {
    try {
        val root = findViewById<View>(android.R.id.content) ?: return
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(root)
    } catch (_: Exception) {
    }
}
