package com.mmo306.mybbtv.ui

import android.content.Context
import android.widget.TextView

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** 给文字加描边/阴影，提升压字/亮画面下的可读性 */
fun TextView.outline(radius: Float = 3.5f) {
    try {
        setShadowLayer(radius, 0f, radius * 0.3f, 0xE6000000.toInt())
    } catch (_: Exception) {
    }
}
