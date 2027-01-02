package com.mmo306.mybbtv.ui

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.net.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 搜索页（参考云视听小电视）：左侧屏幕键盘 + 中间猜你想搜 + 右侧结果（综合 / 影视 / 视频） */
class SearchActivity : Activity() {

    companion object {
        const val EXTRA_ACTION = "action"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var attachedScale = 100

    private lateinit var tvQuery: TextView
    private lateinit var tvSuggestTitle: TextView
    private lateinit var rvKeys: RecyclerView
    private lateinit var rvSuggest: RecyclerView
    private lateinit var rvResults: RecyclerView
    private lateinit var tvStatus: TextView
    private lateinit var sortRow: View
    private lateinit var tabAll: TextView
    private lateinit var tabBangumi: TextView
    private lateinit var tabMedia: TextView
    private lateinit var tabVideo: TextView
    private lateinit var sortDefault: TextView
    private lateinit var sortNew: TextView
    private lateinit var sortPlay: TextView
    private lateinit var etHidden: EditText

    private val keys: List<String> = ('A'..'Z').map { it.toString() } + (0..9).map { it.toString() }

    private var query = ""
    private var keyword = ""
    private var tab = 0
    private var sort = 0
    private var page = 1
    private var loading = false
    private var hasMore = true
    private var job: Job? = null
    private var suggestJob: Job? = null

    private val results = ArrayList<VideoItem>()
    private lateinit var resultsAdapter: VideoAdapter
    private lateinit var resultsRetainer: FocusRetainer
    private lateinit var keyAdapter: KeysAdapter
    private lateinit var suggestAdapter: SuggestAdapter

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = com.mmo306.mybbtv.Prefs.appScale
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)
        fitSystemBars()

        tvQuery = findViewById(R.id.tvQuery)
        tvSuggestTitle = findViewById(R.id.tvSuggestTitle)
        rvKeys = findViewById(R.id.rvKeys)
        rvSuggest = findViewById(R.id.rvSuggest)
        rvResults = findViewById(R.id.rvResults)
        tvStatus = findViewById(R.id.tvStatus)
        sortRow = findViewById(R.id.sortRow)
        tabAll = findViewById(R.id.tabAll)
        tabBangumi = findViewById(R.id.tabBangumi)
        tabMedia = findViewById(R.id.tabMedia)
        tabVideo = findViewById(R.id.tabVideo)
        sortDefault = findViewById(R.id.sortDefault)
        sortNew = findViewById(R.id.sortNew)
        sortPlay = findViewById(R.id.sortPlay)
        etHidden = findViewById(R.id.etHidden)

        keyAdapter = KeysAdapter { c -> onKey(c) }
        rvKeys.layoutManager = GridLayoutManager(this, 6)
        rvKeys.adapter = keyAdapter
        rvKeys.itemAnimator = null
        rvKeys.overScrollMode = View.OVER_SCROLL_NEVER

        suggestAdapter = SuggestAdapter { term ->
            query = term
            updateQueryText()
            runSearch(term)
            focusRightPane()
        }
        rvSuggest.layoutManager = LinearLayoutManager(this)
        rvSuggest.adapter = suggestAdapter
        rvSuggest.itemAnimator = null
        rvSuggest.overScrollMode = View.OVER_SCROLL_NEVER

