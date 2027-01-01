package com.mmo306.mybbtv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.formatCount
import com.mmo306.mybbtv.model.PlayData
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.net.Api
import com.mmo306.mybbtv.net.arr
import com.mmo306.mybbtv.net.long
import com.mmo306.mybbtv.net.obj
import com.mmo306.mybbtv.net.objects
import com.mmo306.mybbtv.net.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * 首页（云视听小电视布局）：顶部搜索/历史收藏/账号 + 频道标签 + 左侧视频列表 + 右侧自动播放预览。
 */
class HomeActivity : Activity() {

    private data class Tab(val name: String, val type: Int, val arg: Int = 0)

    companion object {
        private const val T_RCMD = 0
        private const val T_POPULAR = 1
        private const val T_AREA = 2
    }

    private val tabs = listOf(
        Tab("推荐", T_RCMD),
        Tab("热门", T_POPULAR),
        Tab("动画", T_AREA, 1),
        Tab("游戏", T_AREA, 4),
        Tab("音乐", T_AREA, 3),
        Tab("舞蹈", T_AREA, 129),
        Tab("知识", T_AREA, 36),
        Tab("科技", T_AREA, 188),
        Tab("生活", T_AREA, 160),
        Tab("美食", T_AREA, 211),
        Tab("动物圈", T_AREA, 217),
        Tab("鬼畜", T_AREA, 119),
        Tab("时尚", T_AREA, 155),
        Tab("娱乐", T_AREA, 5),
        Tab("影视", T_AREA, 181),
        Tab("资讯", T_AREA, 202)
    )

    private data class CachedPlay(val data: PlayData, val cid: Long)

    private lateinit var rvList: RecyclerView
    private lateinit var listAdapter: ListAdapter
    private lateinit var previewPlayerView: PlayerView
    private lateinit var previewPoster: ImageView
    private lateinit var pvLoading: TextView
    private lateinit var tvPreviewLike: TextView
    private lateinit var rvTabs: RecyclerView
    private lateinit var tabAdapter: TabAdapter

    private lateinit var player: ExoPlayer
    private val items = ArrayList<VideoItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val playCache = LinkedHashMap<String, CachedPlay>()

    private var currentTab = 0
    private var freshIdx = 1
    private var pn = 1
    private var loadingMore = false
    private var noMore = false
    private var previewPos = -1
    private var job: Job? = null
    private var playJob: Job? = null
    private var detailJob: Job? = null
    private var moreJob: Job? = null
    private var usingDurl = false
    private var wasPlaying = false
    private var autoPlaying = false

