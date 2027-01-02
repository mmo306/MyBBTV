package com.mmo306.mybbtv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import coil.Coil
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.net.Api

/** 设置页（TV 版，参考 PiliPlus 设置分类实现） */
class SettingsActivity : Activity() {

    private lateinit var tvTitle: TextView
    private lateinit var container: LinearLayout
    private var page = 0
    private var attachedScale = 100
    private var pendingFocusIndex = -1

    private val qnNames = mapOf(127 to "自动", 120 to "4K", 80 to "1080P", 64 to "720P", 32 to "480P", 16 to "360P")
    private val areaOptions = intArrayOf(10, 15, 20, 25, 30, 40, 50)
    private val sizeNames = arrayOf("小", "中", "大")
    private val opacityOptions = intArrayOf(100, 80, 60, 40)
    private val playModes = arrayOf("自动连播", "单集循环", "列表循环", "播完暂停", "播完退出")
    private val codecNames = arrayOf("自动（优先 AVC）", "AVC", "HEVC", "AV1")
    private val cdnNames = arrayOf("自动（避开 mcdn）", "阿里云 ali", "华为云 hw", "腾讯云 cos")
    private val bufferSecOptions = intArrayOf(8, 16, 30, 60)
    private val cacheOptions = intArrayOf(100, 200, 500, 1024)
    private val scaleOptions = intArrayOf(90, 100, 110)
    private val retryCountOptions = intArrayOf(0, 1, 2, 3)
    private val retryIntervalOptions = intArrayOf(300, 500, 1000, 2000)
    private val feedSourceLabels = arrayOf("App 端", "Web 端", "桌面端 / PC")
    private val feedSourceValues = intArrayOf(2, 0, 1)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = Prefs.appScale
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        fitSystemBars()
        tvTitle = findViewById(R.id.tvTitle)
        container = findViewById(R.id.container)
        container.clipChildren = false
        container.clipToPadding = false
        renderMain()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun addRow(title: String, summary: String, iconRes: Int = 0, badge: String? = null, onClick: (() -> Unit)?) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundResource(R.drawable.bg_list_item)
        box.isFocusable = onClick != null
        box.isFocusableInTouchMode = onClick != null
        box.setPadding(dp(18), dp(14), dp(18), dp(14))

