package com.mmo306.mybbtv

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
    }

    var qn: Int
        get() = sp.getInt("qn", 127)
        set(v) = sp.edit().putInt("qn", v).apply()

    var danmakuOn: Boolean
        get() = sp.getBoolean("danmaku", true)
        set(v) = sp.edit().putBoolean("danmaku", v).apply()

    /** 弹幕显示区域占屏幕高度的百分比（默认 20） */
    var danmakuArea: Int
        get() = sp.getInt("danmaku_area", 20)
        set(v) = sp.edit().putInt("danmaku_area", v.coerceIn(5, 100)).apply()

    var danmakuSize: Int
        get() = sp.getInt("danmaku_size", 1)
        set(v) = sp.edit().putInt("danmaku_size", v.coerceIn(0, 2)).apply()

    var danmakuColor: Boolean
        get() = sp.getBoolean("danmaku_color", true)
        set(v) = sp.edit().putBoolean("danmaku_color", v).apply()

    var autoNext: Boolean
        get() = sp.getBoolean("auto_next", true)
        set(v) = sp.edit().putBoolean("auto_next", v).apply()

    var fillScreen: Boolean
        get() = sp.getBoolean("fill_screen", false)
        set(v) = sp.edit().putBoolean("fill_screen", v).apply()

    var pageSize: Int
        get() = sp.getInt("page_size", 10)
        set(v) = sp.edit().putInt("page_size", v.coerceIn(5, 20)).apply()

    fun danmakuTextSp(): Float = when (danmakuSize) {
        0 -> 17f
        2 -> 25f
        else -> 21f
    }
}
