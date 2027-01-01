package com.mmo306.mybbtv.ui

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.net.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class HomeActivity : Activity() {

    companion object {
        private const val T_RCMD = 0
        private const val T_POPULAR = 1
        private const val T_PGC = 2
        private const val T_AREA = 3
        private const val T_MINE = 4
        private const val REQ_LOGIN = 1001
    }

    private data class Tab(val name: String, val type: Int, val arg: Int = 0)

    private val tabs = listOf(
        Tab("推荐", T_RCMD),
        Tab("热门", T_POPULAR),
        Tab("番剧", T_PGC, 1),
        Tab("国创", T_PGC, 4),
        Tab("电影", T_PGC, 2),
        Tab("电视剧", T_PGC, 5),
        Tab("纪录片", T_PGC, 3),
        Tab("综艺", T_PGC, 7),
        Tab("动画", T_AREA, 1),
        Tab("游戏", T_AREA, 4),
        Tab("音乐", T_AREA, 3),
        Tab("舞蹈", T_AREA, 129),
        Tab("知识", T_AREA, 36),
        Tab("科技", T_AREA, 188),
        Tab("运动", T_AREA, 234),
        Tab("汽车", T_AREA, 223),
        Tab("生活", T_AREA, 160),
        Tab("美食", T_AREA, 211),
        Tab("动物圈", T_AREA, 217),
        Tab("鬼畜", T_AREA, 119),
        Tab("时尚", T_AREA, 155),
        Tab("娱乐", T_AREA, 5),
        Tab("影视", T_AREA, 181),
        Tab("资讯", T_AREA, 202),
        Tab("我的", T_MINE)
    )

    private lateinit var scroll: NestedScrollView
    private lateinit var container: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var tabContainer: LinearLayout

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var moreJob: Job? = null
    private var currentTab = 0
    private var loadMore: (suspend () -> List<VideoItem>)? = null
    private var moreAdapter: VideoAdapter? = null
    private var loadingMore = false
    private val tabViews = ArrayList<TextView>()
    private var firstFocusDone = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)
        scroll = findViewById(R.id.scroll)
        container = findViewById(R.id.container)
        tabScroll = findViewById(R.id.tabScroll)
        tabContainer = findViewById(R.id.tabContainer)

        findViewById<TextView>(R.id.btnSearch).setOnClickListener {
            startActivity(Intent(this, SearchActivity::class.java))
        }

        buildTabs()

        scroll.setOnScrollChangeListener { _, _, sy, _, _ ->
            val child = scroll.getChildAt(0) ?: return@setOnScrollChangeListener
            if (sy + scroll.height + dp(700) >= child.height) maybeLoadMore()
        }

        selectTab(0)
    }

    private fun buildTabs() {
        val colors = ColorStateList(
            arrayOf(
                intArrayOf(android.R.attr.state_focused),
                intArrayOf(android.R.attr.state_selected),
                intArrayOf()
            ),
            intArrayOf(
                Color.parseColor("#FB7299"),
                Color.parseColor("#FB7299"),
                Color.parseColor("#B3B8BF")
            )
        )
        tabs.forEachIndexed { i, tab ->
            val tv = TextView(this)
            tv.text = tab.name
            tv.textSize = 18f
            tv.gravity = Gravity.CENTER
            tv.isFocusable = true
            tv.isFocusableInTouchMode = true
            tv.setTextColor(colors)
            tv.setPadding(dp(13), dp(8), dp(13), dp(8))
            tv.setOnClickListener { selectTab(i) }
            tv.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    tabScroll.post {
                        tabScroll.smoothScrollTo((v.left - dp(90)).coerceAtLeast(0), 0)
                    }
                }
            }
            tabContainer.addView(tv)
            tabViews.add(tv)
        }
    }

    private fun selectTab(index: Int) {
        currentTab = index
        tabViews.forEachIndexed { i, v -> v.isSelected = i == index }
        job?.cancel()
        moreJob?.cancel()
        loadMore = null
        moreAdapter = null
        loadingMore = false
        container.removeAllViews()
        val tab = tabs[index]
        job = scope.launch {
            try {
                showTab(tab)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                addMessage("加载失败：${e.message ?: "网络异常"}")
            }
        }
    }

    private suspend fun <T> safe(block: suspend () -> List<T>): List<T> = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun showTab(tab: Tab) {
        when (tab.type) {
            T_RCMD -> {
                val pop = Api.popular(1, 20)
                if (pop.isNotEmpty()) {
                    addBannerRow(pop.take(8).map { if (it.badge.isEmpty()) it.copy(badge = "热门") else it })
                    addVideoRow(pop, "热门推荐")
                } else {
                    addMessage("热门加载失败，稍后再试")
                }
                val rank = safe { Api.ranking(0) }
                if (rank.isNotEmpty()) addVideoRow(rank, "全站排行榜")
                val pgc = safe { Api.pgcIndex(1, 1) }
                if (pgc.isNotEmpty()) addVideoRow(pgc, "番剧精选")
                val rcmd = Api.feedRcmd(1)
                val ad = addVideoRow(rcmd, "为你推荐")
                var page = 2
                loadMore = { Api.feedRcmd(page++) }
                moreAdapter = ad
            }
            T_POPULAR -> {
                val ad = addVideoRow(Api.popular(1, 20), "热门")
                var pn = 2
                loadMore = { Api.popular(pn++, 20) }
                moreAdapter = ad
            }
            T_PGC -> {
                val ad = addVideoRow(Api.pgcIndex(tab.arg, 1), tab.name + "精选")
                var p = 2
                loadMore = { Api.pgcIndex(tab.arg, p++) }
                moreAdapter = ad
            }
            T_AREA -> {
                val rank = safe { Api.ranking(tab.arg) }
                if (rank.isNotEmpty()) addVideoRow(rank, tab.name + "排行榜")
                val news = Api.newlist(tab.arg, 1)
                val ad = addVideoRow(news, tab.name + "最新投稿")
                var pn = 2
                loadMore = { Api.newlist(tab.arg, pn++) }
                moreAdapter = ad
            }
            T_MINE -> showMine()
        }
        if (!firstFocusDone) {
            firstFocusDone = true
            container.post { focusFirst() }
        }
    }

    private suspend fun showMine() {
        if (Api.isLogin()) {
            addHeader("你好，${Api.loginName()}")
            val his = safe { Api.history() }
            if (his.isNotEmpty()) {
                addVideoRow(his, "观看历史")
            } else {
                addMessage("还没有观看记录，去首页逛逛吧")
            }
            addActionButton("退出登录") {
                Api.logout()
                selectTab(currentTab)
            }
        } else {
            addHeader("登录 B站 账号")
            addActionButton("扫码登录") {
                startActivityForResult(Intent(this@HomeActivity, LoginActivity::class.java), REQ_LOGIN)
            }
            addMessage("登录后可同步大会员清晰度、观看历史与收藏")
        }
    }

    private fun addHeader(title: String) {
        val tv = TextView(this)
        tv.text = title
        tv.setTextColor(Color.parseColor("#F1F2F3"))
        tv.textSize = 21f
        tv.setTypeface(null, Typeface.BOLD)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(dp(26), dp(22), 0, dp(2))
        container.addView(tv, lp)
    }

    private fun addMessage(msg: String) {
        val tv = TextView(this)
        tv.text = msg
        tv.setTextColor(Color.parseColor("#9499A0"))
        tv.textSize = 16f
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(dp(26), dp(12), 0, dp(12))
        container.addView(tv, lp)
    }

    private fun addActionButton(text: String, action: () -> Unit) {
        val btn = TextView(this)
        btn.text = text
        btn.textSize = 18f
        btn.setTextColor(Color.WHITE)
        btn.gravity = Gravity.CENTER
        btn.setBackgroundResource(R.drawable.bg_button)
        btn.isFocusable = true
        btn.isFocusableInTouchMode = true
        btn.setPadding(dp(40), dp(13), dp(40), dp(13))
        btn.setOnClickListener { action() }
        btn.setOnFocusChangeListener { v, focused ->
            val s = if (focused) 1.05f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(dp(26), dp(10), 0, dp(10))
        container.addView(btn, lp)
    }

    private fun addBannerRow(items: List<VideoItem>) {
        val rv = RecyclerView(this)
        rv.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        rv.clipChildren = false
        rv.clipToPadding = false
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        rv.setPadding(dp(20), dp(14), dp(20), dp(16))
        rv.isNestedScrollingEnabled = false
        rv.adapter = BannerAdapter(items) { openDetail(it) }
        container.addView(
            rv,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun addVideoRow(items: List<VideoItem>, title: String?): VideoAdapter {
        if (title != null) addHeader(title)
        val rv = RecyclerView(this)
        rv.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        rv.clipChildren = false
        rv.clipToPadding = false
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        rv.setPadding(dp(20), dp(12), dp(20), dp(14))
        rv.isNestedScrollingEnabled = false
        val adapter = VideoAdapter(items.toMutableList(), false) { openDetail(it) }
        rv.adapter = adapter
        container.addView(
            rv,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return adapter
    }

    private fun openDetail(item: VideoItem) {
        DetailActivity.start(this, item)
    }

    private fun maybeLoadMore() {
        val f = loadMore ?: return
        val ad = moreAdapter ?: return
        if (loadingMore) return
        loadingMore = true
        moreJob = scope.launch {
            try {
                val more = f()
                if (more.isNotEmpty()) {
                    ad.addAll(more)
                } else {
                    loadMore = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                loadingMore = false
            }
        }
    }

    private fun focusFirst() {
        if (currentFocus != null) return
        val v = findFirstFocusable(container)
        if (v != null) {
            v.requestFocus()
        } else {
            container.postDelayed({ findFirstFocusable(container)?.requestFocus() }, 200)
        }
    }

    private fun findFirstFocusable(vg: ViewGroup): View? {
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i)
            if (c is ViewGroup) {
                val r = findFirstFocusable(c)
                if (r != null) return r
            }
            if (c.isFocusable && c.visibility == View.VISIBLE) return c
        }
        return null
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_LOGIN) selectTab(currentTab)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