        val t = TextView(this)
        t.text = title
        t.setTextColor(Color.parseColor("#FFF2EDE8"))
        t.textSize = 18f
        t.setTypeface(null, Typeface.BOLD)
        if (iconRes != 0) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = android.view.Gravity.CENTER_VERTICAL
            val iv = ImageView(this)
            iv.setImageResource(iconRes)
            iv.setColorFilter(Color.parseColor("#FFF2EDE8"))
            row.addView(iv, LinearLayout.LayoutParams(dp(22), dp(22)))
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(dp(8), 0, 0, 0)
            row.addView(t, lp)
            box.addView(row)
        } else {
            box.addView(t)
        }

        if (summary.isNotBlank()) {
            val s = TextView(this)
            s.text = summary
            s.setTextColor(Color.parseColor("#FFA9A29B"))
            s.textSize = 13f
            s.setPadding(0, dp(4), 0, 0)
            box.addView(s)
        }
        if (onClick != null) {
            box.setOnClickListener {
                val parentInContainer = (box.parent as? android.view.View) ?: box
                pendingFocusIndex = container.indexOfChild(parentInContainer)
                onClick()
            }
            box.setOnFocusChangeListener { v, focused ->
                val sc = if (focused) 1.02f else 1f
                v.animate().scaleX(sc).scaleY(sc).setDuration(110).start()
            }
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, 0, dp(10))
        if (badge != null) {
            // 右侧下方小数字图标（带圆圈）
            val wrap = FrameLayout(this)
            wrap.addView(box, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
            val bt = TextView(this)
            bt.text = badge
            bt.setTextColor(Color.parseColor("#FFFB7299"))
            bt.textSize = 20f
            bt.setTypeface(null, Typeface.BOLD)
            val blp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT)
            blp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.END
            blp.setMargins(0, 0, dp(14), dp(8))
            wrap.addView(bt, blp)
            container.addView(wrap, lp)
        } else {
            container.addView(box, lp)
        }
    }

    private fun clear() {
        container.removeAllViews()
        container.post {
            (container.parent as? ScrollView)?.scrollTo(0, 0)
            val idx = if (pendingFocusIndex in 0 until container.childCount) pendingFocusIndex else 0
            pendingFocusIndex = -1
            if (idx in 0 until container.childCount) {
                findFocusable(container.getChildAt(idx))?.requestFocus()
            }
        }
    }

    private fun findFocusable(v: View): View? {
        if (v.isFocusable) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) findFocusable(v.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun onOff(b: Boolean) = if (b) "开" else "关"

    private fun choice(title: String, labels: Array<String>, checked: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle(title)
            .setSingleChoiceItems(labels, checked) { d, which ->
                d.dismiss()
                onPick(which)
            }
            .show()
    }

    private fun input(title: String, initial: String, hint: String, onSave: (String) -> Unit) {
        val edit = EditText(this)
        edit.setText(initial)
        edit.hint = hint
        edit.setTextColor(Color.WHITE)
        edit.setHintTextColor(Color.parseColor("#FFA9A29B"))
        val wrap = FrameLayout(this)
        wrap.setPadding(dp(24), dp(8), dp(24), 0)
        wrap.addView(edit, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("保存") { _, _ -> onSave(edit.text.toString().trim()) }
            .setNegativeButton("取消", null)
            .show()
    }

    // ---------------- 主页 ----------------

    private fun renderMain() {
        page = 0
        tvTitle.text = "设置"
        clear()
        addRow("推荐流设置", "首页推荐来源（App 端 / Web 端 / 桌面端）、每次加载条数") { renderFeed() }
        addRow("音视频设置", "硬解、免登录 1080P、CDN、画质、解码格式、缓冲、缓存") { renderMedia() }
        addRow("播放器设置", "播放顺序、画面尺寸、进度条常显、观看人数") { renderPlayer() }
        addRow("弹幕设置", "显示区域占比（默认 20%）、字号、原版颜色、不透明度、屏蔽词、开关") { renderDanmaku() }
        addRow("遥控器相关", "自定义按键（按功能绑定按键）、切换倍速；退格固定为菜单键；不允许绑定上下左右/OK/菜单/返回/音量/关机等系统键") { renderRemoteKeys() }
        addRow("外观设置", "界面缩放") { renderAppearance() }
        addRow("其它设置", "HTTP/2、重试、代理、空降助手、关于与致谢、退出登录") { renderOther() }
        addRow(
            "切换账号",
            if (Api.isLogin()) "当前：" + Api.loginName() else "当前未登录，按 OK 扫码登录"
        ) {
            if (Api.isLogin()) {
                AlertDialog.Builder(this, R.style.AppDialog)
                    .setTitle("退出登录")
                    .setMessage("确定退出当前登录账号？")
                    .setPositiveButton("退出") { _, _ -> Api.logout(); renderMain() }
                    .setNegativeButton("取消", null)
                    .show()
            } else {
                startActivity(Intent(this, LoginActivity::class.java))
            }
        }
    }

    // ---------------- 推荐流 ----------------

    private fun renderFeed() {
        page = 1
        tvTitle.text = "推荐流设置"
        clear()
        val curFeed = feedSourceLabels[feedSourceValues.indexOf(Prefs.feedSource).coerceAtLeast(0)]
        addRow("首页推荐来源", "当前：$curFeed") {
            var cur = feedSourceValues.indexOf(Prefs.feedSource)
            if (cur < 0) cur = 1
            choice("首页推荐来源", feedSourceLabels, cur) { which ->
                Prefs.feedSource = feedSourceValues[which]
                renderFeed()
            }
        }
        addRow("首页推荐来源说明", "App 端走 App 推荐接口；Web 端走 wbi 推荐流；桌面端 / PC 沿用公开网页接口按 Windows 客户端参数请求") {
            Toast.makeText(this, "按首页菜单键 → 刷新列表生效", Toast.LENGTH_SHORT).show()
        }
        addRow("每次加载视频数", "当前：" + Prefs.pageSize + " 条") {
            val opts = intArrayOf(10, 15, 20)
            var cur = opts.indexOfFirst { it == Prefs.pageSize }
            if (cur < 0) cur = 0
            choice("每次加载视频数", opts.map { "$it 条" }.toTypedArray(), cur) { which ->
                Prefs.pageSize = opts[which]
                renderFeed()
            }
        }
    }

    // ---------------- 音视频 ----------------

    private fun renderMedia() {
        page = 2
        tvTitle.text = "音视频设置"
        clear()
        addRow("开启硬解", "以较低功耗播放视频，若异常卡死请关闭（重启应用生效）；当前：" + onOff(Prefs.hwDecode)) {
            Prefs.hwDecode = !Prefs.hwDecode
            renderMedia()
        }
        addRow("免登录 1080P", "未登录时也尝试请求 1080P 画质（try_look）；当前：" + onOff(Prefs.tryLook)) {
            Prefs.tryLook = !Prefs.tryLook
            renderMedia()
        }
        addRow("CDN 设置", "当前：" + cdnNames[Prefs.cdn.coerceIn(0, 3)]) {
            choice("CDN 设置", cdnNames, Prefs.cdn.coerceIn(0, 3)) { which ->
                Prefs.cdn = which
                renderMedia()
            }
        }
        addRow("默认画质（清晰度上限）", "当前：" + (qnNames[Prefs.qn] ?: Prefs.qn.toString()) + "（受会员状态限制）") {
            val values = intArrayOf(127, 120, 80, 64, 32, 16)
            val labels = values.map { qnNames[it] ?: it.toString() }.toTypedArray()
            var cur = values.indexOfFirst { it == Prefs.qn }
            if (cur < 0) cur = 0
            choice("默认画质", labels, cur) { which ->
                Prefs.qn = values[which]
                renderMedia()
            }
        }
        addRow("首选解码格式", "当前：" + codecNames[Prefs.preferCodec.coerceIn(0, 3)]) {
            choice("首选解码格式", codecNames, Prefs.preferCodec.coerceIn(0, 3)) { which ->
                Prefs.preferCodec = which
                renderMedia()
            }
        }
        addRow("缓冲时长", "当前：" + Prefs.bufferSec + " 秒（点播缓冲，改完重启应用生效）") {
            var cur = bufferSecOptions.indexOfFirst { it == Prefs.bufferSec }
            if (cur < 0) cur = 1
            choice("缓冲时长", bufferSecOptions.map { "$it 秒" }.toTypedArray(), cur) { which ->
                Prefs.bufferSec = bufferSecOptions[which]
                renderMedia()
            }
        }
        addRow("最大缓存大小", "当前：" + cacheSizeMBLabel() + "（默认 100MB，适配普通电视；改大小重启后生效）") {
            var cur = cacheOptions.indexOfFirst { it == Prefs.cacheSizeMB }
            if (cur < 0) cur = 0
            choice("最大缓存大小", cacheOptions.map { if (it >= 1024) "1.00G" else "${it}MB" }.toTypedArray(), cur) { which ->
                Prefs.cacheSizeMB = cacheOptions[which]
                Toast.makeText(this, "缓存大小将在下次启动应用后生效", Toast.LENGTH_SHORT).show()
                renderMedia()
            }
        }
        addRow("清除视频缓存", "清理已缓存的视频分片") {
            PlayerSources.clearCache()
            Toast.makeText(this, "已清除视频缓存", Toast.LENGTH_SHORT).show()
        }
        addRow("启动时自动清理视频缓存", "每次启动应用自动清空视频缓存；当前：" + onOff(Prefs.autoClearCache)) {
            Prefs.autoClearCache = !Prefs.autoClearCache
            renderMedia()
        }
    }

    private fun cacheSizeMBLabel(): String = if (Prefs.cacheSizeMB >= 1024) "1.00G" else Prefs.cacheSizeMB.toString() + "MB"

    // ---------------- 播放器 ----------------

    private fun renderPlayer() {
        page = 3
        tvTitle.text = "播放器设置"
        clear()
        addRow("播放顺序", "当前：" + playModes[Prefs.playMode.coerceIn(0, 4)]) {
            choice("播放顺序", playModes, Prefs.playMode.coerceIn(0, 4)) { which ->
                Prefs.playMode = which
                Prefs.autoNext = which == 0 || which == 2
                renderPlayer()
            }
        }
        addRow("画面尺寸", if (Prefs.fillScreen) "铺满屏幕" else "适应屏幕") {
            choice("画面尺寸", arrayOf("适应屏幕", "铺满屏幕"), if (Prefs.fillScreen) 1 else 0) { which ->
                Prefs.fillScreen = which == 1
                renderPlayer()
            }
        }
        addRow("进度条常显", "控件层隐藏时底部仍显示细进度条：" + onOff(Prefs.alwaysProgress)) {
            Prefs.alwaysProgress = !Prefs.alwaysProgress
            renderPlayer()
        }
        addRow("观看人数", "展示同时在看人数：" + onOff(Prefs.showViewers)) {
            Prefs.showViewers = !Prefs.showViewers
            renderPlayer()
        }
    }

    // ---------------- 遥控器相关 ----------------

    private fun isBaseKey(k: Int): Boolean = when (k) {
        android.view.KeyEvent.KEYCODE_DPAD_UP,
        android.view.KeyEvent.KEYCODE_DPAD_DOWN,
        android.view.KeyEvent.KEYCODE_DPAD_LEFT,
        android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
        android.view.KeyEvent.KEYCODE_DPAD_CENTER,
        android.view.KeyEvent.KEYCODE_ENTER,
        android.view.KeyEvent.KEYCODE_NUMPAD_ENTER,
        android.view.KeyEvent.KEYCODE_MENU,
        android.view.KeyEvent.KEYCODE_BACK,
        android.view.KeyEvent.KEYCODE_VOLUME_UP,
        android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
        android.view.KeyEvent.KEYCODE_VOLUME_MUTE,
        android.view.KeyEvent.KEYCODE_MUTE,
        android.view.KeyEvent.KEYCODE_POWER,
        android.view.KeyEvent.KEYCODE_HOME,
        android.view.KeyEvent.KEYCODE_SLEEP,
        android.view.KeyEvent.KEYCODE_WAKEUP,
        android.view.KeyEvent.KEYCODE_ESCAPE,
        android.view.KeyEvent.KEYCODE_TAB,
        android.view.KeyEvent.KEYCODE_SPACE -> true
        else -> false
    }

    private fun keyLabel(kc: Int): String {
        if (kc in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9) {
            return "数字键 " + (kc - android.view.KeyEvent.KEYCODE_0)
        }
        return android.view.KeyEvent.keyCodeToString(kc).removePrefix("KEYCODE_")
    }

    private fun digitOf(kc: Int): Int =
        if (kc in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9) kc - android.view.KeyEvent.KEYCODE_0 else -1

    private fun speedText(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()

    private fun makeActionCell(label: String, boundLabel: String, badge: String?, onClick: () -> Unit): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundResource(R.drawable.bg_list_item)
        box.isFocusable = true
        box.isFocusableInTouchMode = true
        box.setPadding(dp(14), dp(12), dp(14), dp(12))

        val t = TextView(this)
        t.text = label
        t.setTextColor(Color.parseColor("#FFF2EDE8"))
        t.textSize = 16f
        t.setTypeface(null, Typeface.BOLD)
        box.addView(t)

        val s = TextView(this)
        s.text = boundLabel
        s.setTextColor(Color.parseColor("#FFA9A29B"))
        s.textSize = 12f
        s.setPadding(0, dp(4), 0, 0)
        box.addView(s)

        box.setOnClickListener { onClick() }
        box.setOnFocusChangeListener { v, focused ->
            val sc = if (focused) 1.02f else 1f
            v.animate().scaleX(sc).scaleY(sc).setDuration(110).start()
        }
        if (badge == null) return box
        val wrap = FrameLayout(this)
        wrap.addView(box, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val bt = TextView(this)
        bt.text = badge
        bt.setTextColor(Color.parseColor("#FFFB7299"))
        bt.textSize = 18f
        bt.setTypeface(null, Typeface.BOLD)
        val blp = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        blp.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.END
        blp.setMargins(0, 0, dp(12), dp(6))
        wrap.addView(bt, blp)
        return wrap
    }

    private fun captureKey(title: String, onKey: (Int) -> Unit) {
        val dlg = AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle(title)
            .setMessage("请按遥控器上要绑定的按键（按返回键取消）")
            .setNegativeButton("取消", null)
            .create()
        dlg.setOnKeyListener { _, keyCode, event ->
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                if (keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                    dlg.dismiss()
                    return@setOnKeyListener true
                }
                if (isBaseKey(keyCode)) {
                    Toast.makeText(this, "不支持绑定该按键", Toast.LENGTH_SHORT).show()
                    return@setOnKeyListener true
                }
                onKey(keyCode)
                dlg.dismiss()
            }
            true
        }
        dlg.show()
    }

    private fun renderRemoteKeys() {
        page = 7
        tvTitle.text = "遥控器相关"
        clear()
        val speeds = floatArrayOf(1.5f, 2f, 2.5f, 3f, 4f, 5f)
        addRow("倍速数值", "遥控器绑定「切换倍速」的按键单击开启/恢复（长按屏幕也能临时倍速）；当前：" + speedText(Prefs.playBoostSpeed) + "×") {
            var cur = speeds.indexOfFirst { kotlin.math.abs(it - Prefs.playBoostSpeed) < 0.01f }
            if (cur < 0) cur = 3
            choice("长按倍速", speeds.map { speedText(it) + "×" }.toTypedArray(), cur) { w ->
                Prefs.playBoostSpeed = speeds[w]
                renderRemoteKeys()
            }
        }
        addRow("退格键", "固定绑定：菜单键（MENU），不支持自定义") {}
        addRow("绑定方法", "点选下面某个功能 → 进入按键监听 → 按遥控器上要绑定的键即可；上下左右 / OK / 菜单 / 返回 / 音量 / 关机等系统键不可绑定") {}
        val actions = listOf(
            "history" to "历史 / 收藏",
            "account" to "账号",
            "settings" to "设置",
            "search" to "搜索",
            "search_clear" to "搜索（清空按钮）",
            "toggle_danmaku" to "弹幕 开/关",
            "toggle_subtitle" to "字幕 开/关",
            "follow" to "关注 / 追更",
            "like" to "点赞",
            "dislike" to "踩",
            "fav" to "收藏",
            "boost" to "切换倍速（单击开/关）"
        )
        var i = 0
        while (i < actions.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.clipChildren = false
            row.clipToPadding = false
            for (j in 0..1) {
                val idx = i + j
                if (idx < actions.size) {
                    val (value, label) = actions[idx]
                    val keys = Prefs.keysForAction(value)
                    val bound = keys.firstOrNull()
                    val boundText = if (bound != null) "已绑定：" + keyLabel(bound) else "未绑定"
                    val d = if (bound != null) digitOf(bound) else -1
                    val badge = if (d >= 0) circled(d) else null
                    val cell = makeActionCell(label, boundText, badge) {
                        pendingFocusIndex = container.indexOfChild(row)
                        captureKey("绑定「$label」") { kc ->
                            Prefs.setKeyAction(kc, value)
                            renderRemoteKeys()
                        }
                    }
                    val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    lp.setMargins(dp(4), 0, dp(4), 0)
                    row.addView(cell, lp)
                } else {
                    val lp = LinearLayout.LayoutParams(0, 1, 1f)
                    lp.setMargins(dp(4), 0, dp(4), 0)
                    row.addView(android.view.View(this), lp)
                }
            }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 0, 0, dp(10))
            container.addView(row, lp)
            i += 2
        }
    }

    private fun circled(n: Int): String = if (n in 0..9) "⓪①②③④⑤⑥⑦⑧⑨"[n].toString() else n.toString()

    // ---------------- 弹幕 ----------------

    private fun renderDanmaku() {
        page = 4
        tvTitle.text = "弹幕设置"
        clear()
        addRow("弹幕开关", "当前：" + onOff(Prefs.danmakuOn)) {
            Prefs.danmakuOn = !Prefs.danmakuOn
            renderDanmaku()
        }
        addRow("弹幕显示区域占比", "当前：" + Prefs.danmakuArea + "%（屏幕高度，默认 20%）") {
            var cur = areaOptions.indexOfFirst { it == Prefs.danmakuArea }
            if (cur < 0) cur = 2
            choice("弹幕显示区域占比", areaOptions.map { "$it%" }.toTypedArray(), cur) { which ->
                Prefs.danmakuArea = areaOptions[which]
                renderDanmaku()
            }
        }
        addRow("弹幕字号", "当前：" + sizeNames[Prefs.danmakuSize.coerceIn(0, 2)]) {
            choice("弹幕字号", sizeNames, Prefs.danmakuSize.coerceIn(0, 2)) { which ->
                Prefs.danmakuSize = which
                renderDanmaku()
            }
        }
        addRow("原版弹幕颜色", "当前：" + onOff(Prefs.danmakuColor) + "（开=按 B 站原色，关=统一柔和亮白色）") {
            Prefs.danmakuColor = !Prefs.danmakuColor
            renderDanmaku()
        }
        addRow("弹幕不透明度", "当前：" + Prefs.danmakuOpacity + "%") {
            var cur = opacityOptions.indexOfFirst { it == Prefs.danmakuOpacity }
            if (cur < 0) cur = 0
            choice("弹幕不透明度", opacityOptions.map { "$it%" }.toTypedArray(), cur) { which ->
                Prefs.danmakuOpacity = opacityOptions[which]
                renderDanmaku()
            }
        }
        addRow("弹幕屏蔽词", if (Prefs.danmakuBlock.isBlank()) "未设置（多个词用逗号分隔）" else "当前：" + Prefs.danmakuBlock) {
            input("弹幕屏蔽词", Prefs.danmakuBlock, "多个屏蔽词用逗号分隔") { v ->
                Prefs.danmakuBlock = v
                renderDanmaku()
            }
        }
    }

    // ---------------- 外观 ----------------

    private fun renderAppearance() {
        page = 5
        tvTitle.text = "外观设置"
        clear()
        addRow("界面缩放", "当前：" + Prefs.appScale + "%（选择后返回即生效）") {
            var cur = scaleOptions.indexOfFirst { it == Prefs.appScale }
            if (cur < 0) cur = 1
            choice("界面缩放", scaleOptions.map { "$it%" }.toTypedArray(), cur) { which ->
                Prefs.appScale = scaleOptions[which]
                renderAppearance()
            }
        }
    }

    // ---------------- 其它 ----------------

    private fun renderOther() {
        page = 6
        tvTitle.text = "其它设置"
        clear()
        addRow(
            "首页自动全屏",
            "首页视频列表无操作 N 秒后自动进入全屏播放；填 0 关闭（当前：" +
                (if (Prefs.autoFullscreenSec <= 0) "关闭" else Prefs.autoFullscreenSec.toString() + " 秒") + "）"
        ) {
            input("首页自动全屏（秒）", Prefs.autoFullscreenSec.toString(), "0 = 不自动进入全屏") { v ->
                val n = v.toIntOrNull()
                if (n == null || n < 0) {
                    Toast.makeText(this, "请输入 0-120 的数字", Toast.LENGTH_SHORT).show()
                } else {
                    Prefs.autoFullscreenSec = n
                    Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
                }
                renderOther()
            }
        }
        addRow("启用 HTTP/2", "默认关闭（老电视走 HTTP/1.1 更稳）：" + onOff(Prefs.http2)) {
            Prefs.http2 = !Prefs.http2
            renderOther()
        }
        addRow("连接重试次数", "当前：" + Prefs.retryCount + " 次（0 为禁用）") {
            var cur = retryCountOptions.indexOfFirst { it == Prefs.retryCount }
            if (cur < 0) cur = 1
            choice("连接重试次数", retryCountOptions.map { "$it 次" }.toTypedArray(), cur) { which ->
                Prefs.retryCount = retryCountOptions[which]
                renderOther()
            }
        }
        addRow("连接重试间隔", "当前：" + Prefs.retryIntervalMs + " ms（实际间隔 = 间隔 × 第几次重试）") {
            var cur = retryIntervalOptions.indexOfFirst { it == Prefs.retryIntervalMs }
            if (cur < 0) cur = 1
            choice("连接重试间隔", retryIntervalOptions.map { "$it ms" }.toTypedArray(), cur) { which ->
                Prefs.retryIntervalMs = retryIntervalOptions[which]
                renderOther()
            }
        }
        addRow("设置代理", if (Prefs.proxy.isBlank()) "未设置（host:port）" else "当前：" + Prefs.proxy) {
            input("设置代理", Prefs.proxy, "host:port（留空表示不使用代理）") { v ->
                Prefs.proxy = v
                renderOther()
            }
        }
        addRow("空降助手", "自动跳过赞助 / 片头片尾等片段（当前：" + onOff(Prefs.sponsorBlock) + "）") {
            startActivity(Intent(this, SponsorSettingsActivity::class.java))
        }
        addRow("检查更新", "从 GitHub 仓库最新 Release 检查并下载更新") {
            Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show()
            checkUpdate()
        }
        addRow("启动时检查更新", "启动应用时自动检查新版本：" + onOff(Prefs.checkUpdate)) {
            Prefs.checkUpdate = !Prefs.checkUpdate
            renderOther()
        }
        addRow("清除图片缓存", "清理封面图等图片缓存") {
            try {
                val loader = Coil.imageLoader(this)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            } catch (_: Exception) {
            }
            Toast.makeText(this, "已清除图片缓存", Toast.LENGTH_SHORT).show()
        }
        addRow("关于与致谢", "版本 2.1.3 · 接口逻辑参考 PiliPlus") { showAbout() }
        addRow("退出登录", if (Api.isLogin()) "当前：" + Api.loginName() else "当前未登录", R.drawable.ic_logout) {
            if (Api.isLogin()) {
                AlertDialog.Builder(this, R.style.AppDialog)
                    .setTitle("退出登录")
                    .setMessage("确定退出当前登录账号？")
                    .setPositiveButton("退出") { _, _ -> Api.logout(); renderOther() }
                    .setNegativeButton("取消", null)
                    .show()
            }
        }
    }

    private fun checkUpdate() {
        Thread {
            try {
                kotlinx.coroutines.runBlocking { Updater.check(this@SettingsActivity, false) }
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun showAbout() {
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle("关于 MyBBTV")
            .setMessage(
                "版本：2.1.3\n\n" +
                    "界面与交互参考云视听小电视；数据来自 B站 Web 端接口。\n\n" +
                    "接口调用方式、空降助手（BilibiliSponsorBlock）与签名逻辑参考并致谢开源项目 PiliPlus：\n" +
                    "https://github.com/bggRGjQaUbCoE/PiliPlus\n\n" +
                    "本应用为个人自用第三方客户端，与 B站、云视听小电视官方无关。"
            )
            .setPositiveButton("知道了", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.appScale != attachedScale) {
            recreate()
        }
    }

    override fun onBackPressed() {
        if (page != 0) renderMain() else super.onBackPressed()
    }
}
