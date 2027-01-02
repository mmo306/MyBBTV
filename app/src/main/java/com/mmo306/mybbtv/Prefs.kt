package com.mmo306.mybbtv

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
    }

    var qn: Int
        get() = sp.getInt("qn", 64)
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
        get() = sp.getBoolean("danmaku_color", false)
        set(v) = sp.edit().putBoolean("danmaku_color", v).apply()

    /** 弹幕不透明度百分比 */
    var danmakuOpacity: Int
        get() = sp.getInt("danmaku_opacity", 90)
        set(v) = sp.edit().putInt("danmaku_opacity", v.coerceIn(20, 100)).apply()

    var danmakuBlock: String
        get() = sp.getString("danmaku_block", "") ?: ""
        set(v) = sp.edit().putString("danmaku_block", v).apply()

    /** 全屏横条模式：0 推荐（相关推荐） 1 投稿（UP 主作品） */
    var stripMode: Int
        get() = sp.getInt("strip_mode", 0)
        set(v) = sp.edit().putInt("strip_mode", v.coerceIn(0, 1)).apply()

    var subtitleOn: Boolean
        get() = sp.getBoolean("subtitle_on", true)
        set(v) = sp.edit().putBoolean("subtitle_on", v).apply()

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

    /** 免登录 1080P（try_look） */
    var tryLook: Boolean
        get() = sp.getBoolean("try_look", true)
        set(v) = sp.edit().putBoolean("try_look", v).apply()

    /** 首页推荐来源：0 Web 端 1 桌面端/PC 2 App 端 */
    var feedSource: Int
        get() = sp.getInt("feed_source", 0)
        set(v) = sp.edit().putInt("feed_source", v.coerceIn(0, 2)).apply()

    var pageSize: Int
        get() = sp.getInt("page_size", 10)
        set(v) = sp.edit().putInt("page_size", v.coerceIn(5, 20)).apply()

    /** 解码偏好：0 自动（优先 AVC） 1 优先 AVC 2 优先 HEVC 3 优先 AV1 */
    var preferCodec: Int
        get() = sp.getInt("prefer_codec", 0)
        set(v) = sp.edit().putInt("prefer_codec", v.coerceIn(0, 3)).apply()

    /** 开启硬解（默认开） */
    var hwDecode: Boolean
        get() = sp.getBoolean("hw_decode", true)
        set(v) = sp.edit().putBoolean("hw_decode", v).apply()

    /** CDN 选择：0 自动 1 阿里云(ali) 2 华为云(hw) 3 腾讯云(cos) */
    var cdn: Int
        get() = sp.getInt("cdn", 0)
        set(v) = sp.edit().putInt("cdn", v.coerceIn(0, 3)).apply()

    /** 缓冲时长（秒） */
    var bufferSec: Int
        get() = sp.getInt("buffer_sec", 16)
        set(v) = sp.edit().putInt("buffer_sec", v.coerceIn(5, 120)).apply()

    /** 最大缓存大小（MB，默认 100MB 适配普通电视） */
    var autoClearCache: Boolean
        get() = sp.getBoolean("auto_clear_cache", false)
        set(v) = sp.edit().putBoolean("auto_clear_cache", v).apply()

    var cacheSizeMB: Int
        get() = sp.getInt("cache_size_mb", 100)
        set(v) = sp.edit().putInt("cache_size_mb", v.coerceIn(20, 2048)).apply()

    var alwaysProgress: Boolean
        get() = sp.getBoolean("always_progress", true)
        set(v) = sp.edit().putBoolean("always_progress", v).apply()

    /** 展示同时在看人数 */
    var showViewers: Boolean
        get() = sp.getBoolean("show_viewers", true)
        set(v) = sp.edit().putBoolean("show_viewers", v).apply()

    /** 空降助手（自动跳过赞助/片头片尾片段） */
    var sponsorBlock: Boolean
        get() = sp.getBoolean("sponsor_block", false)
        set(v) = sp.edit().putBoolean("sponsor_block", v).apply()

    var sponsorToast: Boolean
        get() = sp.getBoolean("sponsor_toast", true)
        set(v) = sp.edit().putBoolean("sponsor_toast", v).apply()

    /** 启用 HTTP/2（默认关，老设备走 HTTP/1.1 更稳） */
    var http2: Boolean
        get() = sp.getBoolean("http2", true)
        set(v) = sp.edit().putBoolean("http2", v).apply()

    /** 连接重试次数（0 禁用） */
    var retryCount: Int
        get() = sp.getInt("retry_count", 1)
        set(v) = sp.edit().putInt("retry_count", v.coerceIn(0, 5)).apply()

    /** 连接重试间隔（毫秒） */
    var retryIntervalMs: Int
        get() = sp.getInt("retry_interval", 400)
        set(v) = sp.edit().putInt("retry_interval", v.coerceIn(100, 5000)).apply()

    /** 代理 host:port，空表示不用 */
    var proxy: String
        get() = sp.getString("proxy", "") ?: ""
        set(v) = sp.edit().putString("proxy", v.trim()).apply()

    /** 界面缩放百分比 */
    var appScale: Int
        get() = sp.getInt("app_scale", 100)
        set(v) = sp.edit().putInt("app_scale", v.coerceIn(80, 130)).apply()

    /** 启动时检查更新 */
    var checkUpdate: Boolean
        get() = sp.getBoolean("check_update", true)
        set(v) = sp.edit().putBoolean("check_update", v).apply()

    /** 已忽略的更新版本 tag */
    var ignoreUpdate: String
        get() = sp.getString("ignore_update", "") ?: ""
        set(v) = sp.edit().putString("ignore_update", v).apply()

    /** 空降助手：分类动作 skip / manual / off（默认 skip） */
    fun sponsorAction(cat: String): String = sp.getString("sb_act_" + cat, "skip") ?: "skip"
    fun setSponsorAction(cat: String, act: String) = sp.edit().putString("sb_act_" + cat, act).apply()

    /** 空降助手：最短片段时长（毫秒，低于该时长不跳） */
    var sponsorMinMs: Int
        get() = sp.getInt("sb_min_ms", 0)
        set(v) = sp.edit().putInt("sb_min_ms", v.coerceIn(0, 10000)).apply()

    /** 空降助手：跳过次数统计跟踪（上报已观看） */
    var sponsorTrack: Boolean
        get() = sp.getBoolean("sb_track", true)
        set(v) = sp.edit().putBoolean("sb_track", v).apply()

    /** 空降助手：本地用户ID */
    var sponsorUserId: String
        get() {
            var v = sp.getString("sb_uid", "") ?: ""
            if (v.isEmpty()) {
                v = java.util.UUID.randomUUID().toString().replace("-", "")
                sp.edit().putString("sb_uid", v).apply()
            }
            return v
        }
        set(v) = sp.edit().putString("sb_uid", v).apply()

    /** 空降助手：本地统计 */
    var sponsorSkippedCount: Int
        get() = sp.getInt("sb_cnt", 0)
        set(v) = sp.edit().putInt("sb_cnt", v).apply()

    var sponsorSavedSec: Float
        get() = sp.getFloat("sb_saved", 0f)
        set(v) = sp.edit().putFloat("sb_saved", v).apply()

    fun danmakuTextSp(): Float = when (danmakuSize) {
        0 -> 17f
        2 -> 25f
        else -> 21f
    }

    // ---------------- 记忆播放进度 ----------------

    fun progressOf(bvid: String): Long {
        if (bvid.isEmpty()) return 0L
        return sp.getLong("prog_" + bvid, 0L)
    }

    fun saveProgress(bvid: String, ms: Long) {
        if (bvid.isEmpty()) return
        try {
            val e = sp.edit().putLong("prog_" + bvid, ms.coerceAtLeast(0L))
            // 简单限制：最多保留最近 500 条进度
            if (sp.all.size > 900) {
                val keys = sp.all.keys.filter { it.startsWith("prog_") }
                if (keys.size > 500) {
                    keys.take(keys.size - 500).forEach { e.remove(it) }
                }
            }
            e.apply()
        } catch (_: Exception) {
        }
    }

    fun clearProgress(bvid: String) {
        if (bvid.isEmpty()) return
        sp.edit().remove("prog_" + bvid).apply()
    }

    /** 首页列表无操作自动进入全屏的秒数（0 = 关闭，默认 3 秒） */
    var autoFullscreenSec: Int
        get() = sp.getInt("auto_fullscreen_sec", 3)
        set(v) = sp.edit().putInt("auto_fullscreen_sec", v.coerceIn(0, 120)).apply()

    /** 首页分区栏：显示的分区 key（逗号分隔，按顺序） */
    var homeTabs: String
        get() = sp.getString("home_tabs", "") ?: ""
        set(v) = sp.edit().putString("home_tabs", v).apply()

    /** 历史/收藏页双栏显示 */
    var libraryDual: Boolean
        get() = sp.getBoolean("library_dual", false)
        set(v) = sp.edit().putBoolean("library_dual", v).apply()

    /** 搜索历史（每行一个词条，最新在最前） */
    var searchHistory: String
        get() = sp.getString("search_history", "") ?: ""
        set(v) = sp.edit().putString("search_history", v).apply()

    /** 遥控器按键绑定：keyCode → action（存储 "keycode=action;..."），兼容旧版 digital 键绑定 */
    private fun ensureKeyMapMigrated() {
        if (sp.getBoolean("keymap_migrated", false)) return
        val sb = StringBuilder()
        for (d in 0..9) {
            val a = sp.getString("remote_key_" + d, "none") ?: "none"
            if (a != "none") {
                val kc = android.view.KeyEvent.KEYCODE_0 + d
                if (sb.isNotEmpty()) sb.append(';')
                sb.append(kc).append('=').append(a)
            }
        }
        sp.edit().putString("keymap", sb.toString()).putBoolean("keymap_migrated", true).apply()
    }

    private fun keyMapRaw(): LinkedHashMap<Int, String> {
        ensureKeyMapMigrated()
        val out = LinkedHashMap<Int, String>()
        val raw = sp.getString("keymap", "") ?: ""
        if (raw.isEmpty()) return out
        for (part in raw.split(";")) {
            val i = part.indexOf('=')
            if (i <= 0) continue
            val kc = part.substring(0, i).toIntOrNull() ?: continue
            val act = part.substring(i + 1)
            if (act.isNotEmpty() && act != "none") out[kc] = act
        }
        return out
    }

    private fun saveKeyMap(map: Map<Int, String>) {
        sp.edit().putString("keymap", map.entries.joinToString(";") { it.key.toString() + "=" + it.value }).apply()
    }

    fun keyAction(keyCode: Int): String = keyMapRaw()[keyCode] ?: "none"

    /** 绑定按键：同按键覆盖，同功能先清掉其它按键 */
    fun setKeyAction(keyCode: Int, action: String) {
        val map = keyMapRaw()
        map.entries.removeAll { it.value == action }
        if (action == "none") map.remove(keyCode) else map[keyCode] = action
        saveKeyMap(map)
    }

    fun keysForAction(action: String): List<Int> = keyMapRaw().filterValues { it == action }.keys.toList()

    /** 双击后长按的倍速（屏幕长按同用） */
    var playBoostSpeed: Float
        get() = sp.getFloat("play_boost_speed", 3.0f)
        set(v) = sp.edit().putFloat("play_boost_speed", v.coerceIn(1.25f, 5f)).apply()

    /** 旧接口（数字键）保留兼容 */
    fun remoteKey(digit: Int): String = keyAction(android.view.KeyEvent.KEYCODE_0 + digit)
    fun setRemoteKey(digit: Int, action: String) = setKeyAction(android.view.KeyEvent.KEYCODE_0 + digit, action)

    /** 登录账号的硬币数（B 站 nav 接口 money 字段） */
    var loginCoin: Int
        get() = sp.getInt("coin", 0)
        set(v) = sp.edit().putInt("coin", v).apply()

    /** 历史/收藏页按分区记忆单双栏：0 历史 1 收藏 2 稍后播放 3 追番 */
    fun libraryDualOf(mode: Int): Boolean = sp.getBoolean("library_dual_" + mode, false)
    fun setLibraryDual(mode: Int, v: Boolean) {
        sp.edit().putBoolean("library_dual_" + mode, v).apply()
    }

    /** 番剧/影视自动跳过会员试看提示 */
    var pgcAutoNext: Boolean
        get() = sp.getBoolean("pgc_auto_next", true)
        set(v) = sp.edit().putBoolean("pgc_auto_next", v).apply()
}
