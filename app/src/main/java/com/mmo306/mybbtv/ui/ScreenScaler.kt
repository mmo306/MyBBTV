package com.mmo306.mybbtv.ui

import android.content.Context
import android.content.res.Configuration
import com.mmo306.mybbtv.Prefs

/**
 * 以 960dp 为设计画布宽度，按实际屏幕像素宽度等比设置 density，
 * 让字号、间距、控件尺寸随分辨率同步缩放（1080p / 720p / 4K 表现一致）。
 */
object ScreenScaler {
    private const val DESIGN_WIDTH_DP = 960f

    fun wrap(base: Context): Context {
        return try {
            val dm = base.resources.displayMetrics
            val w = dm.widthPixels
            if (w <= 0) return base
            val scale = try {
                Prefs.appScale / 100f
            } catch (_: Throwable) {
                1f
            }
            val targetDensity = w / DESIGN_WIDTH_DP * (1f / scale)
            val cfg = Configuration(base.resources.configuration)
            val dpi = (targetDensity * 160f).toInt()
            cfg.densityDpi = dpi
            val ctx = base.createConfigurationContext(cfg)
            val ndm = ctx.resources.displayMetrics
            ndm.density = targetDensity
            ndm.scaledDensity = targetDensity
            ndm.densityDpi = dpi
            ctx
        } catch (e: Exception) {
            base
        }
    }
}
