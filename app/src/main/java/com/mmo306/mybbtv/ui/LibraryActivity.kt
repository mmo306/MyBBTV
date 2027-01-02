package com.mmo306.mybbtv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.FavFolder
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.net.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** 历史 / 收藏（全部收藏夹） / 稍后播放 */
class LibraryActivity : Activity() {

    private lateinit var rvList: RecyclerView
    private lateinit var listAdapter: ListAdapter
    private lateinit var btnHistory: TextView
    private lateinit var btnFav: TextView
    private lateinit var btnLater: TextView
    private lateinit var btnBangumi: TextView
    private lateinit var btnDual: TextView
    private lateinit var tvStatus: TextView
    private lateinit var listRetainer: FocusRetainer
    private val items = ArrayList<VideoItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    private var mode = 0
    private var curFolderId = 0L
    private var curFolderTitle = ""
    private var userTouched = false
    private var lastListPos = 0
    private val pink = Color.parseColor("#FB7299")
    private val dim = Color.parseColor("#B3B8BF")

    private var attachedScale = 100

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = com.mmo306.mybbtv.Prefs.appScale
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)
        fitSystemBars()
        rvList = findViewById(R.id.rvList)
        btnHistory = findViewById(R.id.btnHistory)
        btnFav = findViewById(R.id.btnFav)
        btnLater = findViewById(R.id.btnLater)
        btnBangumi = findViewById(R.id.btnBangumi)
        btnDual = findViewById(R.id.btnDual)
        tvStatus = findViewById(R.id.tvLibraryStatus)

        val tabColors = resources.getColorStateList(R.color.library_tab_text, theme)
        btnHistory.setTextColor(tabColors)
        btnFav.setTextColor(tabColors)
        btnLater.setTextColor(tabColors)
        btnBangumi.setTextColor(tabColors)
        btnDual.setOnClickListener {
            // 只改当前分区的单双栏状态，切到别的分区用那个分区自己的记忆
            com.mmo306.mybbtv.Prefs.setLibraryDual(mode, !com.mmo306.mybbtv.Prefs.libraryDualOf(mode))
            applyDual()
            listRetainer.refocus(lastListPos, 60)
        }
        applyDual()

        listAdapter = ListAdapter(
            items,
            true,
            { pos -> if (pos >= 0) lastListPos = pos },
            { pos ->
                if (pos in items.indices) {
                    val it = items[pos]
                    if (it.kind == 1 && it.seasonId > 0L) {
                        openSeason(it)
                    } else {
                        val t = when (mode) {
                            0 -> "历史"
                            1 -> curFolderTitle.ifEmpty { "收藏" }
                            3 -> "追番"
                            else -> "稍后播放"
                        }
                        val src = when (mode) {
                            0 -> "history"
                            1 -> "fav_" + curFolderId
                            2 -> "later"
                            else -> ""
                        }
                        if (src.isEmpty()) {
                            FeedActivity.start(this, items, pos, t)
                        } else {
                            FeedActivity.startFromSource(this, src, it, pos, t)
                        }
                    }
                }
            },
            { item -> historyMeta(item) },
            { pos -> if (mode == 0 && pos in items.indices) confirmDeleteHistory(pos) }
        )
        rvList.clipChildren = false
        rvList.clipToPadding = false
        rvList.layoutManager = LinearLayoutManager(this)
        rvList.adapter = listAdapter
        rvList.itemAnimator = null
        rvList.overScrollMode = View.OVER_SCROLL_NEVER
        listRetainer = FocusRetainer(rvList)
        btnHistory.setOnClickListener { load(0) }
        btnFav.setOnClickListener { chooseFolder() }
        btnLater.setOnClickListener { load(2) }
        btnBangumi.setOnClickListener { load(3) }
        load(0)
    }

    private fun historyMeta(item: VideoItem): String {
        if (mode == 3) {
            val parts = ArrayList<String>()
            if (item.subtitle.isNotBlank()) parts.add(item.subtitle)
            if (item.viewCount > 0) parts.add(item.viewCount.toString() + "播放")
            return parts.joinToString(" · ")
        }
        if (mode != 0) {
            val parts = ArrayList<String>()
            if (item.ownerName.isNotBlank()) parts.add(item.ownerName)
            if (item.viewCount > 0) parts.add(item.viewCount.toString() + "播放")
            return parts.joinToString(" · ")
        }
        val parts = ArrayList<String>()
        if (item.ownerName.isNotBlank()) parts.add(item.ownerName)
        if (item.watchedSec > 0) {
            val w = item.watchedSec.coerceAtLeast(0)
            val d = item.durationSec
            parts.add(if (d > 0) "看到 " + formatDuration(w) + " / " + formatDuration(d) else "看到 " + formatDuration(w))
        }
        return parts.joinToString(" · ")
    }

    private fun confirmDeleteHistory(pos: Int) {
        val item = items.getOrNull(pos) ?: return
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle("删除观看记录")
            .setMessage("确定删除这条观看历史？\n" + item.title)
            .setPositiveButton("删除") { _, _ ->
                scope.launch {
                    try {
                        Api.delHistory(item.historyKid)
                        val p = items.indexOfFirst { it.bvid == item.bvid && it.historyKid == item.historyKid }
                        if (p >= 0) {
                            items.removeAt(p)
                            listAdapter.notifyItemRemoved(p)
                        }
                        com.mmo306.mybbtv.LocalCache.save("history", items.toList())
                        tvStatus.text = if (items.isEmpty()) "还没有观看记录" else ""
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        tvStatus.text = "删除失败：${e.message ?: "网络异常"}"
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun selectTab(m: Int) {
        mode = m
        btnHistory.isSelected = m == 0
        btnFav.isSelected = m == 1
        btnLater.isSelected = m == 2
        btnBangumi.isSelected = m == 3
        applyDual()
    }

    private fun applyDual() {
        val dual = com.mmo306.mybbtv.Prefs.libraryDualOf(mode)
        btnDual.text = if (dual) "双栏" else "单栏"
        btnDual.isSelected = dual
        val target = if (dual) GridLayoutManager(this, 2) else LinearLayoutManager(this)
        if (rvList.layoutManager?.javaClass != target.javaClass || (rvList.layoutManager is GridLayoutManager) != dual) {
            rvList.layoutManager = target
        }
    }

    private fun openSeason(item: VideoItem) {
        val sid = item.seasonId
        if (sid <= 0L) return
        job = scope.launch {
            try {
                val eps = kotlinx.coroutines.withContext(Dispatchers.IO) { Api.pgcEpisodes(sid) }
                if (eps.isEmpty()) {
                    tvStatus.text = "没有可播放的剧集"
                    return@launch
                }
                var start = 0
                var best = 0L
                eps.forEachIndexed { i, e ->
                    val p = if (e.bvid.isNotEmpty()) com.mmo306.mybbtv.Prefs.progressOf(e.bvid) else 0L
                    if (p > best) {
                        best = p
                        start = i
                    }
                }
                FeedActivity.start(this@LibraryActivity, eps.take(400), start.coerceIn(0, eps.size - 1), item.title)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvStatus.text = "番剧加载失败：" + (e.message ?: "网络异常")
            }
        }
    }

    private fun clearList(status: String) {
        job?.cancel()
        listRetainer.reset(0)
        lastListPos = 0
        items.clear()
        listAdapter.notifyDataSetChanged()
        tvStatus.text = status
    }

    private fun load(m: Int) {
        selectTab(m)
        clearList("加载中…")
        userTouched = false
        job = scope.launch {
            try {
                if (m != 0 && !Api.isLogin()) {
                    tvStatus.text = when (m) {
                        1 -> "登录后可查看收藏"
                        3 -> "登录后可查看追番"
                        else -> "登录后可查看稍后再看"
                    }
                    return@launch
                }
                when (m) {
                    0 -> loadHistoryAll()
                    2 -> loadLaterAll()
                    3 -> loadBangumiAll()
                    else -> loadFavAll()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvStatus.text = "加载失败：${e.message ?: "网络异常"}"
            }
        }
    }

    private fun addItems(list: List<VideoItem>) {
        val fresh = list.filter { v -> v.bvid.isNotEmpty() && items.none { it.bvid == v.bvid } }
        if (fresh.isEmpty()) return
        val start = items.size
        items.addAll(fresh)
        if (start == 0) {
            listAdapter.notifyDataSetChanged()
            if (!userTouched && currentFocus == null) focusFirst()
        } else {
            listAdapter.notifyItemRangeInserted(start, fresh.size)
        }
    }

    private suspend fun loadPagedCached(
        cacheName: String,
        pageSize: Int,
        fetch: suspend (Int) -> List<VideoItem>,
        emptyText: String,
        statusText: (Int) -> String
    ) {
        val cached = com.mmo306.mybbtv.LocalCache.load(cacheName)
        val cacheSet = cached.map { it.bvid }.toHashSet()
        if (cached.isNotEmpty()) {
            addItems(cached)
            tvStatus.text = "已显示缓存 " + items.size + " 条，正在刷新…"
        } else {
            tvStatus.text = "加载中…"
        }
        val fresh = ArrayList<VideoItem>()
        var page = 1
        var guard = 0
        while (guard < 300) {
            val list = fetch(page)
            if (list.isEmpty()) break
            fresh.addAll(list)
            guard++
            // 增量：整页都已在缓存里，说明后面都是旧数据，停止继续拉取
            if (cached.isNotEmpty() && list.all { cacheSet.contains(it.bvid) }) break
            // 不再用「本页不足 pageSize 就停」：收藏夹/稍后等接口会过滤失效稿件，可能少返回但后面还有
            page++
        }
        if (cached.isEmpty()) {
            addItems(fresh)
        } else {
            val freshNew = fresh.filter { it.bvid !in cacheSet }
            if (freshNew.isNotEmpty()) {
                items.addAll(0, freshNew)
                listAdapter.notifyItemRangeInserted(0, freshNew.size)
                lastListPos += freshNew.size
                listRetainer.offset(freshNew.size)
            }
        }
        val merged = (fresh + cached.filter { c -> fresh.none { it.bvid == c.bvid } }).take(5000)
        com.mmo306.mybbtv.LocalCache.save(cacheName, merged)
        tvStatus.text = if (items.isEmpty()) emptyText else statusText(items.size)
    }

    /** 历史：游标翻页，自动连续加载全部（有缓存则增量） */
    private suspend fun loadHistoryAll() {
        val cached = com.mmo306.mybbtv.LocalCache.load("history")
        val cacheSet = cached.map { it.bvid }.toHashSet()
        if (cached.isNotEmpty()) {
            addItems(cached)
            tvStatus.text = "已显示缓存 " + items.size + " 条，正在刷新…"
        } else {
            tvStatus.text = "加载中…"
        }
        var max = 0L
        var viewAt = 0L
        var pages = 0
        val fresh = ArrayList<VideoItem>()
        while (pages < 300) {
            val res = Api.history(max, viewAt)
            if (res.items.isEmpty()) break
            fresh.addAll(res.items)
            pages++
            if (cached.isNotEmpty() && res.items.all { cacheSet.contains(it.bvid) }) break
            if (!res.hasMore) break
            max = res.nextMax
            viewAt = res.nextViewAt
        }
        if (cached.isEmpty()) {
            addItems(fresh)
        } else {
            val freshNew = fresh.filter { it.bvid !in cacheSet }
            if (freshNew.isNotEmpty()) {
                items.addAll(0, freshNew)
                listAdapter.notifyItemRangeInserted(0, freshNew.size)
                lastListPos += freshNew.size
                listRetainer.offset(freshNew.size)
            }
        }
        val merged = (fresh + cached.filter { c -> fresh.none { it.bvid == c.bvid } }).take(5000)
        com.mmo306.mybbtv.LocalCache.save("history", merged)
        tvStatus.text = if (items.isEmpty()) "还没有观看记录" else "共 " + items.size + " 条历史"
    }

    /** 稍后再看 */
    private suspend fun loadLaterAll() {
        loadPagedCached(
            cacheName = "later",
            pageSize = 20,
            fetch = { p -> Api.laterList(p) },
            emptyText = "稍后再看列表是空的",
            statusText = { n -> "共 " + n + " 个稍后再看" }
        )
    }

    /** 追番（B站追番列表） */
    private suspend fun loadBangumiAll() {
        val mid = Api.loginMid()
        if (mid <= 0L) {
            tvStatus.text = "登录后可查看追番"
            return
        }
        loadPagedCached(
            cacheName = "follow_bangumi",
            pageSize = 24,
            fetch = { p -> Api.bangumiFollowList(mid, p, 24) },
            emptyText = "还没有追番",
            statusText = { n -> "共追了 " + n + " 部番" }
        )
    }

    /** 收藏夹 */
    private suspend fun loadFavAll() {
        val fid = curFolderId
        if (fid <= 0L) return
        loadPagedCached(
            cacheName = "fav_" + fid,
            pageSize = 20,
            fetch = { p -> Api.favList(fid, p) },
            emptyText = curFolderTitle + " · 空",
            statusText = { n -> curFolderTitle + " · 共 " + n + " 个视频" }
        )
    }

    private fun chooseFolder() {
        selectTab(1)
        clearList("加载中…")
        userTouched = false
        job = scope.launch {
            if (!Api.isLogin()) {
                tvStatus.text = "登录后可查看收藏"
                return@launch
            }
            val folders: List<FavFolder> = try {
                Api.favFolders()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvStatus.text = "收藏夹加载失败：${e.message ?: "网络异常"}"
                return@launch
            }
            if (folders.isEmpty()) {
                tvStatus.text = "没有找到收藏夹"
                return@launch
            }
            tvStatus.text = "选择收藏夹"
            val labels = folders.map { it.title + "（" + it.count + "）" }.toTypedArray()
            AlertDialog.Builder(this@LibraryActivity, R.style.AppDialog)
                .setTitle("选择收藏夹")
                .setItems(labels) { _, which ->
                    val f = folders[which]
                    curFolderId = f.id
                    curFolderTitle = f.title
                    clearList("加载中…")
                    userTouched = false
                    job = scope.launch {
                        try {
                            loadFavAll()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            tvStatus.text = "加载失败：${e.message ?: "网络异常"}"
                        }
                    }
                }
                .setOnCancelListener { if (items.isEmpty()) tvStatus.text = "选择收藏夹" }
                .show()
        }
    }

    private fun focusFirst() {
        if (items.isNotEmpty()) {
            rvList.postDelayed({
                rvList.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
            }, 120)
        }
    }

    private fun isOnTabBar(): Boolean {
        val f = currentFocus ?: return false
        return f === btnHistory || f === btnFav || f === btnLater || f === btnBangumi
    }

    private fun focusCurrentTab() {
        when (mode) {
            0 -> btnHistory
            1 -> btnFav
            3 -> btnBangumi
            else -> btnLater
        }.requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                // 第一次返回：焦点回到当前所在分区栏；再按返回才回主页
                if (isOnTabBar()) {
                    finish()
                } else {
                    focusCurrentTab()
                }
                return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                // 从列表/单双栏按钮往上：回到当前分区自己的标签，而不是按位置落回别的分区
                val f = currentFocus
                if (f === btnDual) {
                    focusCurrentTab()
                    return true
                }
                if (f != null && f.parent === rvList) {
                    val pos = rvList.getChildAdapterPosition(f)
                    val cols = if (rvList.layoutManager is GridLayoutManager) 2 else 1
                    if (pos in 0 until cols && !rvList.canScrollVertically(-1)) {
                        focusCurrentTab()
                        return true
                    }
                }
            }
            userTouched = true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (attachedScale != 0 && com.mmo306.mybbtv.Prefs.appScale != attachedScale) recreate()
    }
}
