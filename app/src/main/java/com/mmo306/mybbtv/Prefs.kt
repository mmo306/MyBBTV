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

    /** 播放方式：0 自动连播 1 单集循环 2 列表循环 3 播完暂停 4 播完退出 */
    var playMode: Int
        get() = sp.getInt("play_mode", 0)
        set(v) = sp.edit().putInt("play_mode", v.coerceIn(0, 4)).apply()

    /** 线路：0 主线路 1 备用线路 */
    var line: Int
        get() = sp.getInt("line", 0)
        set(v) = sp.edit().putInt("line", v.coerceIn(0, 1)).apply()

    /** 解码偏好：0 自动（优先 AVC） 1 优先 AVC 2 优先 HEVC */
    var preferCodec: Int
        get() = sp.getInt("prefer_codec", 0)
        set(v) = sp.edit().putInt("prefer_codec", v.coerceIn(0, 2)).apply()

    /** 缓冲时长：0 短 1 中 2 长 */
    var bufferLevel: Int
        get() = sp.getInt("buffer_level", 1)
        set(v) = sp.edit().putInt("buffer_level", v.coerceIn(0, 2)).apply()

    var alwaysProgress: Boolean
        get() = sp.getBoolean("always_progress", true)
        set(v) = sp.edit().putBoolean("always_progress", v).apply()

    /** 弹幕不透明度百分比 40/60/80/100 */
    var danmakuOpacity: Int
        get() = sp.getInt("danmaku_opacity", 90)
        set(v) = sp.edit().putInt("danmaku_opacity", v.coerceIn(20, 100)).apply()

    /** 弹幕屏蔽词，逗号分隔 */
    var danmakuBlock: String
        get() = sp.getString("danmaku_block", "") ?: ""
        set(v) = sp.edit().putString("danmaku_block", v).apply()

    /** 界面缩放百分比 90/100/110 */
    var appScale: Int
        get() = sp.getInt("app_scale", 100)
        set(v) = sp.edit().putInt("app_scale", v.coerceIn(80, 130)).apply()

    var subtitleOn: Boolean
        get() = sp.getBoolean("subtitle_on", true)
        set(v) = sp.edit().putBoolean("subtitle_on", v).apply()

    var pageSize: Int
        get() = sp.getInt("page_size", 10)
        set(v) = sp.edit().putInt("page_size", v.coerceIn(5, 20)).apply()

    fun danmakuTextSp(): Float = when (danmakuSize) {
        0 -> 17f
        2 -> 25f
        else -> 21f
    }
}