    private val pink = Color.parseColor("#FB7299")
    private val tabDim = Color.parseColor("#B3B8BF")

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_home)

        rvList = findViewById(R.id.rvList)
        previewPlayerView = findViewById(R.id.previewPlayer)
        previewPoster = findViewById(R.id.previewPoster)
        pvLoading = findViewById(R.id.pvLoading)
        tvPreviewLike = findViewById(R.id.tvPreviewLike)
        rvTabs = findViewById(R.id.rvTabs)
        rvTabs.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        rvTabs.itemAnimator = null
        tabAdapter = TabAdapter()
        rvTabs.adapter = tabAdapter

        findViewById<TextView>(R.id.btnSearch).setOnClickListener {
            startActivity(Intent(this, SearchActivity::class.java))
        }
        findViewById<TextView>(R.id.btnLibrary).setOnClickListener {
            startActivity(Intent(this, LibraryActivity::class.java))
        }
        findViewById<TextView>(R.id.btnAccount).setOnClickListener {
            startActivity(Intent(this, MineActivity::class.java))
        }
        findViewById<TextView>(R.id.btnOriginal).setOnClickListener {
            items.getOrNull(previewPos)?.let { openOriginal(it) }
        }

        player = ExoPlayer.Builder(this).build()
        previewPlayerView.player = player
        previewPlayerView.setUseController(false)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> {
                        pvLoading.visibility = View.GONE
                        previewPoster.visibility = View.GONE
                    }
                    Player.STATE_BUFFERING -> {
                        pvLoading.visibility = View.VISIBLE
                        pvLoading.text = "缓冲中…"
                    }
                    Player.STATE_ENDED -> if (Prefs.autoNext) focusNext()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!usingDurl) {
                    val item = items.getOrNull(previewPos)
                    if (item != null) playPreview(item, forceDurl = true) else showPreviewError(error)
                } else {
                    showPreviewError(error)
                }
            }
        })

        listAdapter = ListAdapter(items, { pos -> onItemFocused(pos) }, { pos -> openFullscreen(pos) })
        rvList.layoutManager = LinearLayoutManager(this)
        rvList.adapter = listAdapter
        rvList.itemAnimator = null
        rvList.overScrollMode = View.OVER_SCROLL_NEVER
        rvList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!recyclerView.canScrollVertically(1)) loadMore()
            }
        })

        selectTab(0)
    }

    // ---------------- 标签栏 ----------------

    private inner class TabAdapter : RecyclerView.Adapter<TabAdapter.VH>() {
        var selected = 0

        inner class VH(val box: LinearLayout, val tv: TextView, val underline: View) : RecyclerView.ViewHolder(box)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val box = LinearLayout(this@HomeActivity)
            box.orientation = LinearLayout.VERTICAL
            box.gravity = Gravity.CENTER_HORIZONTAL
            box.isFocusable = true
            box.isFocusableInTouchMode = true
            box.setPadding(dp(9), dp(4), dp(9), dp(2))
            val tv = TextView(this@HomeActivity)
            tv.textSize = 17f
            box.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            val underline = View(this@HomeActivity)
            underline.setBackgroundColor(pink)
            box.addView(underline, LinearLayout.LayoutParams(dp(26), dp(3)))
            box.layoutParams = RecyclerView.LayoutParams(RecyclerView.LayoutParams.WRAP_CONTENT, RecyclerView.LayoutParams.MATCH_PARENT)
            val vh = VH(box, tv, underline)
            box.setOnClickListener { onClickTab(vh.bindingAdapterPosition) }
            box.setOnFocusChangeListener { _, _ -> bindColor(vh) }
            return vh
        }

        private fun bindColor(vh: VH) {
            val pos = vh.bindingAdapterPosition
            if (pos < 0 || pos >= tabs.size) return
            vh.tv.text = tabs[pos].name
            val sel = pos == selected
            val focused = vh.box.isFocused
            vh.tv.setTextColor(if (sel || focused) pink else tabDim)
            vh.tv.setTypeface(null, if (sel) Typeface.BOLD else Typeface.NORMAL)
            vh.underline.visibility = if (sel) View.VISIBLE else View.INVISIBLE
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.tv.text = tabs[position].name
            bindColor(holder)
        }

        fun select(i: Int) {
            val old = selected
            selected = i
            if (old in tabs.indices) notifyItemChanged(old)
            if (i in tabs.indices) notifyItemChanged(i)
        }

        override fun getItemCount(): Int = tabs.size
    }

    private fun onClickTab(index: Int) {
        if (index in tabs.indices) selectTab(index)
    }

    private fun selectTab(index: Int) {
        currentTab = index
        tabAdapter.select(index)
        rvTabs.post { rvTabs.scrollToPosition(index) }
        job?.cancel()
        moreJob?.cancel()
        playJob?.cancel()
        items.clear()
        listAdapter.notifyDataSetChanged()
        pn = 1
        freshIdx = 1
        loadingMore = false
        noMore = false
        previewPos = -1
        pvLoading.visibility = View.VISIBLE
        pvLoading.text = "加载中…"
        val tab = tabs[index]
        job = scope.launch {
            try {
                val list = when (tab.type) {
                    T_RCMD -> Api.feedRcmd(freshIdx++, Prefs.pageSize)
                    T_POPULAR -> Api.popular(pn++, 20)
                    else -> {
                        pn = 1
                        Api.ranking(tab.arg)
                    }
                }
                if (list.isEmpty()) {
                    pvLoading.visibility = View.VISIBLE
                    pvLoading.text = "暂无内容"
                    return@launch
                }
                listAdapter.addAll(list)
                focusItem(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pvLoading.visibility = View.VISIBLE
                pvLoading.text = "加载失败：${e.message ?: "网络异常"}"
            }
        }
    }

    private fun loadMore() {
        if (loadingMore || noMore || items.isEmpty()) return
        val tab = tabs[currentTab]
        loadingMore = true
        moreJob = scope.launch {
            try {
                val list = when (tab.type) {
                    T_RCMD -> Api.feedRcmd(freshIdx++, Prefs.pageSize)
                    T_POPULAR -> Api.popular(pn++, 20)
                    else -> Api.newlist(tab.arg, pn++)
                }
                if (list.isEmpty()) noMore = true else listAdapter.addAll(list)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                noMore = true
            } finally {
                loadingMore = false
            }
        }
    }

    private fun focusItem(pos: Int) {
        if (pos < 0 || pos >= items.size) return
        rvList.post {
            rvList.scrollToPosition(pos)
            rvList.postDelayed({
                rvList.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus()
            }, 120)
        }
    }

    // ---------------- 预览 ----------------

    private fun onItemFocused(pos: Int) {
        if (pos < 0 || pos >= items.size) return
        previewPos = pos
        val item = items[pos]
        tvPreviewLike.text = if (item.likeCount > 0) "♥ " + formatCount(item.likeCount) else ""
        playPreview(item)
        if (pos >= items.size - 3) loadMore()
        loadPreviewDetail(pos, item.bvid)
    }

    private fun playPreview(item: VideoItem, forceDurl: Boolean = false) {
        playJob?.cancel()
        pvLoading.visibility = View.VISIBLE
        pvLoading.text = "加载中…"
        previewPoster.visibility = View.VISIBLE
        playJob = scope.launch {
            try {
                var cid = item.cid
                var data: PlayData? = null
                if (!forceDurl) {
                    val cached = playCache.remove(item.bvid)
                    if (cached != null) {
                        data = cached.data
                        cid = cached.cid
                    }
                }
                if (data == null) {
                    if (cid <= 0L) {
                        val d = Api.videoDetail(item.bvid)
                        cid = d.arr("pages").objects().firstOrNull()?.long("cid") ?: 0L
                    }
                    if (cid <= 0L) throw IOException("没有可播放的分P")
                    data = Api.play(item.bvid, cid, Prefs.qn, forceDurl)
                }
                usingDurl = data.dash == null
                if (items.getOrNull(previewPos)?.bvid == item.bvid && item.cid != cid) {
                    items[previewPos] = item.copy(cid = cid)
                }
                if (!forceDurl) {
                    playCache[item.bvid] = CachedPlay(data, cid)
                    while (playCache.size > 3) playCache.remove(playCache.keys.first())
                }
                player.setMediaSource(PlayerSources.build(data), true)
                player.prepare()
                player.playWhenReady = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!forceDurl) playPreview(item, true) else showPreviewErrorMsg(e)
            }
        }
    }

    private fun showPreviewError(error: PlaybackException) {
        pvLoading.visibility = View.VISIBLE
        pvLoading.text = "播放失败：${error.errorCodeName}"
    }

    private fun showPreviewErrorMsg(e: Exception) {
        pvLoading.visibility = View.VISIBLE
        pvLoading.text = "加载失败：${e.message ?: "网络异常"}"
    }

    private fun focusNext() {
        val next = previewPos + 1
        if (next < items.size) {
            rvList.post {
                rvList.scrollToPosition(next)
                rvList.postDelayed({
                    rvList.findViewHolderForAdapterPosition(next)?.itemView?.requestFocus()
                }, 120)
            }
        } else {
            loadMore()
        }
    }

    private fun loadPreviewDetail(pos: Int, bvid: String) {
        detailJob?.cancel()
        detailJob = scope.launch {
            try {
                val d = Api.videoDetail(bvid)
                if (items.getOrNull(pos)?.bvid != bvid) return@launch
                val stat = d.obj("stat")
                val owner = d.obj("owner")
                val cur = items[pos]
                items[pos] = cur.copy(
                    ownerName = owner.str("name").ifEmpty { cur.ownerName },
                    ownerMid = owner.long("mid").let { if (it > 0) it else cur.ownerMid },
                    likeCount = stat.long("like").let { if (it > 0) it else cur.likeCount },
                    danmakuCount = stat.long("danmaku").let { if (it > 0) it else cur.danmakuCount },
                    viewCount = stat.long("view").let { if (it > 0) it else cur.viewCount }
                )
                listAdapter.notifyItemChanged(pos)
                if (previewPos == pos) {
                    tvPreviewLike.text = if (items[pos].likeCount > 0) "♥ " + formatCount(items[pos].likeCount) else ""
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    // ---------------- 交互 ----------------

    private fun openFullscreen(pos: Int) {
        if (items.isEmpty()) return
        FeedActivity.start(this, items, pos.coerceIn(0, items.size - 1), tabs[currentTab].name)
    }

    private fun openOriginal(item: VideoItem) {
        val url = "https://www.bilibili.com/video/" + item.bvid
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("bilibili", url))
        } catch (_: Exception) {
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            AlertDialog.Builder(this).setTitle("原片链接").setMessage(url).setPositiveButton("知道了", null).show()
        }
    }

    private fun showMenu() {
        val logged = Api.isLogin()
        val opts = arrayOf(
            if (logged) "账号中心（${Api.loginName()}）" else "扫码登录 B站 账号",
            "历史 / 收藏",
            "设置",
            "刷新列表",
            "退出应用"
        )
        AlertDialog.Builder(this)
            .setTitle("更多")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> startActivity(Intent(this, if (logged) MineActivity::class.java else LoginActivity::class.java))
                    1 -> startActivity(Intent(this, LibraryActivity::class.java))
                    2 -> startActivity(Intent(this, SettingsActivity::class.java))
                    3 -> selectTab(currentTab)
                    4 -> finish()
                }
            }
            .show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    showMenu()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    finish()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        super.onPause()
        wasPlaying = player.playWhenReady
        autoPlaying = player.isPlaying
        player.pause()
    }

    override fun onResume() {
        super.onResume()
        if (wasPlaying) player.play()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}
