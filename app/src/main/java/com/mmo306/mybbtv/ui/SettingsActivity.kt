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

    private val qnNames = mapOf(127 to "自动", 120 to "4K", 80 to "1080P", 64 to "720P", 32 to "480P", 16 to "360P")
    private val areaOptions = intArrayOf(10, 15, 20, 25, 30, 40, 50)
    private val sizeNames = arrayOf("小", "中", "大")
    private val opacityOptions = intArrayOf(100, 80, 60, 40)
    private val playModes = arrayOf("自动连播", "单集循环", "列表循环", "播完暂停", "播完退出")
    private val codecNames = arrayOf("自动（优先 AVC）", "优先 AVC", "优先 HEVC")
    private val bufferNames = arrayOf("短（省内存）", "中（默认）", "长（更流畅）")
    private val scaleOptions = intArrayOf(90, 100, 110)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        tvTitle = findViewById(R.id.tvTitle)
        container = findViewById(R.id.container)
        renderMain()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun addRow(title: String, summary: String, onClick: (() -> Unit)?) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundResource(R.drawable.bg_list_item)
        box.isFocusable = onClick != null
        box.isFocusableInTouchMode = onClick != null
        box.setPadding(dp(18), dp(14), dp(18), dp(14))

        val t = TextView(this)
        t.text = title
        t.setTextColor(Color.parseColor("#FFF1EDE9"))
        t.textSize = 18f
        t.setTypeface(null, Typeface.BOLD)
        box.addView(t)

        if (summary.isNotBlank()) {
            val s = TextView(this)
            s.text = summary
            s.setTextColor(Color.parseColor("#FF9E9A96"))
            s.textSize = 13f
            s.setPadding(0, dp(4), 0, 0)
            box.addView(s)
        }
        if (onClick != null) {
            box.setOnClickListener { onClick() }
            box.setOnFocusChangeListener { v, focused ->
                val sc = if (focused) 1.02f else 1f
                v.animate().scaleX(sc).scaleY(sc).setDuration(110).start()
            }
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, 0, dp(10))
        container.addView(box, lp)
    }

    private fun clear() {
        container.removeAllViews()
        container.post { (container.parent as? ScrollView)?.scrollTo(0, 0) }
    }

    private fun onOff(b: Boolean) = if (b) "开" else "关"

    private fun choice(title: String, labels: Array<String>, checked: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels, checked) { d, which ->
                d.dismiss()
                onPick(which)
            }
            .show()
    }

    // ---------------- 主页 ----------------

    private fun renderMain() {
        page = 0
        tvTitle.text = "设置"
        clear()
        addRow("推荐流设置", "每次加载条数、刷新推荐") { renderFeed() }
        addRow("音视频设置", "清晰度上限、解码格式、缓冲时长") { renderMedia() }
        addRow("播放器设置", "播放方式、自动连播、画面尺寸、进度条常显") { renderPlayer() }
        addRow("弹幕设置", "显示区域占比（默认 20%）、字号、彩色、不透明度、屏蔽词、开关") { renderDanmaku() }
        addRow("外观设置", "界面缩放") { renderAppearance() }
        addRow("其它设置", "清除图片缓存、WebDAV、关于与致谢、退出登录") { renderOther() }
        addRow(
            "切换账号",
            if (Api.isLogin()) "当前：" + Api.loginName() else "当前未登录，按 OK 扫码登录"
        ) {
            if (Api.isLogin()) {
                AlertDialog.Builder(this)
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
        addRow("推荐来源", "Web 推荐流（wbi 签名接口）") {
            Toast.makeText(this, "当前使用 Web 推荐流", Toast.LENGTH_SHORT).show()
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
        addRow("刷新推荐", "返回首页按菜单键 → 刷新列表，即可按新设置重新加载") {
            Toast.makeText(this, "回首页按菜单键 → 刷新列表", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------- 音视频 ----------------

    private fun renderMedia() {
        page = 2
        tvTitle.text = "音视频设置"
        clear()
        addRow("清晰度上限", "当前：" + (qnNames[Prefs.qn] ?: Prefs.qn.toString()) + "（受会员状态限制）") {
            val values = intArrayOf(127, 120, 80, 64, 32, 16)
            val labels = values.map { qnNames[it] ?: it.toString() }.toTypedArray()
            var cur = values.indexOfFirst { it == Prefs.qn }
            if (cur < 0) cur = 0
            choice("清晰度上限", labels, cur) { which ->
                Prefs.qn = values[which]
                renderMedia()
            }
        }
        addRow("解码格式偏好", "当前：" + codecNames[Prefs.preferCodec.coerceIn(0, 2)]) {
            choice("解码格式偏好", codecNames, Prefs.preferCodec.coerceIn(0, 2)) { which ->
                Prefs.preferCodec = which
                renderMedia()
            }
        }
        addRow("缓冲时长", "当前：" + bufferNames[Prefs.bufferLevel.coerceIn(0, 2)]) {
            choice("缓冲时长", bufferNames, Prefs.bufferLevel.coerceIn(0, 2)) { which ->
                Prefs.bufferLevel = which
                renderMedia()
            }
        }
    }

    // ---------------- 播放器 ----------------

    private fun renderPlayer() {
        page = 3
        tvTitle.text = "播放器设置"
        clear()
        addRow("播放方式", "当前：" + playModes[Prefs.playMode.coerceIn(0, 4)]) {
            choice("播放方式", playModes, Prefs.playMode.coerceIn(0, 4)) { which ->
                Prefs.playMode = which
                renderPlayer()
            }
        }
        addRow("自动连播", "播完自动播放下一个视频：" + onOff(Prefs.autoNext)) {
            Prefs.autoNext = !Prefs.autoNext
            renderPlayer()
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
    }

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
        addRow("彩色弹幕", "当前：" + onOff(Prefs.danmakuColor)) {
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
            val edit = EditText(this)
            edit.setText(Prefs.danmakuBlock)
            edit.hint = "多个屏蔽词用逗号分隔"
            edit.setTextColor(Color.WHITE)
            edit.setHintTextColor(Color.parseColor("#FF9E9A96"))
            val wrap = FrameLayout(this)
            wrap.setPadding(dp(24), dp(8), dp(24), 0)
            wrap.addView(edit, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            AlertDialog.Builder(this)
                .setTitle("弹幕屏蔽词")
                .setView(wrap)
                .setPositiveButton("保存") { _, _ ->
                    Prefs.danmakuBlock = edit.text.toString().trim()
                    renderDanmaku()
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }

    // ---------------- 外观 ----------------

    private fun renderAppearance() {
        page = 5
        tvTitle.text = "外观设置"
        clear()
        addRow("界面缩放", "当前：" + Prefs.appScale + "%（改完返回上一页生效）") {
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
        addRow("清除图片缓存", "清理封面图等图片缓存") {
            try {
                val loader = Coil.imageLoader(this)
                loader.memoryCache?.clear()
                loader.diskCache?.clear()
            } catch (_: Exception) {
            }
            Toast.makeText(this, "已清除图片缓存", Toast.LENGTH_SHORT).show()
        }
        addRow("WebDAV 同步", "电视版暂不支持 WebDAV 同步") {
            Toast.makeText(this, "WebDAV 同步暂未支持", Toast.LENGTH_SHORT).show()
        }
        addRow("关于与致谢", "版本 2.0.0 · 接口逻辑参考 PiliPlus") { showAbout() }
        addRow("退出登录", if (Api.isLogin()) "当前：" + Api.loginName() else "当前未登录") {
            if (Api.isLogin()) {
                AlertDialog.Builder(this)
                    .setTitle("退出登录")
                    .setMessage("确定退出当前登录账号？")
                    .setPositiveButton("退出") { _, _ -> Api.logout(); renderOther() }
                    .setNegativeButton("取消", null)
                    .show()
            }
        }
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle("关于 MyBBTV")
            .setMessage(
                "版本：2.0.0\n\n" +
                    "界面与交互参考云视听小电视；数据来自 B站 Web 端接口。\n\n" +
                    "接口调用方式与签名逻辑参考并致谢开源项目 PiliPlus：\n" +
                    "https://github.com/bggRGjQaUbCoE/PiliPlus\n\n" +
                    "本应用为个人自用第三方客户端，与 B站、云视听小电视官方无关。"
            )
            .setPositiveButton("知道了", null)
            .show()
    }

    override fun onBackPressed() {
        if (page != 0) renderMain() else super.onBackPressed()
    }
}
