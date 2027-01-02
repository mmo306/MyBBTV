package com.mmo306.mybbtv.ui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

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

/** 手机（小屏）设备：最小宽度 < 600dp */
fun Context.isPhoneDevice(): Boolean {
    return try {
        val cfg = resources.configuration
        val sw = cfg.smallestScreenWidthDp
        if (sw > 0) sw < 600
        else {
            val dm = resources.displayMetrics
            Math.min(dm.widthPixels, dm.heightPixels) / dm.density < 600
        }
    } catch (_: Exception) {
        false
    }
}

/** 真全屏：隐藏状态栏/导航栏，允许画到刘海区（手机播放时不再出现大黑边） */
fun Activity.immersiveFullscreen() {
    try {
        val w = window
        if (Build.VERSION.SDK_INT >= 28) {
            val lp = w.attributes
            lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            w.attributes = lp
        }
        w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        WindowCompat.setDecorFitsSystemWindows(w, false)
        val ctrl = WindowInsetsControllerCompat(w, w.decorView)
        ctrl.hide(WindowInsetsCompat.Type.systemBars())
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    } catch (_: Exception) {
    }
}
