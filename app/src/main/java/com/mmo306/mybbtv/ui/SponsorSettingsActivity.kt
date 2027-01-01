package com.mmo306.mybbtv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.model.SponsorMeta
import com.mmo306.mybbtv.net.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** 空降助手二级设置页（对齐 PiliPlus 空降助手设置） */
class SponsorSettingsActivity : Activity() {

    private lateinit var container: LinearLayout
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var attachedScale = 100
    private var pendingFocusIndex = -1
    private var serverStatus = "检查中…"

    private val minOptions = intArrayOf(0, 500, 1000, 2000)
    private val actionLabels = arrayOf("跳过一次", "手动跳过", "不跳过")
    private val actionValues = arrayOf("skip", "manual", "off")

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = Prefs.appScale
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sponsor)
        fitSystemBars()
        container = findViewById(R.id.container)
        container.clipChildren = false
        container.clipToPadding = false
        render()
        scope.launch {
            serverStatus = if (Api.sponsorReady()) "正常" else "不可用"
            render()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun onOff(b: Boolean) = if (b) "开" else "关"

    private fun actionLabel(v: String) = when (v) {
        "manual" -> "手动跳过"
        "off" -> "不跳过"
        else -> "跳过一次"
    }

    private fun minLabel(ms: Int): String = if (ms <= 0) "0.0s" else String.format("%.1fs", ms / 1000f)

    private fun addRow(title: String, summary: String, onClick: (() -> Unit)?) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundResource(R.drawable.bg_list_item)
        box.isFocusable = onClick != null
        box.isFocusableInTouchMode = onClick != null
        box.setPadding(dp(18), dp(13), dp(18), dp(13))

        val t = TextView(this)
        t.text = title
        t.setTextColor(Color.parseColor("#FFF2EDE8"))
        t.textSize = 17f
        t.setTypeface(null, Typeface.BOLD)
        box.addView(t)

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
                pendingFocusIndex = container.indexOfChild(box)
                onClick()
            }
            box.setOnFocusChangeListener { v, focused ->
                val sc = if (focused) 1.02f else 1f
                v.animate().scaleX(sc).scaleY(sc).setDuration(100).start()
            }
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, 0, dp(9))
        container.addView(box, lp)
    }

    private fun clear() {
        container.removeAllViews()
        container.post {
            (container.parent as? ScrollView)?.scrollTo(0, 0)
            val idx = if (pendingFocusIndex in 0 until container.childCount) pendingFocusIndex else 0
            pendingFocusIndex = -1
            if (idx in 0 until container.childCount) container.getChildAt(idx).requestFocus()
        }
    }

    private fun choice(title: String, labels: Array<String>, checked: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle(title)
            .setSingleChoiceItems(labels, checked) { d, which ->
                d.dismiss()
                onPick(which)
            }
            .show()
    }

    private fun render() {
        clear()
        addRow("空降助手", "自动跳过赞助、片头片尾、三连提醒等片段；当前：" + onOff(Prefs.sponsorBlock)) {
            Prefs.sponsorBlock = !Prefs.sponsorBlock
            render()
        }
        addRow("服务器状态", "bsb.prts.cc：" + serverStatus) {
            serverStatus = "检查中…"
            render()
            scope.launch {
                serverStatus = if (Api.sponsorReady()) "正常" else "不可用"
                render()
            }
        }
        addRow("最短片段时长", "忽略短于此时长的片段；当前：" + minLabel(Prefs.sponsorMinMs)) {
            var cur = minOptions.indexOfFirst { it == Prefs.sponsorMinMs }
            if (cur < 0) cur = 0
            choice("最短片段时长", minOptions.map { minLabel(it) }.toTypedArray(), cur) { which ->
                Prefs.sponsorMinMs = minOptions[which]
                render()
            }
        }
        addRow("显示跳过快报 Toast", "跳过片段时显示提示；当前：" + onOff(Prefs.sponsorToast)) {
            Prefs.sponsorToast = !Prefs.sponsorToast
            render()
        }
        addRow("跳过次数统计跟踪", "每次跳过片段时向服务器发送一条消息，帮助提供更准确的统计；当前：" + onOff(Prefs.sponsorTrack)) {
            Prefs.sponsorTrack = !Prefs.sponsorTrack
            render()
        }
        val savedMin = (Prefs.sponsorSavedSec / 60f)
        addRow(
            "您的信息",
            "您已跳过 " + Prefs.sponsorSkippedCount + " 个片段，节省 " + String.format("%.1f", savedMin) + " 分钟"
        ) {
            Prefs.sponsorSkippedCount = 0
            Prefs.sponsorSavedSec = 0f
            render()
        }
        for (m in SponsorMeta.entries) {
            val act = Prefs.sponsorAction(m.key)
            addRow("● " + m.label + "   ·   " + actionLabel(act), m.desc) {
                var cur = actionValues.indexOfFirst { it == act }
                if (cur < 0) cur = 0
                choice(m.label, actionLabels, cur) { which ->
                    Prefs.setSponsorAction(m.key, actionValues[which])
                    render()
                }
            }
        }
        addRow("用户ID", Prefs.sponsorUserId) {
            try {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("uid", Prefs.sponsorUserId))
                Toast.makeText(this, "已复制用户ID", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
            }
        }
        addRow("服务器地址", "https://bsb.prts.cc", null)
        addRow("关于空降助手", "https://github.com/BilibiliSponsorBlock/plugin", null)
    }

    override fun onResume() {
        super.onResume()
        if (attachedScale != Prefs.appScale) recreate()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