        resultsAdapter = VideoAdapter(results, { item -> onResultClick(item) })
        rvResults.clipChildren = false
        rvResults.clipToPadding = false
        rvResults.layoutManager = GridLayoutManager(this, 3)
        rvResults.adapter = resultsAdapter
        rvResults.itemAnimator = null
        resultsRetainer = FocusRetainer(rvResults)
        rvResults.overScrollMode = View.OVER_SCROLL_NEVER
        rvResults.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!recyclerView.canScrollVertically(1)) loadMore()
            }
        })

        findViewById<TextView>(R.id.btnClear).setOnClickListener { clearAll() }
        findViewById<TextView>(R.id.btnBackspace).setOnClickListener { backspace() }
        findViewById<TextView>(R.id.btnSysKeyboard).setOnClickListener { openSystemKeyboard() }

        tabAll.setOnClickListener { setTab(0) }
        tabBangumi.setOnClickListener { setTab(1) }
        tabMedia.setOnClickListener { setTab(2) }
        tabVideo.setOnClickListener { setTab(3) }
        sortDefault.setOnClickListener { setSort(0) }
        sortNew.setOnClickListener { setSort(1) }
        sortPlay.setOnClickListener { setSort(2) }

        etHidden.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                val t = etHidden.text.toString().trim()
                if (t.isNotEmpty()) {
                    query = t
                    updateQueryText()
                    runSearch(t)
                }
                etHidden.text.clear()
                hideSystemKeyboard()
                true
            } else false
        }

        styleTabs()
        styleSorts()
        updateQueryText()
        tvStatus.text = "输入关键字开始搜索"

        if (intent?.getStringExtra(EXTRA_ACTION) == "clear") {
            clearAll()
            val b = findViewById<TextView>(R.id.btnClear)
            b.post { b.requestFocus() }
        } else {
            rvKeys.post {
                rvKeys.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
            }
        }
    }

    // ---------------- 输入 ----------------

    private fun onKey(c: String) {
        if (query.length < 30) {
            query += c
            updateQueryText()
        }
    }

    private fun backspace() {
        if (query.isNotEmpty()) {
            query = query.dropLast(1)
            updateQueryText()
        }
    }

    private fun clearAll() {
        query = ""
        keyword = ""
        results.clear()
        resultsAdapter.setAll(emptyList())
        suggestAdapter.setAll(emptyList())
        tvStatus.text = "输入关键字开始搜索"
        updateQueryText()
    }

    private fun historyList(): List<String> =
        Prefs.searchHistory.split("\n").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    private fun recordSearch(kw: String) {
        val k = kw.trim()
        if (k.isEmpty()) return
        val list = ArrayList<String>()
        list.add(k)
        for (h in historyList()) if (h != k && list.size < 30) list.add(h)
        Prefs.searchHistory = list.joinToString("\n")
    }

    private fun updateQueryText() {
        tvQuery.text = query.ifEmpty { "输入关键字" }
        suggestJob?.cancel()
        if (query.isBlank()) {
            // 空输入时显示历史搜索
            tvSuggestTitle.text = "历史搜索"
            suggestAdapter.setAll(historyList())
            return
        }
        tvSuggestTitle.text = "猜你想搜"
        suggestJob = scope.launch {
            delay(280)
            val list = try {
                Api.searchSuggest(query)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            suggestAdapter.setAll(list)
        }
    }

    /** 点词条触发搜索后，焦点自动移到右侧当前标签（默认综合） */
    private fun focusRightPane() {
        val target = when (tab) {
            1 -> tabBangumi
            2 -> tabMedia
            3 -> tabVideo
            else -> tabAll
        }
        target.post { target.requestFocus() }
    }

    private fun openSystemKeyboard() {
        etHidden.requestFocus()
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(etHidden, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideSystemKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(etHidden.windowToken, 0)
        rvKeys.post { rvKeys.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
    }

    // ---------------- 结果 ----------------

    private fun setTab(i: Int) {
        tab = i
        styleTabs()
        sortRow.visibility = if (tab == 2 || tab == 1) View.GONE else View.VISIBLE
        if (keyword.isNotBlank()) loadResults(reset = true)
    }

    private fun styleTabs() {
        tabAll.isSelected = tab == 0
        tabBangumi.isSelected = tab == 1
        tabMedia.isSelected = tab == 2
        tabVideo.isSelected = tab == 3
    }

    private fun setSort(i: Int) {
        sort = i
        styleSorts()
        if (keyword.isNotBlank()) loadResults(reset = true)
    }

    private fun styleSorts() {
        sortDefault.isSelected = sort == 0
        sortNew.isSelected = sort == 1
        sortPlay.isSelected = sort == 2
    }

    private fun orderName(): String = when (sort) {
        1 -> "pubdate"
        2 -> "click"
        else -> "totalrank"
    }

    private fun runSearch(kw: String) {
        if (kw.isBlank()) return
        keyword = kw
        recordSearch(kw)
        loadResults(reset = true)
    }

    private fun loadMore() {
        if (loading || !hasMore || keyword.isBlank() || tab == 1 || tab == 2) return
        loadResults(reset = false)
    }

    private fun loadResults(reset: Boolean) {
        if (keyword.isBlank()) return
        if (reset) {
            job?.cancel()
            loading = false
            page = 1
            hasMore = true
            resultsRetainer.reset(0)
            results.clear()
            resultsAdapter.setAll(emptyList())
        }
        if (loading) return
        loading = true
        tvStatus.text = if (results.isEmpty()) "加载中…" else ""
        val p = page
        val kw = keyword
        val curTab = tab
        job = scope.launch {
            try {
                val list: List<VideoItem>
                var videoCount = 0
                if (curTab == 1) {
                    list = Api.searchPgc(kw, bangumiOnly = true)
                } else if (curTab == 2) {
                    list = Api.searchPgc(kw)
                } else if (curTab == 0) {
                    // 综合：影视（番剧/电影）置前 + 视频结果
                    val pgc = if (p == 1) {
                        try {
                            Api.searchPgc(kw)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            emptyList()
                        }
                    } else {
                        emptyList()
                    }
                    val vids = Api.search(kw, p, orderName())
                    videoCount = vids.size
                    list = pgc + vids
                } else {
                    val vids = Api.search(kw, p, orderName())
                    videoCount = vids.size
                    list = vids
                }
                if (resultsAdapter.itemCount == 0 && list.isEmpty()) {
                    tvStatus.text = "没有找到相关内容"
                } else {
                    tvStatus.text = ""
                }
                if (reset) {
                    results.clear()
                    results.addAll(list)
                    resultsAdapter.setAll(list)
                    rvResults.post { rvResults.scrollToPosition(0) }
                } else {
                    results.addAll(list)
                    resultsAdapter.addAll(list)
                }
                if (curTab == 1 || curTab == 2) {
                    hasMore = false
                } else {
                    hasMore = videoCount >= 15
                    if (hasMore) page = p + 1
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvStatus.text = "搜索失败：${e.message ?: "网络异常"}"
            } finally {
                loading = false
            }
        }
    }

    private fun onResultClick(item: VideoItem) {
        if (item.kind == 1 && item.seasonId > 0L) {
            openSeason(item)
            return
        }
        val idx = results.indexOfFirst { it.bvid == item.bvid }
        FeedActivity.start(this, results, if (idx >= 0) idx else 0, "搜索：" + keyword)
    }

    /** 番剧 / 影视结果：拉取整季剧集后进入全屏播放 */
    private fun openSeason(item: VideoItem) {
        val sid = item.seasonId
        scope.launch {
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
                FeedActivity.start(this@SearchActivity, eps.take(400), start.coerceIn(0, eps.size - 1), item.title)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvStatus.text = "番剧加载失败：" + (e.message ?: "网络异常")
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // 退格按钮固定绑定菜单键
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_MENU) {
            backspace()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        if (attachedScale != com.mmo306.mybbtv.Prefs.appScale) recreate()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ---------------- 适配器 ----------------

    private inner class KeysAdapter(private val onClick: (String) -> Unit) : RecyclerView.Adapter<KeysAdapter.VH>() {
        inner class VH(val view: TextView) : RecyclerView.ViewHolder(view)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_key, parent, false) as TextView
            val vh = VH(v)
            v.setOnFocusChangeListener { view, focused ->
                val s = if (focused) 1.1f else 1f
                view.animate().scaleX(s).scaleY(s).setDuration(90).start()
            }
            v.setOnClickListener { onClick(keys[vh.bindingAdapterPosition]) }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.view.text = keys[position]
        }

        override fun getItemCount(): Int = keys.size
    }

    private inner class SuggestAdapter(private val onClick: (String) -> Unit) : RecyclerView.Adapter<SuggestAdapter.VH>() {
        private val items = ArrayList<String>()
        inner class VH(val view: TextView) : RecyclerView.ViewHolder(view)

        fun setAll(list: List<String>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_suggest, parent, false) as TextView
            val vh = VH(v)
            v.setOnClickListener { onClick(items[vh.bindingAdapterPosition]) }
            return vh
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.view.text = items[position]
        }

        override fun getItemCount(): Int = items.size
    }
}
