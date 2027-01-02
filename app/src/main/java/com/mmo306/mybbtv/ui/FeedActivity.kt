package com.mmo306.mybbtv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import coil.load
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.fixCover
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.PlayData
import com.mmo306.mybbtv.model.SponsorSeg
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.net.Api
import com.mmo306.mybbtv.net.arr
import com.mmo306.mybbtv.net.int
import com.mmo306.mybbtv.net.long
import com.mmo306.mybbtv.net.obj
import com.mmo306.mybbtv.net.objects
import com.mmo306.mybbtv.net.str
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.abs

/**
 * 全屏视频流 + 可隐藏的首页列表（二级界面）。
 * 列表作为覆盖层显示在视频之上，点击列表项直接隐藏列表进入干净全屏（不新开页面、不产生第二个播放器）。
 */
class FeedActivity : Activity() {

    companion object {
        private const val EXTRA_ITEMS = "items"
        private const val EXTRA_SOURCE = "source"
        private const val EXTRA_ITEM = "item"
        private const val EXTRA_INDEX = "index"
        private const val EXTRA_TITLE = "title"

        private const val T_RCMD = 0
        private const val T_POPULAR = 1
        private const val T_AREA = 2
        private const val T_BANGUMI = 3

        private val QN_NAME = mapOf(
            127 to "自动", 126 to "杜比", 125 to "HDR", 120 to "4K", 116 to "1080P60",
            112 to "1080P+", 80 to "1080P", 64 to "720P", 32 to "480P", 16 to "360P"
        )
        private val QN_DESC = mapOf(
            127 to "自动", 120 to "4K 超清", 80 to "1080P 高清", 64 to "720P 高清",
            32 to "480P 清晰", 16 to "360P 流畅"
        )
        private val PLAY_MODES = arrayOf("自动连播", "单集循环", "列表循环", "播完暂停", "播完退出")

        fun startFromSource(ctx: Context, source: String, item: VideoItem, index: Int, title: String) {
            val i = Intent(ctx, FeedActivity::class.java)
            i.putExtra(EXTRA_SOURCE, source)
            i.putExtra(EXTRA_ITEM, Gson().toJson(item))
            i.putExtra(EXTRA_INDEX, index)
            i.putExtra(EXTRA_TITLE, title)
            ctx.startActivity(i)
        }

        fun start(ctx: Context, items: List<VideoItem>? = null, index: Int = 0, title: String = "") {
            val i = Intent(ctx, FeedActivity::class.java)
            if (items != null) i.putExtra(EXTRA_ITEMS, Gson().toJson(items))
            i.putExtra(EXTRA_INDEX, index)
            i.putExtra(EXTRA_TITLE, title)
            ctx.startActivity(i)
        }
    }

    private data class Tab(val name: String, val type: Int, val arg: Int = 0, val key: String = "")

    private data class CachedPlay(val data: PlayData, val cid: Long)

    /** 全部分区（key 用于持久化保存显示与顺序） */
    private val allTabs = listOf(
        Tab("推荐", T_RCMD, 0, "rcmd"),
        Tab("热门", T_POPULAR, 0, "popular"),
        Tab("动画", T_AREA, 1, "douga"),
        Tab("游戏", T_AREA, 4, "game"),
        Tab("番剧", T_BANGUMI, 1, "bangumi"),
        Tab("音乐", T_AREA, 3, "music"),
        Tab("舞蹈", T_AREA, 129, "dance"),
        Tab("知识", T_AREA, 36, "knowledge"),
        Tab("科技", T_AREA, 188, "tech"),
        Tab("生活", T_AREA, 160, "life"),
        Tab("美食", T_AREA, 211, "food"),
        Tab("动物圈", T_AREA, 217, "animal"),
        Tab("鬼畜", T_AREA, 119, "kichiku"),
        Tab("时尚", T_AREA, 155, "fashion"),
        Tab("娱乐", T_AREA, 5, "ent"),
        Tab("影视", T_AREA, 181, "cine"),
        Tab("资讯", T_AREA, 202, "info")
    )

    /** 固定分区（推荐~音乐），只有音乐之后的标签可以增减和排序 */
    private val fixedKeys = listOf("rcmd", "popular", "douga", "game", "bangumi", "music")

    private var tabs: List<Tab> = buildHomeTabs()

    private fun buildHomeTabs(): List<Tab> {
        val byKey = allTabs.associateBy { it.key }
        val editableDefault = allTabs.filter { it.key !in fixedKeys }
        val raw = Prefs.homeTabs
        val editable = ArrayList<Tab>()
        if (raw.isNotEmpty()) {
            if (raw.trim() != "-") {
                for (k in raw.split(",").map { it.trim() }) {
                    val t = byKey[k] ?: continue
                    if (t.key in fixedKeys || editable.any { it.key == k }) continue
                    editable.add(t)
                }
            }
        } else {
            editable.addAll(editableDefault)
        }
        val out = ArrayList<Tab>()
        for (k in fixedKeys) byKey[k]?.let { out.add(it) }
        out.addAll(editable)
        return out
    }

    private lateinit var root: FrameLayout
    private lateinit var rv: RecyclerView
    private lateinit var playerMain: androidx.media3.ui.PlayerView
    private lateinit var tvHint: TextView
    private lateinit var adapter: FeedAdapter
    private lateinit var snap: PagerSnapHelper
    private lateinit var player: ExoPlayer
    private lateinit var lm: LinearLayoutManager
    private lateinit var panel: LinearLayout

    // 首页列表覆盖层
    private lateinit var listPanel: View
    private lateinit var plList: RecyclerView
    private lateinit var listRetainer: FocusRetainer
    private lateinit var plTabs: RecyclerView
    private lateinit var plStatus: TextView
    private lateinit var plAccountAvatar: ImageView
    private lateinit var plAccountCoin: TextView
    private lateinit var plAccountName: TextView
    private lateinit var plAccountLevel: TextView
    private lateinit var plAccountVip: TextView
    private lateinit var listAdapter: ListAdapter
    private lateinit var tabAdapter: TabAdapter
    private var stripExpanded = false
    private var stripHeld = false
    private var listVisible = false
    private var curTab = 0
    private var freshIdx = 1
    private var popPn = 1
    private var areaPn = 1

    private val items = ArrayList<VideoItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val playCache = LinkedHashMap<String, CachedPlay>()
    private val preloading = HashSet<String>()
    private val folderIds = HashMap<String, Long>()
    private var favFolderIdCache = 0L
    private var lastLaterSync = 0L
    private var feedTouched = false
    private var lastListPos = 0
    private var lastReportBvid = ""
    private var lastHbAt = 0L
    private var pressedKind = -1
    private var btnLongFired = false
    private var stripCycle = -1
    /** 每个视频记住用户选的横条模式（0 合集 / 1 推荐 / 2 投稿），回来时不再重置 */
    private val stripModeByBvid = HashMap<String, Int>()
    /** 横条排序：0 默认 / 1 最新发布 / 2 最多播放 */
    private var stripSort = 0
    private var stripRaw: List<VideoItem> = emptyList()
    /** 相关推荐结果缓存，避免每次切回视频都重新请求/重新加载 */
    private val relateCache = HashMap<String, List<VideoItem>>()
    private var seasonEpisodes: List<VideoItem> = emptyList()
    private var seasonTitle = ""
    private var seekHoldDir = 0
    private var seekHoldStarted = false
    private var seekHoldTargetMs = 0L
    private var seekHoldLastSeekAt = 0L
    private val seekHoldRunnable = object : Runnable {
        override fun run() {
            if (seekHoldDir == 0) return
            seekHoldStarted = true
            val dur = player.duration
            if (dur > 0) {
                seekHoldTargetMs = (seekHoldTargetMs + seekHoldDir * 1500L).coerceIn(0L, dur)
                // 进度条与时间平滑更新
                val h = activeHolder()
                if (h != null) {
                    val p = ((seekHoldTargetMs * 1000) / dur).toInt().coerceIn(0, 1000)
                    h.seekBar.progress = p
                    h.progressAlways.progress = p
                    h.tvTime.text = formatDuration(seekHoldTargetMs / 1000) + " / " + formatDuration(dur / 1000)
                }
                // 实际 seek 做节流（约 3 次/秒），避免快进过快触发播放器错误
                val now = android.os.SystemClock.uptimeMillis()
                if (now - seekHoldLastSeekAt >= 320L) {
                    seekHoldLastSeekAt = now
                    try {
                        player.seekTo(seekHoldTargetMs)
                    } catch (_: Exception) {
                    }
                }
            }
            handler.postDelayed(this, 100)
        }
    }
    private val shakeAnims = ArrayList<android.animation.Animator>()
    private val shakeViews = ArrayList<View>()
    private var playingBvid = ""
    private val upCache = HashMap<Long, List<VideoItem>>()

    private var loadingMore = false
    private var noMore = false
    private var currentPos = 0
    private var attachedPos = -1
    private var playJob: Job? = null
    private var dmJob: Job? = null
    private var detailJob: Job? = null
    private var stateJob: Job? = null
    private var upJob: Job? = null
    private var relateJob: Job? = null
    private var subJob: Job? = null
    private var dmCid = -1L
    private var curDurMs = 0L
    private var curCid = 0L
    private var usingDurl = false
    private var errorStep = 0
    private var wasPlaying = false
    private var fromList = false
    private var overlayVisible = false
    private var panelVisible = false
    private var panelPage = 0
    private var okLongFired = false
    private var okDownWhenOverlay = false

    // 触控手势/长按倍速状态
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var touchSeeking = false
    private var touchSeekStartMs = 0L
    private var touchSeekTargetMs = 0L
    private var touchBoosting = false
    private var userDraggingSeek = false
    private var remoteBoosting = false
    private var tapKey = -1
    private var tapTime = 0L
    private var boostArmedKey = -1
    private var boostArmedAt = 0L

    private val touchGesture by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                handleScreenTap(e)
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!panelVisible && !listVisible) togglePlay()
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                if (!panelVisible && !listVisible) startBoostByTouch()
            }
        })
    }
    private var wasLoggedIn = false
    private var speed = 1f
    private var readyPos = -1
    private var lastSavedPos = -1L
    private var playError = false
    private var attachedScale = 100

    private var subs: List<Triple<Float, Float, String>> = emptyList()
    private var sponsorSegs: List<SponsorSeg> = emptyList()
    private var pendingJumpPos = -1
    private val jumpRunnable = Runnable {
        val pos = pendingJumpPos
        pendingJumpPos = -1
        if (listVisible && pos in items.indices) jumpTo(pos)
    }
    private var sponsorBvid = ""
    private val sponsorSkipped = HashSet<Int>()

    // 设置快照
    private var snapQn = -1
    private var snapLine = -1
    private var snapCodec = -1
    private var snapCdn = -1
    private var snapArea = -1
    private var snapColor = false
    private var snapSize = -1
    private var snapFill = false
    private var snapDanmaku = false
    private var snapOpacity = -1
    private var snapBlock = ""
    private var snapProgress = false
    private var snapSubtitle = false
    private var snapViewers = false
    private var snapSponsor = false

    private val pink = Color.parseColor("#FB7299")
    private val tabDim = Color.parseColor("#B1AAA3")

    private val ticker = object : Runnable {
        override fun run() {
            val h = activeHolder()
            val dur = player.duration
            if (h != null) {
                if (dur > 0 && !userDraggingSeek && !touchSeeking) {
                    val p = ((player.currentPosition * 1000) / dur).toInt().coerceIn(0, 1000)
                    h.seekBar.progress = p
                    h.progressAlways.progress = p
                    val buf = ((player.bufferedPosition.coerceIn(0, dur) * 1000) / dur).toInt().coerceIn(0, 1000)
                    h.seekBar.secondaryProgress = buf
                    h.tvTime.text = formatDuration(player.currentPosition / 1000) + " / " + formatDuration(dur / 1000)
                }
                h.btnPlayIcon.text = if (player.isPlaying) "❚❚" else "▶"
                h.danmaku.playing = player.isPlaying
                updateSubtitle(h)
            }
            saveProgressTick()
            reportHeartbeat(false)
            maybeSkipSponsor()
            handler.postDelayed(this, 500)
        }
    }

    private val showBufferingTask = Runnable {
        val hh = activeHolder() ?: return@Runnable
        if (player.playbackState == Player.STATE_BUFFERING) {
            hh.tvLoadingBox.visibility = View.VISIBLE
            hh.tvLoading.text = "缓冲中…"
        }
    }
    private val hintTask = Runnable { tvHint.visibility = View.GONE }
    private val btnLongRunnable = Runnable {
        btnLongFired = true
        when (pressedKind) {
            FeedAdapter.A_LIKE -> tripleAll()
            FeedAdapter.A_COIN -> quickCoin()
            FeedAdapter.A_FAV -> showFavFolderChooser()
        }
    }
    private val startPlayRunnable = Runnable {
        val h = activeHolder()
        val it = items.getOrNull(currentPos)
        if (h != null && it != null && !isFinishing && !(it.kind == 1 && it.seasonId > 0L)) playItem(h, it)
    }
    private val hideOverlayTask = Runnable {
        if (!overlayVisible || panelVisible || listVisible) return@Runnable
        val f = currentFocus
        val h = activeHolder()
        val inStrip = f != null && h != null && isInside(h.stripBox, f)
        if (inStrip || seekHoldDir != 0) {
            // 正在浏览视频横条或拖动进度条：稍后再隐藏
            scheduleHideOverlay()
            return@Runnable
        }
        hideOverlay()
    }
    private val longPressTask = Runnable {
        okLongFired = true
        tripleAll()
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = Prefs.appScale
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_feed)
        if (isPhoneDevice()) immersiveFullscreen() else fitSystemBars()

        root = findViewById(R.id.root)
        rv = findViewById(R.id.rv)
        playerMain = findViewById(R.id.playerMain)
        tvHint = findViewById(R.id.tvHint)
        tvHint.outline(3.5f)
        wasLoggedIn = Api.isLogin()

        player = PlayerSources.newPlayer(this)
        playerMain.setUseController(false)
        playerMain.player = player
        playerMain.resizeMode =
            if (Prefs.fillScreen) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                val h = activeHolder() ?: return
                when (state) {
                    Player.STATE_READY -> {
                        handler.removeCallbacks(showBufferingTask)
                        h.tvLoadingBox.visibility = View.GONE
                        h.poster.visibility = View.GONE
                        h.loadingInfo.visibility = View.GONE
                        if (overlayVisible && player.isPlaying) {
                            handler.removeCallbacks(hideOverlayTask)
                            handler.postDelayed(hideOverlayTask, 600)
                        }
                        if (readyPos != attachedPos) {
                            readyPos = attachedPos
                            val it = items.getOrNull(currentPos)
                            if (it != null) onPageReady(h, it)
                        }
                    }
                    Player.STATE_BUFFERING -> {
                        // 延迟一点再显示「缓冲中」，避免瞬时缓冲导致加载中/播放来回闪
                        handler.removeCallbacks(showBufferingTask)
                        handler.postDelayed(showBufferingTask, 450)
                    }
                    Player.STATE_ENDED -> handleEnded()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    if (overlayVisible && !panelVisible && !listVisible) {
                        handler.removeCallbacks(hideOverlayTask)
                        handler.postDelayed(hideOverlayTask, 600)
                    }
                } else if (player.playbackState == Player.STATE_READY && attachedPos >= 0 && !listVisible) {
                    showOverlay(false)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                com.mmo306.mybbtv.AppLog.e("Feed", "onPlayerError usingDurl=" + usingDurl + " step=" + errorStep + " code=" + error.errorCode + " name=" + error.errorCodeName + " msg=" + error.message, error)
                val h = activeHolder()
                val it = items.getOrNull(currentPos)
                if (h == null || it == null) {
                    showPlayerError(error)
                    return
                }
                if (!usingDurl) {
                    // DASH 失败：回退 durl（兼容老电视）
                    errorStep = 1
                    playItem(h, it, forceDurl = true)
                } else if (errorStep < 2) {
                    // durl 也失败：先切备用线路再试
                    errorStep = 2
                    playItem(h, it, forceDurl = true, backup = true)
                } else if (errorStep < 3) {
                    // 还失败：降一档清晰度再试
                    errorStep = 3
                    val lower = when {
                        Prefs.qn > 64 || Prefs.qn == 127 -> 64
                        Prefs.qn > 32 -> 32
                        else -> 16
                    }
                    playItem(h, it, forceDurl = true, backup = true, qn = lower)
                } else {
                    showPlayerError(error)
                }
            }
        })

        adapter = FeedAdapter(items, object : FeedAdapter.Listener {
            override fun onAction(kind: Int, pos: Int) {
                handleAction(kind, pos)
            }

            override fun onSeek(deltaMs: Long) {
                seekBy(deltaMs)
            }

            override fun onSeekTo(progress: Int) {
                val dur = player.duration
                if (dur > 0) player.seekTo(dur * progress / 1000)
            }

            override fun onSeekStart() {
                userDraggingSeek = true
            }

            override fun onSeekEnd() {
                userDraggingSeek = false
            }

            override fun onTogglePlay() {
                togglePlay()
            }
        })

        lm = LinearLayoutManager(this)
        rv.clipChildren = false
        rv.clipToPadding = false
        rv.layoutManager = lm
        rv.adapter = adapter
        rv.itemAnimator = null
        rv.setHasFixedSize(true)
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        snap = PagerSnapHelper()
        snap.attachToRecyclerView(rv)
        window.decorView.viewTreeObserver.addOnGlobalFocusChangeListener { _, _ ->
            updateStripExpand()
            if (overlayVisible) scheduleHideOverlay()
        }
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    val pos = snapPosition()
                    if (pos >= 0) {
                        if (pos != attachedPos) onPageSettled(pos)
                        maybeLoadMore(pos)
                    }
                }
            }
        })

        buildListPanel()
        buildPanel()

        // 启动预热：并行拿 buvid 与 wbi key，缩短首次进入推荐流的时间
        scope.launch { try { Api.warmUp() } catch (_: Exception) {} }

        handler.postDelayed({
            if (!isFinishing && Prefs.checkUpdate) {
                scope.launch { Updater.check(this@FeedActivity, true) }
            }
        }, 2500)

        val src = intent.getStringExtra(EXTRA_SOURCE)
        if (!src.isNullOrEmpty()) {
            fromList = true
            listPanel.visibility = View.GONE
            listVisible = false
            val single = try {
                Gson().fromJson(intent.getStringExtra(EXTRA_ITEM), VideoItem::class.java)
            } catch (_: Exception) {
                null
            }
            if (single != null) {
                items.add(single)
                adapter.notifyDataSetChanged()
                listAdapter.notifyDataSetChanged()
                rv.post {
                    rv.scrollToPosition(0)
                    rv.post { onPageSettled(0) }
                }
                scope.launch {
                    try {
                        val full = withContext(Dispatchers.IO) { loadSourceList(src) }
                        if (full.isNotEmpty() && !isFinishing) {
                            val curB = single.bvid
                            val reordered = ArrayList<VideoItem>()
                            reordered.add(single)
                            for (v in full) {
                                if (v.bvid.isNotEmpty() && v.bvid != curB) reordered.add(v)
                            }
                            items.clear()
                            items.addAll(reordered)
                            adapter.notifyDataSetChanged()
                            listAdapter.notifyDataSetChanged()
                            val h = activeHolder()
                            if (h != null) {
                                if (player.playbackState == Player.STATE_READY) {
                                    h.poster.visibility = View.GONE
                                    h.loadingInfo.visibility = View.GONE
                                    h.tvLoadingBox.visibility = View.GONE
                                }
                                syncActionState(items[0])
                                refreshActive(items[0].bvid)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
            return
        }
        val dbgBvid = intent.getStringExtra("bvid")
        if (!dbgBvid.isNullOrEmpty()) {
            fromList = true
            listPanel.visibility = View.GONE
            listVisible = false
            items.add(VideoItem(bvid = dbgBvid, title = "调试播放", cid = intent.getLongExtra("cid", 0L)))
            adapter.notifyDataSetChanged()
            listAdapter.notifyDataSetChanged()
            rv.post {
                rv.scrollToPosition(0)
                rv.post { onPageSettled(0) }
            }
            return
        }
        val extra = intent.getStringExtra(EXTRA_ITEMS)
        if (extra != null) {
            fromList = true
            try {
                val type = object : TypeToken<List<VideoItem>>() {}.type
                val list: List<VideoItem> = Gson().fromJson(extra, type) ?: emptyList()
                items.addAll(list)
            } catch (_: Exception) {
            }
            listAdapter.notifyDataSetChanged()
            listPanel.visibility = View.GONE
            listVisible = false
            if (items.isEmpty()) {
                showHint("没有可播放的视频")
            } else {
                val idx = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, items.size - 1)
                adapter.notifyDataSetChanged()
                rv.post {
                    rv.scrollToPosition(idx)
                    rv.post { onPageSettled(idx) }
                }
            }
        } else {
            fromList = false
            listVisible = true
            listPanel.visibility = View.VISIBLE
            selectTab(0)
            scheduleAutoFull()
        }
    }

    // ---------------- 首页列表覆盖层 ----------------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildListPanel() {
        listPanel = layoutInflater.inflate(R.layout.panel_list, root, false)
        listPanel.visibility = View.GONE
        root.addView(listPanel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        plList = listPanel.findViewById(R.id.plList)
        plTabs = listPanel.findViewById(R.id.plTabs)
        plStatus = listPanel.findViewById(R.id.plStatus)
        plAccountAvatar = listPanel.findViewById(R.id.plAccountAvatar)
        plAccountCoin = listPanel.findViewById(R.id.plAccountCoin)
        plAccountName = listPanel.findViewById(R.id.plAccountName)
        plAccountLevel = listPanel.findViewById(R.id.plAccountLevel)
        plAccountVip = listPanel.findViewById(R.id.plAccountVip)

        listAdapter = ListAdapter(items, false, { pos -> onListFocus(pos) }, { pos -> onListClick(pos) })
        plList.clipChildren = false
        plList.clipToPadding = false
        plList.layoutManager = LinearLayoutManager(this)
        plList.adapter = listAdapter
        plList.itemAnimator = null
        plList.overScrollMode = View.OVER_SCROLL_NEVER
        listRetainer = FocusRetainer(plList)
        plList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!recyclerView.canScrollVertically(1)) loadMore()
            }
        })

        plTabs.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        plTabs.itemAnimator = null
        tabAdapter = TabAdapter()
        plTabs.adapter = tabAdapter

        listPanel.findViewById<TextView>(R.id.plSearch).setOnClickListener {
            startActivity(Intent(this, SearchActivity::class.java))
        }
        listPanel.findViewById<TextView>(R.id.plLibrary).setOnClickListener {
            startActivity(Intent(this, LibraryActivity::class.java))
        }
        listPanel.findViewById<View>(R.id.plAccount).setOnClickListener {
            startActivity(Intent(this, MineActivity::class.java))
        }
        updateAccountPill()
    }

    private inner class TabAdapter : RecyclerView.Adapter<TabAdapter.VH>() {
        var selected = 0

        inner class VH(val box: LinearLayout, val tv: TextView, val underline: View) : RecyclerView.ViewHolder(box)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val box = LinearLayout(this@FeedActivity)
            box.orientation = LinearLayout.VERTICAL
            box.gravity = Gravity.CENTER_HORIZONTAL
            box.isFocusable = true
            box.isFocusableInTouchMode = true
            box.setBackgroundResource(R.drawable.bg_tab_focus)
            box.setPadding(dp(12), dp(6), dp(12), dp(4))
            val tv = TextView(this@FeedActivity)
            tv.textSize = 18f
            tv.outline(3.5f)
            box.addView(tv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            val underline = View(this@FeedActivity)
            underline.setBackgroundColor(pink)
            box.addView(underline, LinearLayout.LayoutParams(dp(22), dp(3)))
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
            vh.box.isSelected = sel
            // 用状态选择器着色，避免聚焦高亮被选中/刷新覆盖
            vh.tv.isSelected = sel || focused
            vh.tv.setTextColor(androidx.core.content.ContextCompat.getColorStateList(this@FeedActivity, R.color.tab_text))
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
        if (!fromList && index in tabs.indices) selectTab(index)
    }

    private suspend fun loadSourceList(source: String): List<VideoItem> {
        val cached = com.mmo306.mybbtv.LocalCache.load(source)
        if (cached.isNotEmpty()) return cached
        return when {
            source == "history" -> {
                val out = ArrayList<VideoItem>()
                var max = 0L
                var viewAt = 0L
                var pages = 0
                while (pages < 200) {
                    val res = Api.history(max, viewAt)
                    if (res.items.isEmpty()) break
                    out.addAll(res.items)
                    pages++
                    if (!res.hasMore) break
                    max = res.nextMax
                    viewAt = res.nextViewAt
                }
                out
            }
            source == "later" -> {
                val out = ArrayList<VideoItem>()
                for (p in 1..100) {
                    val list = Api.laterList(p)
                    if (list.isEmpty()) break
                    out.addAll(list)
                    if (list.size < 20) break
                }
                out
            }
            source.startsWith("fav_") -> {
                val fid = source.removePrefix("fav_").toLongOrNull() ?: 0L
                val out = ArrayList<VideoItem>()
                if (fid > 0L) {
                    for (p in 1..100) {
                        val list = Api.favList(fid, p)
                        if (list.isEmpty()) break
                        out.addAll(list)
                        if (list.size < 20) break
                    }
                }
                out
            }
            else -> emptyList()
        }
    }

    private fun selectTab(index: Int) {
        curTab = index
        feedTouched = false
        lastListPos = 0
        pendingJumpPos = -1
        handler.removeCallbacks(jumpRunnable)
        tabAdapter.select(index)
        freshIdx = 1
        popPn = 1
        areaPn = 1
        loadingMore = false
        noMore = false
        listRetainer.reset(0)
        items.clear()
        adapter.notifyDataSetChanged()
        listAdapter.notifyDataSetChanged()
        playCache.clear()
        val tab = tabs[index]
        val cacheName = "feed_" + index
        val cached = com.mmo306.mybbtv.LocalCache.load(cacheName)
        if (cached.isNotEmpty()) {
            plStatus.text = ""
            addItems(cached)
            if (listVisible && !feedTouched) focusListItem(0)
            if (!feedTouched) {
                rv.post {
                    if (feedTouched) return@post
                    rv.scrollToPosition(0)
                    rv.post { if (!feedTouched && currentPos == 0 && attachedPos == -1) onPageSettled(0) }
                }
            }
        } else {
            plStatus.text = "加载中…"
        }
        scope.launch {
            try {
                val list = loadTabFirst(tab)
                if (list.isEmpty()) {
                    if (items.isEmpty()) plStatus.text = "暂无内容"
                    return@launch
                }
                plStatus.text = ""
                if (items.isEmpty()) {
                    addItems(list)
                    if (listVisible && !feedTouched) focusListItem(0)
                    if (listVisible) scheduleAutoFull()
                    if (!feedTouched) {
                        rv.post {
                            if (feedTouched) return@post
                            rv.scrollToPosition(0)
                            rv.post { if (!feedTouched && attachedPos == -1) onPageSettled(0) }
                        }
                    }
                } else {
                    // 已有缓存：增量把新内容插到最上方，保留缓存内容与当前播放
                    val have = items.map { it.bvid }.toHashSet()
                    val newOnes = list.filter { it.bvid !in have }
                    if (newOnes.isNotEmpty()) {
                        items.addAll(0, newOnes)
                        adapter.notifyItemRangeInserted(0, newOnes.size)
                        listAdapter.notifyItemRangeInserted(0, newOnes.size)
                        if (attachedPos >= 0) attachedPos += newOnes.size
                        currentPos += newOnes.size
                        lastListPos += newOnes.size
                        if (pendingJumpPos >= 0) pendingJumpPos += newOnes.size
                    }
                }
                com.mmo306.mybbtv.LocalCache.save(cacheName, items.take(80))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (items.isEmpty()) plStatus.text = "加载失败：${e.message ?: "网络异常"}"
            }
        }
    }

    private suspend fun loadTabFirst(tab: Tab): List<VideoItem> {
        return when (tab.type) {
            T_RCMD -> Api.feedRcmd(freshIdx++, Prefs.pageSize, Prefs.feedSource)
            T_POPULAR -> Api.popular(popPn++, 20)
            T_BANGUMI -> Api.pgcRank(tab.arg.coerceAtLeast(1))
            else -> Api.ranking(tab.arg)
        }
    }

    private fun addItems(list: List<VideoItem>) {
        val start = items.size
        items.addAll(list)
        adapter.notifyItemRangeInserted(start, list.size)
        listAdapter.notifyItemRangeInserted(start, list.size)
    }

    private fun loadMore(onDone: (() -> Unit)? = null) {
        if (fromList || loadingMore || noMore) {
            onDone?.invoke()
            return
        }
        val tab = tabs[curTab]
        loadingMore = true
        scope.launch {
            try {
                val list = when (tab.type) {
                    T_RCMD -> Api.feedRcmd(freshIdx++, Prefs.pageSize, Prefs.feedSource)
                    T_POPULAR -> Api.popular(popPn++, 20)
                    T_BANGUMI -> emptyList()
                    else -> Api.newlist(tab.arg, areaPn++)
                }
                if (list.isEmpty()) {
                    noMore = true
                } else {
                    addItems(list)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                noMore = true
            } finally {
                loadingMore = false
                onDone?.invoke()
            }
        }
    }

    /** 直接切换视频（无翻页动画） */
    private fun jumpTo(pos: Int) {
        if (pos < 0 || pos >= items.size) return
        try {
            rv.scrollToPosition(pos)
            rv.post { if (!isFinishing) onPageSettled(pos) }
        } catch (_: Exception) {
        }
    }

    private fun focusSelectedTab() {
        plTabs.post {
            plTabs.scrollToPosition(tabAdapter.selected)
            plTabs.postDelayed({
                plTabs.findViewHolderForAdapterPosition(tabAdapter.selected)?.itemView?.requestFocus()
            }, 80)
        }
    }

    private fun focusListItem(pos: Int) {
        if (pos < 0 || pos >= items.size) return
        plList.post {
            plList.scrollToPosition(pos)
            focusListItemRetry(pos, 10)
        }
    }

    private fun focusListItemRetry(pos: Int, tries: Int) {
        if (!listVisible) return
        val vh = plList.findViewHolderForAdapterPosition(pos)
        if (vh != null) {
            if (plList.findFocus() !== vh.itemView) vh.itemView.requestFocus()
            return
        }
        if (tries > 0) plList.postDelayed({ focusListItemRetry(pos, tries - 1) }, 40)
    }

    private fun onListFocus(pos: Int) {
        if (pos < 0 || pos >= items.size) return
        lastListPos = pos
        if (pos >= items.size - 3) loadMore()
        if (pos == currentPos) return
        // 连续按上下键时防抖，避免频繁切换造成卡顿
        pendingJumpPos = pos
        handler.removeCallbacks(jumpRunnable)
        handler.postDelayed(jumpRunnable, 120)
    }

    private fun onListClick(pos: Int) {
        handler.removeCallbacks(jumpRunnable)
        pendingJumpPos = -1
        val item = items.getOrNull(pos)
        if (item != null && item.kind == 1 && item.seasonId > 0L) {
            openBangumi(item)
            return
        }
        if (pos in items.indices && pos != currentPos) jumpTo(pos)
        hideList()
    }

    /** 打开番剧/影视：拉取整季剧集后进入全屏播放（有观看进度则续第几集） */
    private fun openBangumi(item: VideoItem) {
        val sid = item.seasonId
        if (sid <= 0L) return
        showHint("正在打开 " + item.title)
        scope.launch {
            try {
                val eps = withContext(Dispatchers.IO) { Api.pgcEpisodes(sid) }
                if (eps.isEmpty()) {
                    showHint("没有可播放的剧集")
                    return@launch
                }
                var start = 0
                var best = 0L
                eps.forEachIndexed { i, e ->
                    val p = if (e.bvid.isNotEmpty()) Prefs.progressOf(e.bvid) else 0L
                    if (p > best) {
                        best = p
                        start = i
                    }
                }
                hideList()
                val i = Intent(this@FeedActivity, FeedActivity::class.java)
                i.putExtra(EXTRA_ITEMS, Gson().toJson(eps.take(400)))
                i.putExtra(EXTRA_INDEX, start.coerceIn(0, eps.size - 1))
                i.putExtra(EXTRA_TITLE, item.title)
                startActivity(i)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showHint("番剧加载失败：" + (e.message ?: "网络异常"))
            }
        }
    }

    private fun hideList() {
        handler.removeCallbacks(jumpRunnable)
        handler.removeCallbacks(autoFullTask)
        pendingJumpPos = -1
        listVisible = false
        listPanel.visibility = View.GONE
        overlayVisible = false
        handler.removeCallbacks(hideOverlayTask)
        if (panelVisible) closePanel(false)
        currentFocus?.clearFocus()
        val h = activeHolder()
        if (h != null) h.overlay.visibility = View.GONE
    }

    private fun showList() {
        if (items.isEmpty()) return
        if (panelVisible) closePanel(false)
        if (overlayVisible) hideOverlay()
        listVisible = true
        listPanel.visibility = View.VISIBLE
        // 以当前真正停住的页面为准（快速切视频后立即返回时 currentPos 可能还没更新）
        val pos = snapPosition().let { if (it >= 0) it else currentPos }.coerceIn(0, items.size - 1)
        currentPos = pos
        lastListPos = pos
        // 重置焦点保护，避免它按旧位置（上一个视频）抢焦点
        listRetainer.reset(pos, 400)
        listAdapter.notifyDataSetChanged()
        tabAdapter.notifyDataSetChanged()
        focusListItem(pos)
        scheduleAutoFull()
    }

    // ---------------- 首页无操作自动进入全屏 ----------------

    private val autoFullTask = Runnable {
        if (!listVisible || fromList || Prefs.autoFullscreenSec <= 0) return@Runnable
        val f = plList.findFocus() ?: return@Runnable
        val pos = plList.getChildAdapterPosition(f)
        if (pos < 0) return@Runnable
        onListClick(pos)
    }

    private fun scheduleAutoFull() {
        handler.removeCallbacks(autoFullTask)
        val sec = Prefs.autoFullscreenSec
        if (!listVisible || fromList || sec <= 0) return
        handler.postDelayed(autoFullTask, sec * 1000L)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        if (listVisible) scheduleAutoFull()
    }

    // ---------------- 页面切换 ----------------

    private fun handleEnded() {
        reportHeartbeat(force = true, finished = true)
        val bvid = playingBvid.ifEmpty { items.getOrNull(currentPos)?.bvid ?: "" }
        if (bvid.isNotEmpty()) Prefs.clearProgress(bvid)
        when (Prefs.playMode) {
            0 -> {
                if (Prefs.autoNext) goNext() else {
                    showOverlay(false)
                    showHint("播放结束")
                }
            }
            1 -> {
                player.seekTo(0)
                player.play()
            }
            2 -> {
                if (currentPos + 1 < items.size) goNext()
                else if (items.isNotEmpty()) jumpTo(0)
            }
            3 -> {
                showOverlay(false)
                showHint("播放结束")
            }
            else -> finish()
        }
    }

    private fun snapPosition(): Int {
        val v = snap.findSnapView(lm) ?: return -1
        return rv.getChildAdapterPosition(v)
    }

    private fun activeHolder(): FeedAdapter.VH? {
        if (attachedPos < 0) return null
        return rv.findViewHolderForAdapterPosition(attachedPos) as? FeedAdapter.VH
    }

    private fun onPageSettled(pos: Int, attempt: Int = 0) {
        val item = items.getOrNull(pos) ?: return
        val holder = rv.findViewHolderForAdapterPosition(pos) as? FeedAdapter.VH
        if (holder == null) {
            if (attempt < 20) {
                rv.postDelayed({ if (attachedPos != pos) onPageSettled(pos, attempt + 1) }, 150)
            }
            return
        }
        if (attachedPos == pos && player.mediaItemCount > 0) {
            currentPos = pos
            return
        }
        if (attachedPos >= 0 && attachedPos != pos) {
            reportHeartbeat(force = true)
            // 保存旧视频进度（以播放器实际在播的 bvid 为准，避免快速切换时存错视频）
            val oldBvid = playingBvid.ifEmpty { items.getOrNull(attachedPos)?.bvid ?: "" }
            if (oldBvid.isNotEmpty() && player.currentPosition > 0) {
                Prefs.saveProgress(oldBvid, player.currentPosition)
            }
            (rv.findViewHolderForAdapterPosition(attachedPos) as? FeedAdapter.VH)?.let {
                it.danmaku.clear()
                it.overlay.visibility = View.GONE
            }
            player.pause()
        }
        overlayVisible = false
        readyPos = -1
        lastSavedPos = -1L
        lastHbAt = 0L
        sponsorSegs = emptyList()
        sponsorBvid = ""
        sponsorSkipped.clear()
        playError = false
        errorStep = 0
        seasonEpisodes = emptyList()
        seasonTitle = ""
        stripCycle = -1
        if (panelVisible) closePanel(false)
        handler.removeCallbacks(hideOverlayTask)
        attachedPos = pos
        currentPos = pos
        val cfNow = currentFocus
        if (cfNow == null || !isDescendant(plList, cfNow)) lastListPos = pos
        applyViewConfig(holder)
        holder.danmaku.positionProvider = { player.currentPosition }
        stripHeld = false
        resetStripState(holder)
        if (item.kind == 2 && item.seasonId > 0L) {
            val eps = items.filter { it.kind == 2 && it.seasonId == item.seasonId }
            if (eps.size > 1) {
                seasonEpisodes = eps
                seasonTitle = item.subtitle.ifEmpty { "番剧" }
                stripCycle = 0
            } else {
                seasonEpisodes = emptyList()
                seasonTitle = ""
            }
        }
        updateStripTag(holder)
        if (item.kind == 1 && item.seasonId > 0L) {
            // 番剧季条目：先展示封面，按 OK 再拉取剧集播放
            playJob?.cancel()
            handler.removeCallbacks(startPlayRunnable)
            try {
                player.stop()
            } catch (_: Exception) {
            }
            overlayVisible = false
            playingBvid = ""
            usingDurl = true
            curCid = 0L
            curDurMs = 0L
            holder.poster.visibility = View.VISIBLE
            holder.poster.load(coverUrl(item.cover, "@640w_360h_1c")) { crossfade(false) }
            holder.tvLoadingBox.visibility = View.GONE
            holder.overlay.visibility = View.GONE
            holder.danmaku.clear()
            holder.seekBar.progress = 0
            holder.progressAlways.progress = 0
            syncAdapterState()
            adapter.bindInfo(holder, item)
            holder.loadingInfo.visibility = View.VISIBLE
            maybeLoadMore(pos)
            return
        }
        prepareStripPlaceholder(holder, item)
        holder.poster.visibility = View.VISIBLE
        holder.seekBar.progress = 0
        holder.progressAlways.progress = 0
        syncAdapterState()
        adapter.bindInfo(holder, item)
        showCachedStrip(holder, item)
        // 快速连续切换时防抖，避免频繁重建解码器造成卡死
        handler.removeCallbacks(startPlayRunnable)
        handler.postDelayed(startPlayRunnable, 160)
        maybeLoadMore(pos)
    }

    /** 切回看过的视频时直接用缓存把横条显示出来，不重新请求也不闪空 */
    private fun showCachedStrip(holder: FeedAdapter.VH, item: VideoItem) {
        when (currentStripMode(item)) {
            0 -> if (seasonEpisodes.isNotEmpty()) showSeasonStrip(holder, item.bvid)
            1 -> relateCache[item.bvid]?.takeIf { it.isNotEmpty() }?.let {
                setStrip(holder, item.bvid, it, isUp = false)
            }
            else -> upCache[item.ownerMid]?.takeIf { it.isNotEmpty() }?.let {
                setStrip(holder, item.bvid, it, isUp = true)
            }
        }
    }

    private fun currentSeasonItem(): VideoItem? {
        val it = items.getOrNull(currentPos) ?: return null
        return if (it.kind == 1 && it.seasonId > 0L) it else null
    }

    private fun updateAccountPill() {
        try {
            if (Api.isLogin() && Api.loginFace().isNotBlank()) {
                plAccountAvatar.load(coverUrl(Api.loginFace(), "@80w_80h_1c")) {
                    crossfade(false)
                    transformations(coil.transform.RoundedCornersTransformation(12f * resources.displayMetrics.density))
                }
            } else {
                plAccountAvatar.setImageDrawable(null)
            }
            val logged = Api.isLogin()
            val lv = if (logged) Api.loginLevelInt().coerceIn(0, 6) else 0
            plAccountLevel.text = "LV$lv"
            plAccountLevel.setTextColor(levelColor(lv))
            val vipLabel = if (logged && Api.loginVipStatus() == 1) Api.loginVipLabel() else ""
            val vipText = when {
                vipLabel.isNotEmpty() -> vipLabel
                logged && Api.loginVipStatus() == 1 && Api.loginVipType() == 2 -> "年度大会员"
                logged && Api.loginVipStatus() == 1 && Api.loginVipType() == 1 -> "大会员"
                else -> ""
            }
            if (vipText.isNotEmpty()) {
                plAccountVip.text = "大会员"
                plAccountVip.setTextColor(Color.parseColor("#FFF25D8C"))
            } else {
                plAccountVip.text = "大会员"
                plAccountVip.setTextColor(Color.parseColor("#FF6B6560"))
            }
            plAccountName.text = if (logged && Api.loginName().isNotBlank()) Api.loginName() else "账号"
            plAccountCoin.visibility = if (logged) View.VISIBLE else View.GONE
            plAccountCoin.text = "硬币 " + Api.loginCoins()
        } catch (_: Exception) {
        }
    }

    /** B站等级原版配色 */
    private fun levelColor(level: Int): Int = when (level) {
        1 -> Color.parseColor("#FFBFBFBF")
        2 -> Color.parseColor("#FF95DDDD")
        3 -> Color.parseColor("#FF7BA7FF")
        4 -> Color.parseColor("#FFA78BFF")
        5 -> Color.parseColor("#FFFF8A5B")
        6 -> Color.parseColor("#FFFF4E4E")
        else -> Color.parseColor("#FF8E8E8E")
    }

    private fun updateStripTag(holder: FeedAdapter.VH) {
        val item = items.getOrNull(currentPos) ?: return
        val m = currentStripMode(item)
        holder.tvUpTag.text = when (m) {
            0 -> "合集"
            1 -> "推荐"
            else -> "投稿"
        }
    }

    private fun currentStripMode(item: VideoItem): Int {
        if (stripCycle != -1) return stripCycle
        stripModeByBvid[item.bvid]?.let { stripCycle = it; return it }
        val hasSeason = seasonEpisodes.size > 1 && seasonEpisodes.any { it.bvid == item.bvid }
        stripCycle = when {
            Prefs.stripMode == 1 -> 2
            hasSeason -> 0
            else -> 1
        }
        return stripCycle
    }

    /** 标题行（投稿/相关/合集 + 排序 + 标题）先显示出来，不用等列表加载完 */
    private fun prepareStripPlaceholder(holder: FeedAdapter.VH, item: VideoItem) {
        val mode = currentStripMode(item)
        holder.tvUpTag.text = when (mode) {
            0 -> "合集"
            1 -> "推荐"
            else -> "投稿"
        }
        updateSortText(holder)
        holder.tvUpTitle.text = when (mode) {
            0 -> seasonTitle.ifEmpty { "合集" }
            1 -> "相关推荐"
            else -> "Ta的作品"
        }
        holder.tvUpHint.visibility = View.VISIBLE
        holder.upHeader.visibility = View.VISIBLE
        holder.rvRelated.visibility = View.GONE
    }

    private fun loadStrip(holder: FeedAdapter.VH, item: VideoItem) {
        val m = currentStripMode(item)
        holder.tvUpTag.text = when (m) {
            0 -> "合集"
            1 -> "推荐"
            else -> "投稿"
        }
        when (m) {
            0 -> showSeasonStrip(holder, item.bvid)
            1 -> fallbackRelated(holder, item.bvid)
            else -> loadUpVideos(holder, item)
        }
    }

    private fun showSeasonStrip(holder: FeedAdapter.VH, bvid: String) {
        updateSortText(holder)
        stripRaw = seasonEpisodes
        val list = sortStrip(seasonEpisodes)
        if (list.isEmpty()) {
            fallbackRelated(holder, bvid)
            return
        }
        updateStripTag(holder)
        holder.relatedAdapter.setAll(list, bvid)
        holder.upHeader.visibility = View.VISIBLE
        applyStripState(holder)
        val idx = list.indexOfFirst { it.bvid == bvid }
        holder.tvUpTitle.text = seasonTitle + " (" + (if (idx >= 0) idx + 1 else 1) + "/" + list.size + ")"
    }

    private fun onPageReady(holder: FeedAdapter.VH, item: VideoItem) {
        val pos = currentPos
        syncActionState(item)
        loadDetail(item)
        // 首帧之后再依次做低优先级请求，避免弱网/老电视上抢占带宽导致首帧更慢
        handler.postDelayed({
            if (currentPos == pos) {
                preload(pos + 1)
                if (Prefs.danmakuOn && curCid > 0L) loadDanmaku(holder, curCid, curDurMs)
                if (curCid > 0L && Prefs.showViewers) loadViewers(item.bvid, curCid)
            }
        }, 700)
        handler.postDelayed({
            if (currentPos == pos && curCid > 0L) loadSubtitles(holder, item, curCid)
        }, 1600)
        handler.postDelayed({
            if (currentPos == pos) {
                loadStrip(holder, item)
                syncLaterState()
            }
        }, 2200)
        handler.postDelayed({
            if (currentPos == pos && Prefs.sponsorBlock && curCid > 0L) loadSponsor(item.bvid, curCid)
        }, 3600)
    }

    private fun applyViewConfig(holder: FeedAdapter.VH) {
        holder.danmaku.areaRatio = Prefs.danmakuArea / 100f
        holder.danmaku.colorful = Prefs.danmakuColor
        holder.danmaku.opacity = Prefs.danmakuOpacity / 100f
        holder.danmaku.blockWords = Prefs.danmakuBlock
        holder.danmaku.setTextSizeSp(Prefs.danmakuTextSp())
        holder.danmaku.danmakuEnabled = Prefs.danmakuOn
        playerMain.resizeMode =
            if (Prefs.fillScreen) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        holder.progressAlways.visibility = if (Prefs.alwaysProgress) View.VISIBLE else View.GONE
    }

    private fun goNext() {
        val target = currentPos + 1
        if (target < items.size) {
            jumpTo(target)
        } else if (!fromList) {
            loadMore {
                if (target < items.size) jumpTo(target)
            }
        }
    }

    private fun goPrev() {
        if (currentPos > 0) jumpTo(currentPos - 1)
    }

    private fun maybeLoadMore(pos: Int) {
        if (!fromList && pos >= items.size - 3) loadMore()
    }

    // ---------------- 播放 ----------------

    private fun saveProgressTick() {
        if (!player.isPlaying) return
        val bvid = playingBvid
        if (bvid.isEmpty()) return
        val pos = player.currentPosition
        if (abs(pos - lastSavedPos) >= 2000L) {
            lastSavedPos = pos
            Prefs.saveProgress(bvid, pos)
        }
    }

    private fun preload(pos: Int) {
        val item = items.getOrNull(pos) ?: return
        if (item.kind != 0 || item.epId > 0L) return
        val key = item.bvid
        if (key.isEmpty() || playCache.containsKey(key) || preloading.contains(key)) return
        preloading.add(key)
        scope.launch {
            try {
                var cid = item.cid
                if (cid <= 0L) {
                    val d = Api.videoDetail(key)
                    cid = d.arr("pages").objects().firstOrNull()?.long("cid") ?: 0L
                }
                if (cid > 0L) {
                    val data = Api.play(key, cid, Prefs.qn, false)
                    playCache[key] = CachedPlay(data, cid)
                    while (playCache.size > 3) playCache.remove(playCache.keys.first())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                preloading.remove(key)
            }
        }
    }

    private fun playItem(holder: FeedAdapter.VH, item: VideoItem, forceDurl: Boolean = false, backup: Boolean = false, qn: Int = Prefs.qn) {
        com.mmo306.mybbtv.AppLog.d("Feed", "playItem bvid=" + item.bvid + " cid=" + item.cid + " durl=" + forceDurl + " backup=" + backup + " qn=" + qn + " line=" + Prefs.line)
        playError = false
        playJob?.cancel()
        dmJob?.cancel()
        detailJob?.cancel()
        dmCid = -1L
        subs = emptyList()
        holder.danmaku.clear()
        holder.tvSubtitle.visibility = View.GONE
        holder.tvLoadingBox.visibility = View.VISIBLE
        holder.tvLoading.text = "加载中…"
        holder.poster.visibility = View.VISIBLE
        holder.loadingInfo.visibility = View.VISIBLE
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
                    if (item.epId > 0L) {
                        // 番剧 / 影视
                        if (cid <= 0L) {
                            cid = Api.pgcEpisodes(item.seasonId).firstOrNull { it.epId == item.epId }?.cid ?: 0L
                        }
                        if (cid <= 0L) throw IOException("没有可播放的剧集")
                        data = Api.pgcPlay(item.epId, cid, qn, forceDurl)
                    } else {
                        if (cid <= 0L) {
                            val d = Api.videoDetail(item.bvid)
                            cid = d.arr("pages").objects().firstOrNull()?.long("cid") ?: 0L
                        }
                        if (cid <= 0L) throw IOException("没有可播放的分P")
                        data = Api.play(item.bvid, cid, qn, forceDurl)
                    }
                }
                usingDurl = data.dash == null
                curDurMs = data.durationMs
                curCid = cid
                if (items.getOrNull(currentPos)?.bvid == item.bvid && item.cid != cid) {
                    items[currentPos] = item.copy(cid = cid)
                }
                val d: PlayData = data
                val source = try {
                    withContext(Dispatchers.IO) { PlayerSources.build(d, backup || Prefs.line == 1) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw IOException(e.message ?: "构建播放源失败")
                }
                if (playingBvid.isNotEmpty() && playingBvid != item.bvid && player.currentPosition > 0) {
                    Prefs.saveProgress(playingBvid, player.currentPosition)
                }
                try {
                    player.stop()
                } catch (_: Exception) {
                }
                playingBvid = item.bvid
                player.setMediaSource(source, true)
                val saved = Prefs.progressOf(item.bvid)
                if (saved > 5000L && (d.durationMs <= 0L || saved < d.durationMs - 5000L)) {
                    player.seekTo(saved)
                    showHint("已从上次进度继续 " + formatDuration(saved / 1000))
                }
                player.prepare()
                player.playWhenReady = true
                player.setPlaybackSpeed(speed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                com.mmo306.mybbtv.AppLog.e("Feed", "playItem failed bvid=" + item.bvid + " durl=" + forceDurl, e)
                if (!forceDurl) {
                    playItem(holder, item, true)
                } else {
                    holder.tvLoadingBox.visibility = View.VISIBLE
                    holder.tvLoading.text = "加载失败：${e.message ?: "网络异常"}"
                }
            }
        }
    }

    private fun showPlayerError(error: PlaybackException) {
        com.mmo306.mybbtv.AppLog.e("Feed", "onPlayerError code=" + error.errorCode + " name=" + error.errorCodeName + " msg=" + error.message, error)
        playError = true
        val h = activeHolder() ?: return
        h.tvLoadingBox.visibility = View.VISIBLE
        h.tvLoading.text = "播放失败（${error.errorCodeName}）\n按 OK 重试，或上下键切换视频"
    }

    // ---------------- 弹幕 / 字幕 / 详情 / UP 主视频 / 观看人数 / 空降 ----------------

    private fun loadDanmaku(holder: FeedAdapter.VH, cid: Long, durMs: Long) {
        holder.danmaku.clear()
        if (!Prefs.danmakuOn || cid <= 0L) return
        if (dmCid == cid) return
        dmCid = cid
        dmJob = scope.launch {
            try {
                val list = Api.danmakuAll(cid, durMs / 1000)
                if (list.isEmpty()) {
                    // 拉取失败/被限流：允许稍后再试，避免一直卡在空弹幕
                    if (dmCid == cid) dmCid = -1L
                }
                holder.danmaku.setDanmaku(list)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (dmCid == cid) dmCid = -1L
            }
        }
    }

    private fun loadSubtitles(holder: FeedAdapter.VH, item: VideoItem, cid: Long) {
        subJob?.cancel()
        subs = emptyList()
        holder.tvSubtitle.visibility = View.GONE
        if (!Prefs.subtitleOn || cid <= 0L) return
        subJob = scope.launch {
            try {
                val urls = Api.subtitleUrls(item.bvid, cid)
                if (urls.isEmpty()) return@launch
                var got: List<Triple<Float, Float, String>> = emptyList()
                for (u in urls.take(3)) {
                    try {
                        got = Api.subtitleBody(u)
                        if (got.isNotEmpty()) break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
                if (items.getOrNull(currentPos)?.bvid == item.bvid) subs = got
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun updateSubtitle(h: FeedAdapter.VH) {
        if (!Prefs.subtitleOn || subs.isEmpty() || overlayVisible || listVisible || panelVisible) {
            if (h.tvSubtitle.visibility != View.GONE) h.tvSubtitle.visibility = View.GONE
            return
        }
        val sec = player.currentPosition / 1000f
        val sub = subs.firstOrNull { sec >= it.first && sec < it.second }
        if (sub != null) {
            if (h.tvSubtitle.text != sub.third) h.tvSubtitle.text = sub.third
            if (h.tvSubtitle.visibility != View.VISIBLE) h.tvSubtitle.visibility = View.VISIBLE
        } else if (h.tvSubtitle.visibility != View.GONE) {
            h.tvSubtitle.visibility = View.GONE
        }
    }

    private fun loadViewers(bvid: String, cid: Long) {
        scope.launch {
            try {
                val total = Api.viewerCount(bvid, cid)
                if (total.isEmpty()) return@launch
                val pos = items.indexOfFirst { it.bvid == bvid }
                if (pos < 0) return@launch
                items[pos] = items[pos].copy(viewers = total)
                val h = rv.findViewHolderForAdapterPosition(pos) as? FeedAdapter.VH ?: return@launch
                adapter.bindInfo(h, items[pos])
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun loadSponsor(bvid: String, cid: Long) {
        scope.launch {
            try {
                val segs: List<SponsorSeg> = Api.sponsorSegments(bvid, cid)
                if (items.getOrNull(currentPos)?.bvid == bvid) {
                    sponsorSegs = segs
                    sponsorBvid = bvid
                    sponsorSkipped.clear()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun maybeSkipSponsor() {
        if (!Prefs.sponsorBlock || sponsorSegs.isEmpty() || sponsorBvid.isEmpty()) return
        if (items.getOrNull(currentPos)?.bvid != sponsorBvid) return
        val sec = player.currentPosition / 1000f
        for ((i, seg) in sponsorSegs.withIndex()) {
            if (i in sponsorSkipped) continue
            val act = Prefs.sponsorAction(seg.category)
            if (act == "off" || act == "manual") continue
            if ((seg.end - seg.start) * 1000f < Prefs.sponsorMinMs) continue
            if (sec >= seg.start + 0.15f && sec < seg.end - 0.8f) {
                sponsorSkipped.add(i)
                player.seekTo((seg.end * 1000).toLong())
                Prefs.sponsorSkippedCount = Prefs.sponsorSkippedCount + 1
                Prefs.sponsorSavedSec = Prefs.sponsorSavedSec + (seg.end - seg.start)
                if (Prefs.sponsorTrack && seg.uuid.isNotEmpty()) {
                    scope.launch { Api.reportSponsorViewed(seg.uuid) }
                }
                if (Prefs.sponsorToast) showHint("已空降跳过：" + seg.name)
                break
            }
        }
    }

    /** 上报播放进度（web heartbeat，同步观看进度到服务端） */
    private fun reportHeartbeat(force: Boolean = false, finished: Boolean = false) {
        if (!Api.isLogin()) return
        val bvid = playingBvid
        if (bvid.isEmpty() || curCid <= 0L) return
        val now = System.currentTimeMillis()
        if (!force && now - lastHbAt < 15_000L) return
        lastHbAt = now
        val totalMs = if (curDurMs > 0) curDurMs else player.duration
        val posSec = if (finished) {
            (if (totalMs > 0) totalMs else player.currentPosition) / 1000
        } else {
            player.currentPosition / 1000
        }
        scope.launch {
            try {
                Api.heartBeat(bvid, curCid, posSec.coerceAtLeast(0))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun loadDetail(item: VideoItem) {
        val pos = currentPos
        detailJob = scope.launch {
            try {
                applyDetail(pos, item.bvid, Api.videoDetail(item.bvid))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun applyDetail(pos: Int, bvid: String, d: JsonObject) {
        val cur = items.getOrNull(pos) ?: return
        if (cur.bvid != bvid) return
        val stat = d.obj("stat")
        val owner = d.obj("owner")
        val upd = cur.copy(
            ownerName = owner.str("name").ifEmpty { cur.ownerName },
            ownerMid = owner.long("mid").let { if (it > 0) it else cur.ownerMid },
            ownerFace = owner.str("face").ifEmpty { cur.ownerFace },
            likeCount = stat.long("like").let { if (it > 0) it else cur.likeCount },
            replyCount = stat.long("reply").let { if (it > 0) it else cur.replyCount },
            coinCount = stat.long("coin").let { if (it > 0) it else cur.coinCount },
            favCount = stat.long("favorite").let { if (it > 0) it else cur.favCount },
            danmakuCount = stat.long("danmaku").let { if (it > 0) it else cur.danmakuCount },
            viewCount = stat.long("view").let { if (it > 0) it else cur.viewCount }
        )
        items[pos] = upd
        // 合集信息：进入合集视频时横条自动展示合集分集列表
        var seasonUpdated = false
        try {
            val season = d.obj("ugc_season")
            if (season.size() > 0) {
                val eps = ArrayList<VideoItem>()
                for (sec in season.arr("sections").objects()) {
                    for (ep in sec.arr("episodes").objects()) {
                        val arc = ep.obj("arc")
                        val eb = ep.str("bvid")
                        if (eb.isEmpty()) continue
                        eps.add(
                            VideoItem(
                                bvid = eb,
                                aid = ep.long("aid"),
                                cid = ep.long("cid"),
                                title = arc.str("title").ifEmpty { ep.str("title") },
                                cover = fixCover(arc.str("pic")),
                                durationSec = arc.long("duration"),
                                ownerName = upd.ownerName,
                                ownerMid = upd.ownerMid,
                                ownerFace = upd.ownerFace
                            )
                        )
                    }
                }
                if (eps.size > 1 && eps.any { it.bvid == bvid }) {
                    seasonEpisodes = eps
                    seasonTitle = season.str("title").ifEmpty { "合集" }
                    seasonUpdated = true
                    if (items.getOrNull(currentPos)?.bvid == bvid && Prefs.stripMode == 0) {
                        stripCycle = 0
                    }
                }
            }
        } catch (_: Exception) {
        }
        if (upd.ownerMid > 0L && Api.isLogin()) syncFollowState(bvid, upd.ownerMid)
        val h = rv.findViewHolderForAdapterPosition(pos) as? FeedAdapter.VH ?: return
        adapter.bindInfo(h, upd)
        if (seasonUpdated && items.getOrNull(currentPos)?.bvid == bvid) {
            loadStrip(h, items.getOrNull(currentPos) ?: upd)
        }
    }

    private fun loadUpVideos(holder: FeedAdapter.VH, item: VideoItem) {
        upJob?.cancel()
        if (item.ownerMid > 0L) {
            fetchUp(holder, item.bvid, item.ownerMid)
        } else {
            holder.relatedAdapter.setAll(emptyList(), item.bvid)
            holder.rvRelated.visibility = View.GONE
            holder.upHeader.visibility = View.VISIBLE
            holder.tvUpTitle.text = "加载中…"
            upJob = scope.launch {
                try {
                    val d = Api.videoDetail(item.bvid)
                    val mid = d.obj("owner").long("mid")
                    val pos = items.indexOfFirst { it.bvid == item.bvid }
                    if (pos >= 0 && mid > 0L) items[pos] = items[pos].copy(ownerMid = mid)
                    if (mid > 0L && items.getOrNull(currentPos)?.bvid == item.bvid && Prefs.stripMode == 1) {
                        fetchUp(holder, item.bvid, mid)
                    } else if (items.getOrNull(currentPos)?.bvid == item.bvid && Prefs.stripMode == 0) {
                        fallbackRelated(holder, item.bvid)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (items.getOrNull(currentPos)?.bvid == item.bvid) {
                        if (Prefs.stripMode == 1) fallbackRelated(holder, item.bvid, force = true) else fallbackRelated(holder, item.bvid)
                    }
                }
            }
        }
    }

    private fun fetchUp(holder: FeedAdapter.VH, bvid: String, mid: Long) {
        val cached = upCache[mid]
        if (cached != null && cached.isNotEmpty()) {
            setStrip(holder, bvid, cached, isUp = true)
            return
        }
        upJob?.cancel()
        upJob = scope.launch {
            val list = try {
                Api.userVideos(mid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (items.getOrNull(currentPos)?.bvid != bvid) return@launch
            if (list.isNotEmpty()) {
                upCache[mid] = list
                if (Prefs.stripMode == 1) setStrip(holder, bvid, list, isUp = true)
            } else {
                fallbackRelated(holder, bvid, force = true)
            }
        }
    }

    /** UP 主投稿接口被风控时，回落到相关推荐（force=true 时即使处于投稿模式也显示回落内容） */
    private fun fallbackRelated(holder: FeedAdapter.VH, bvid: String, force: Boolean = false) {
        val cached = relateCache[bvid]
        if (cached != null && cached.isNotEmpty() && items.getOrNull(currentPos)?.bvid == bvid) {
            setStrip(holder, bvid, cached, isUp = false)
            return
        }
        relateJob?.cancel()
        relateJob = scope.launch {
            val list = try {
                Api.related(bvid).filter { it.bvid.isNotEmpty() && it.bvid != bvid }.take(60)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (items.getOrNull(currentPos)?.bvid == bvid && (force || Prefs.stripMode == 0 || stripModeByBvid[bvid] == 1)) {
                if (list.isNotEmpty()) relateCache[bvid] = list
                setStrip(holder, bvid, list, isUp = false)
            }
        }
    }

    private fun sortStrip(list: List<VideoItem>): List<VideoItem> = when (stripSort) {
        1 -> list.sortedByDescending { it.pubdate }
        2 -> list.sortedByDescending { it.viewCount }
        3 -> list.reversed()
        else -> list
    }

    private fun updateSortText(h: FeedAdapter.VH) {
        h.btnSort.text = when (stripSort) { 0 -> "排序"; 1 -> "最新"; 2 -> "最多"; else -> "倒序" }
    }

    private fun setStrip(holder: FeedAdapter.VH, bvid: String, rawList: List<VideoItem>, isUp: Boolean = true) {
        stripRaw = rawList
        val list = sortStrip(rawList)
        updateSortText(holder)
        if (list.isEmpty()) {
            // 列表为空也保留标题行，避免标题栏忽隐忽现把控件顶来顶去
            holder.relatedAdapter.setAll(emptyList(), bvid)
            holder.rvRelated.visibility = View.GONE
            holder.upHeader.visibility = View.VISIBLE
            holder.tvUpHint.visibility = View.VISIBLE
            if (holder.tvUpTitle.text.isNullOrBlank() || holder.tvUpTitle.text == "加载中…") {
                holder.tvUpTitle.text = "暂无视频"
            }
            return
        }
        if (holder.relatedAdapter.matches(list, bvid)) {
            // 内容没变就不重设列表，避免每次显示都重新加载/闪一下
            holder.upHeader.visibility = View.VISIBLE
            applyStripState(holder)
            updateStripTag(holder)
            return
        }
        holder.relatedAdapter.setAll(list, bvid)
        holder.upHeader.visibility = View.VISIBLE
        applyStripState(holder)
        updateStripTag(holder)
        if (isUp) {
            val idx = holder.relatedAdapter.currentIndex()
            holder.tvUpTitle.text = "Ta的作品 (" + (if (idx >= 0) idx + 1 else 1) + "/" + list.size + ")"
        } else {
            holder.tvUpTitle.text = if (Prefs.stripMode == 1) "相关推荐（UP 投稿暂不可用，已回落）" else "相关推荐"
        }
        holder.stripBox.post { updateStripExpand() }
    }

    // ---------------- 互动 ----------------

    private fun syncFollowState(bvid: String, mid: Long) {
        if (!Api.isLogin() || mid <= 0L) return
        scope.launch {
            try {
                val f = Api.relationFollowed(mid)
                if (f) adapter.followed.add(bvid) else adapter.followed.remove(bvid)
                refreshActive(bvid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun syncActionState(item: VideoItem) {
        stateJob?.cancel()
        if (!Api.isLogin() || item.aid <= 0L) return
        val bvid = item.bvid
        val aid = item.aid
        if (item.ownerMid > 0L) syncFollowState(bvid, item.ownerMid)
        stateJob = scope.launch {
            try {
                val likeDef = async { try { Api.hasLike(aid) } catch (e: CancellationException) { throw e } catch (_: Exception) { false } }
                val favDef = async { try { Api.favInfo(aid) } catch (e: CancellationException) { throw e } catch (_: Exception) { Pair(0L, false) } }
                if (likeDef.await()) adapter.liked.add(bvid)
                val (fid, faved) = favDef.await()
                if (faved) adapter.faved.add(bvid)
                if (fid > 0L) {
                    folderIds[bvid] = fid
                    favFolderIdCache = fid
                }
                refreshActive(bvid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun refreshActive(bvid: String) {
        val pos = items.indexOfFirst { it.bvid == bvid }
        if (pos < 0) return
        val h = rv.findViewHolderForAdapterPosition(pos) as? FeedAdapter.VH ?: return
        adapter.bindInfo(h, items[pos])
    }

    private fun syncLaterState() {
        if (!Api.isLogin()) return
        val now = System.currentTimeMillis()
        if (now - lastLaterSync < 30_000L) return
        lastLaterSync = now
        scope.launch {
            try {
                val list = Api.laterList(1)
                adapter.later.clear()
                for (v in list) if (v.bvid.isNotEmpty()) adapter.later.add(v.bvid)
                items.getOrNull(currentPos)?.let { refreshActive(it.bvid) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun syncAdapterState() {
        adapter.autoNextOn = Prefs.autoNext
        adapter.danmakuOn = Prefs.danmakuOn
        adapter.subtitleOn = Prefs.subtitleOn
        adapter.speedText = speedLabel()
        adapter.qualityText = QN_DESC[Prefs.qn] ?: ("清晰度 " + Prefs.qn)
    }

    private fun speedLabel(): String = when (speed) {
        0.5f -> "0.5X"
        0.75f -> "0.75X"
        1f -> "1.0X"
        1.25f -> "1.25X"
        1.5f -> "1.5X"
        2f -> "2.0X"
        else -> speed.toString() + "X"
    }

    private fun playModeName(): String = PLAY_MODES[Prefs.playMode.coerceIn(0, 4)]

    private fun handleAction(kind: Int, pos: Int) {
        when (kind) {
            FeedAdapter.A_QUALITY -> {
                showQnMenu()
                return
            }
            FeedAdapter.A_SETTINGS -> {
                showPanel(0)
                return
            }
            FeedAdapter.A_AUTO -> {
                Prefs.autoNext = !Prefs.autoNext
                syncAdapterState()
                refreshActive(items.getOrNull(currentPos)?.bvid ?: "")
                showHint("自动连播已" + (if (Prefs.autoNext) "开启" else "关闭"))
                return
            }
            FeedAdapter.A_SUBTITLE -> {
                Prefs.subtitleOn = !Prefs.subtitleOn
                syncAdapterState()
                refreshActive(items.getOrNull(currentPos)?.bvid ?: "")
                val h = activeHolder()
                if (!Prefs.subtitleOn) {
                    h?.tvSubtitle?.visibility = View.GONE
                    showHint("字幕已关闭")
                } else {
                    val it = items.getOrNull(currentPos)
                    if (h != null && it != null && subs.isEmpty()) loadSubtitles(h, it, curCid)
                    showHint("字幕已开启")
                }
                return
            }
            FeedAdapter.A_SPEED -> {
                showSpeedMenu()
                return
            }
            FeedAdapter.A_DANMAKU -> {
                Prefs.danmakuOn = !Prefs.danmakuOn
                val h = activeHolder()
                if (h != null) {
                    h.danmaku.danmakuEnabled = Prefs.danmakuOn
                    if (!Prefs.danmakuOn) h.danmaku.clear()
                }
                syncAdapterState()
                refreshActive(items.getOrNull(currentPos)?.bvid ?: "")
                dmCid = -1L
                if (Prefs.danmakuOn && h != null) loadDanmaku(h, items.getOrNull(currentPos)?.cid ?: 0L, curDurMs)
                showHint("弹幕已" + (if (Prefs.danmakuOn) "开启" else "关闭"))
                return
            }
            FeedAdapter.A_STRIP_TOGGLE -> {
                val h = activeHolder() ?: return
                val it = items.getOrNull(currentPos) ?: return
                val hasSeason = seasonEpisodes.size > 1 && seasonEpisodes.any { e -> e.bvid == it.bvid }
                var m = currentStripMode(it)
                m = if (hasSeason && seasonEpisodes.isNotEmpty()) (m + 1) % 3 else if (m == 1) 2 else 1
                if (m == 0 && seasonEpisodes.isEmpty()) m = 1
                stripCycle = m
                stripModeByBvid[it.bvid] = m
                Prefs.stripMode = if (m == 2) 1 else 0
                h.tvUpTag.text = when (m) { 0 -> "合集"; 1 -> "推荐"; else -> "投稿" }
                when (m) {
                    0 -> showSeasonStrip(h, it.bvid)
                    1 -> fallbackRelated(h, it.bvid)
                    else -> loadUpVideos(h, it)
                }
                showHint("横条：" + when (m) { 0 -> "合集"; 1 -> "相关推荐"; else -> "UP 主投稿" })
                return
            }
            FeedAdapter.A_STRIP_SORT -> {
                val h = activeHolder() ?: return
                stripSort = (stripSort + 1) % 4
                updateSortText(h)
                val curB = items.getOrNull(currentPos)?.bvid ?: ""
                val raw = stripRaw
                when {
                    stripCycle == 0 -> showSeasonStrip(h, curB)
                    raw.isNotEmpty() -> setStrip(h, curB, raw, isUp = stripCycle == 2)
                    else -> loadStrip(h, items.getOrNull(currentPos) ?: return)
                }
                showHint("横条排序：" + when (stripSort) { 0 -> "默认排序"; 1 -> "最新发布"; 2 -> "最多播放"; else -> "倒序" })
                return
            }
            FeedAdapter.A_COIN -> {
                showCoinDialog()
                return
            }
            FeedAdapter.A_UP_AVATAR -> {
                stripCycle = 2
                Prefs.stripMode = 1
                val h = activeHolder() ?: return
                val it = items.getOrNull(currentPos) ?: return
                stripModeByBvid[it.bvid] = 2
                updateStripTag(h)
                loadStrip(h, it)
                showHint("横条：UP 主投稿")
                return
            }
            FeedAdapter.A_RELATED -> {
                val h = activeHolder() ?: return
                val rel = h.relatedAdapter.items.getOrNull(pos) ?: return
                val cur = items.getOrNull(currentPos)
                if (cur != null && cur.bvid == rel.bvid) {
                    showHint("正在播放该视频")
                    return
                }
                val insertAt = (currentPos + 1).coerceAtMost(items.size)
                items.add(insertAt, rel)
                adapter.notifyItemInserted(insertAt)
                listAdapter.notifyItemInserted(insertAt)
                rv.post { jumpTo(insertAt) }
                return
            }
        }
        val item = items.getOrNull(pos) ?: return
        if (!Api.isLogin()) {
            showHint("请先登录：返回列表后右上角「账号」扫码登录")
            return
        }
        if (item.aid <= 0L) {
            showHint("视频信息加载中，请稍候")
            return
        }
        scope.launch {
            when (kind) {
                FeedAdapter.A_FOLLOW -> {
                    var mid = item.ownerMid
                    if (mid <= 0L) {
                        try {
                            mid = Api.videoDetail(item.bvid).obj("owner").long("mid")
                            val idx = items.indexOfFirst { it.bvid == item.bvid }
                            if (idx >= 0 && mid > 0L) items[idx] = items[idx].copy(ownerMid = mid)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                        }
                    }
                    if (mid <= 0L) {
                        showHint("UP主信息获取失败")
                        return@launch
                    }
                    val on = !adapter.followed.contains(item.bvid)
                    if (on) adapter.followed.add(item.bvid) else adapter.followed.remove(item.bvid)
                    refreshActive(item.bvid)
                    showHint(if (on) "已追更 " + item.ownerName else "已取消追更")
                    try {
                        Api.follow(mid, on)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val msg = e.message ?: ""
                        if (on && msg.contains("已关注")) {
                            adapter.followed.add(item.bvid)
                            refreshActive(item.bvid)
                            showHint("已关注该 UP 主")
                        } else {
                            if (on) adapter.followed.remove(item.bvid) else adapter.followed.add(item.bvid)
                            refreshActive(item.bvid)
                            showHint(msg.ifEmpty { "关注操作失败" })
                        }
                    }
                }
                FeedAdapter.A_LIKE -> {
                    val on = !adapter.liked.contains(item.bvid)
                    if (on) {
                        adapter.liked.add(item.bvid)
                        bumpCount(pos, kind, +1)
                    } else {
                        adapter.liked.remove(item.bvid)
                        bumpCount(pos, kind, -1)
                    }
                    refreshActive(item.bvid)
                    showHint(if (on) "已点赞" else "已取消点赞")
                    try {
                        Api.like(item.aid, on)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (on) {
                            adapter.liked.remove(item.bvid)
                            bumpCount(pos, kind, -1)
                        } else {
                            adapter.liked.add(item.bvid)
                            bumpCount(pos, kind, +1)
                        }
                        refreshActive(item.bvid)
                        showHint(e.message ?: "点赞失败")
                    }
                }
                FeedAdapter.A_DISLIKE -> {
                    val on = !adapter.disliked.contains(item.bvid)
                    if (on) adapter.disliked.add(item.bvid) else adapter.disliked.remove(item.bvid)
                    refreshActive(item.bvid)
                    showHint(if (on) "已点踩" else "已取消点踩")
                    try {
                        Api.dislike(item.aid, on)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
                FeedAdapter.A_COIN -> {
                    if (adapter.coined.contains(item.bvid)) {
                        showHint("已经投过币啦")
                    } else {
                        try {
                            Api.coin(item.aid, 1, item.bvid)
                            adapter.coined.add(item.bvid)
                            bumpCount(pos, kind, +1)
                            refreshActive(item.bvid)
                            showHint("已投币")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            showHint(e.message ?: "投币失败")
                        }
                    }
                }
                FeedAdapter.A_LATER -> {
                    val on = !adapter.later.contains(item.bvid)
                    if (on) adapter.later.add(item.bvid) else adapter.later.remove(item.bvid)
                    refreshActive(item.bvid)
                    showHint(if (on) "已加入稍后再看" else "已移出稍后再看")
                    try {
                        if (on) Api.laterAdd(item.aid, item.bvid) else Api.laterDel(item.aid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (on) adapter.later.remove(item.bvid) else adapter.later.add(item.bvid)
                        refreshActive(item.bvid)
                        showHint(e.message ?: "操作失败")
                    }
                }
                FeedAdapter.A_FAV -> {
                    val on = !adapter.faved.contains(item.bvid)
                    if (on) {
                        adapter.faved.add(item.bvid)
                        bumpCount(pos, kind, +1)
                    } else {
                        adapter.faved.remove(item.bvid)
                        bumpCount(pos, kind, -1)
                    }
                    refreshActive(item.bvid)
                    showHint(if (on) "已收藏" else "已取消收藏")
                    try {
                        var fid = folderIds[item.bvid] ?: favFolderIdCache
                        if (fid <= 0L) {
                            val info = Api.favInfo(item.aid)
                            fid = info.first
                            if (fid > 0L) {
                                favFolderIdCache = fid
                                folderIds[item.bvid] = fid
                            }
                        }
                        if (fid <= 0L) throw IOException("未找到默认收藏夹")
                        Api.fav(item.aid, fid, on)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (on) {
                            adapter.faved.remove(item.bvid)
                            bumpCount(pos, kind, -1)
                        } else {
                            adapter.faved.add(item.bvid)
                            bumpCount(pos, kind, +1)
                        }
                        refreshActive(item.bvid)
                        showHint(e.message ?: "收藏失败")
                    }
                }
            }
        }
    }

    private fun bumpCount(pos: Int, kind: Int, delta: Int) {
        val cur = items.getOrNull(pos) ?: return
        val upd = when (kind) {
            FeedAdapter.A_LIKE -> cur.copy(likeCount = (cur.likeCount + delta).coerceAtLeast(0))
            FeedAdapter.A_COIN -> cur.copy(coinCount = (cur.coinCount + delta).coerceAtLeast(0))
            FeedAdapter.A_FAV -> cur.copy(favCount = (cur.favCount + delta).coerceAtLeast(0))
            else -> cur
        }
        items[pos] = upd
    }

    private fun startShake(vararg views: View) {
        stopShake()
        for (v in views) {
            try {
                val a = android.animation.ObjectAnimator.ofFloat(v, "rotation", -8f, 8f)
                a.duration = 110
                a.repeatCount = android.animation.ValueAnimator.INFINITE
                a.repeatMode = android.animation.ValueAnimator.REVERSE
                a.start()
                shakeAnims.add(a)
                shakeViews.add(v)
            } catch (_: Exception) {
            }
        }
    }

    private fun stopShake() {
        try {
            for (a in shakeAnims) a.cancel()
        } catch (_: Exception) {
        }
        shakeAnims.clear()
        for (v in shakeViews) {
            try {
                v.rotation = 0f
            } catch (_: Exception) {
            }
        }
        shakeViews.clear()
    }

    private fun showCoinDialog() {
        val item = items.getOrNull(currentPos) ?: return
        if (!Api.isLogin()) {
            showHint("请先登录后再投币")
            return
        }
        if (item.aid <= 0L) {
            showHint("视频信息加载中，请稍候")
            return
        }
        if (adapter.coined.contains(item.bvid)) {
            showHint("已经投过币啦")
            return
        }
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle("投币")
            .setItems(arrayOf("投 1 个币", "投 2 个币")) { _, which ->
                coinAction(which + 1, false)
            }
            .show()
    }

    private fun quickCoin() {
        val item = items.getOrNull(currentPos) ?: return
        if (!Api.isLogin()) {
            showHint("请先登录后再投币")
            return
        }
        if (item.aid <= 0L) return
        if (adapter.coined.contains(item.bvid)) {
            showHint("已经投过币啦")
            return
        }
        coinAction(1, true)
    }

    private fun coinAction(count: Int, shake: Boolean) {
        val item = items.getOrNull(currentPos) ?: return
        if (item.aid <= 0L) return
        val pos = currentPos
        if (shake) activeHolder()?.let { startShake(it.btnCoin) }
        scope.launch {
            try {
                Api.coin(item.aid, count, item.bvid)
                adapter.coined.add(item.bvid)
                bumpCount(pos, FeedAdapter.A_COIN, count)
                refreshActive(item.bvid)
                showHint("已投 " + count + " 个币")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showHint(e.message ?: "投币失败")
            } finally {
                if (shake) stopShake()
            }
        }
    }

    private fun showFavFolderChooser() {
        val item = items.getOrNull(currentPos) ?: return
        if (!Api.isLogin()) {
            showHint("请先登录后再收藏")
            return
        }
        if (item.aid <= 0L) return
        val bvid = item.bvid
        val aid = item.aid
        scope.launch {
            val folders = try {
                Api.favFolders()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            if (folders.isEmpty()) {
                showHint("没有找到收藏夹")
                return@launch
            }
            val labels = folders.map { it.title + "（" + it.count + "）" }.toTypedArray()
            AlertDialog.Builder(this@FeedActivity, R.style.AppDialog)
                .setTitle("选择收藏夹")
                .setItems(labels) { _, which ->
                    val f = folders[which]
                    scope.launch {
                        try {
                            Api.fav(aid, f.id, true)
                            val was = adapter.faved.contains(bvid)
                            adapter.faved.add(bvid)
                            favFolderIdCache = f.id
                            folderIds[bvid] = f.id
                            if (!was) {
                                val p = items.indexOfFirst { it.bvid == bvid }
                                if (p >= 0) bumpCount(p, FeedAdapter.A_FAV, +1)
                            }
                            refreshActive(bvid)
                            showHint("已收藏到「" + f.title + "」")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            showHint(e.message ?: "收藏失败")
                        }
                    }
                }
                .show()
        }
    }

    private fun tripleAll() {
        val item = items.getOrNull(currentPos) ?: return
        if (!Api.isLogin()) {
            showHint("登录后可长按点赞一键三连")
            return
        }
        if (item.aid <= 0L) return
        val h = activeHolder()
        if (h != null) startShake(h.btnLike, h.btnCoin, h.btnFav)
        scope.launch {
            try {
                val bvid = item.bvid
                if (!adapter.liked.contains(bvid)) {
                    Api.like(item.aid, true)
                    adapter.liked.add(bvid)
                    bumpCount(currentPos, FeedAdapter.A_LIKE, +1)
                }
                if (!adapter.coined.contains(bvid)) {
                    Api.coin(item.aid, 1, item.bvid)
                    adapter.coined.add(bvid)
                    bumpCount(currentPos, FeedAdapter.A_COIN, +1)
                }
                if (!adapter.faved.contains(bvid)) {
                    var fid = folderIds[bvid] ?: 0L
                    if (fid <= 0L) {
                        fid = Api.favInfo(item.aid).first
                        if (fid > 0L) folderIds[bvid] = fid
                    }
                    if (fid > 0L) {
                        Api.fav(item.aid, fid, true)
                        adapter.faved.add(bvid)
                        bumpCount(currentPos, FeedAdapter.A_FAV, +1)
                    }
                }
                refreshActive(bvid)
                showHint("已一键三连：赞 · 币 · 藏")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showHint(e.message ?: "三连失败")
            } finally {
                stopShake()
            }
        }
    }

    // ---------------- 控件层 ----------------

    private fun isDescendant(parent: View, child: View): Boolean {
        var v: View? = child
        while (v != null) {
            if (v === parent) return true
            val p = v.parent
            v = if (p is View) p else null
        }
        return false
    }

    private fun isControlFocused(): Boolean {
        val f = currentFocus ?: return false
        val h = activeHolder() ?: return false
        return isDescendant(h.overlay, f)
    }

    private fun showOverlay(focusAction: Boolean) {
        val h = activeHolder() ?: return
        h.overlay.visibility = View.VISIBLE
        overlayVisible = true
        stripHeld = false
        h.seekBar.requestFocus()
        h.stripBox.post { updateStripExpand() }
        scheduleHideOverlay()
    }

    private fun hideOverlay() {
        stopSeekHold()
        handler.removeCallbacks(hideOverlayTask)
        if (panelVisible) closePanel(false)
        val h = activeHolder()
        if (h != null) {
            h.overlay.visibility = View.GONE
            if (isControlFocused()) currentFocus?.clearFocus()
            stripExpanded = false
            stripHeld = false
            h.rvRelated.visibility = View.GONE
            h.stripBox.translationY = 0f
        }
        overlayVisible = false
        stripHeld = false
        stripExpanded = false
    }

    private fun scheduleHideOverlay() {
        handler.removeCallbacks(hideOverlayTask)
        if (overlayVisible && !panelVisible && !listVisible && player.isPlaying) {
            handler.postDelayed(hideOverlayTask, 5000)
        }
    }

    private fun togglePlay() {
        if (playError) {
            playError = false
            errorStep = 0
            usingDurl = false
            val h = activeHolder()
            val it = items.getOrNull(currentPos)
            if (h != null && it != null) {
                playCache.remove(it.bvid)
                playItem(h, it)
            }
            return
        }
        if (player.isPlaying) {
            player.pause()
            if (!listVisible) showOverlay(false)
            showHint("已暂停")
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
            // 点继续播放后控件立即收起，不等 5 秒自动隐藏计时
            if (overlayVisible) hideOverlay() else scheduleHideOverlay()
            showHint("继续播放")
        }
    }

    private fun startSeekHold(dir: Int) {
        stopSeekHold()
        seekHoldDir = dir
        seekHoldStarted = false
        seekHoldTargetMs = try {
            player.currentPosition
        } catch (_: Exception) {
            0L
        }
        seekHoldLastSeekAt = 0L
        handler.postDelayed(seekHoldRunnable, 260)
    }

    private fun stopSeekHold(): Boolean {
        val moved = seekHoldStarted
        val target = seekHoldTargetMs
        seekHoldDir = 0
        seekHoldStarted = false
        handler.removeCallbacks(seekHoldRunnable)
        if (moved) {
            try {
                player.seekTo(target.coerceAtLeast(0L))
            } catch (_: Exception) {
            }
        }
        return moved
    }

    private fun seekBy(deltaMs: Long) {
        if (player.mediaItemCount == 0) return
        val dur = player.duration
        var target = player.currentPosition + deltaMs
        if (target < 0) target = 0
        if (dur > 0 && target > dur) target = dur
        player.seekTo(target)
        showHint((if (deltaMs >= 0) "快进 " else "快退 ") + Math.abs(deltaMs) / 1000 + " 秒")
    }

    private fun showHint(text: String, duration: Long = 1800) {
        tvHint.text = text
        tvHint.visibility = View.VISIBLE
        handler.removeCallbacks(hintTask)
        handler.postDelayed(hintTask, duration)
    }

    // ---------------- 播放设置面板（云视听风格） ----------------

    private fun buildPanel() {
        panel = LinearLayout(this)
        panel.clipChildren = false
        panel.clipToPadding = false
        panel.orientation = LinearLayout.VERTICAL
        panel.setBackgroundResource(R.drawable.bg_panel)
        panel.setPadding(dp(12), dp(12), dp(12), dp(14))
        panel.visibility = View.GONE
        val lp = FrameLayout.LayoutParams(dp(300), FrameLayout.LayoutParams.WRAP_CONTENT)
        lp.gravity = Gravity.END or Gravity.TOP
        lp.topMargin = dp(86)
        lp.rightMargin = dp(34)
        root.addView(panel, lp)
    }

    private fun panelRow(title: String, value: String, onClick: () -> Unit) {
        val colors: ColorStateList = resources.getColorStateList(R.color.panel_text)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackgroundResource(R.drawable.bg_panel_row)
        row.isFocusable = true
        row.isFocusableInTouchMode = true
        row.setPadding(dp(14), 0, dp(14), 0)

        val left = TextView(this)
        left.text = title
        left.setTextColor(colors)
        left.textSize = 15f
        row.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val right = TextView(this)
        right.text = if (value.isEmpty()) "›" else "$value  ›"
        right.setTextColor(colors)
        right.textSize = 14f
        row.addView(right)

        row.setOnClickListener { onClick() }
        row.setOnFocusChangeListener { v, focused ->
            val s = if (focused) 1.03f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(100).start()
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46))
        lp.setMargins(0, dp(8), 0, 0)
        panel.addView(row, lp)
    }

    private fun renderPanel() {
        panel.removeAllViews()
        val title = TextView(this)
        title.text = if (panelPage == 0) "设置" else "更多"
        title.setTextColor(Color.WHITE)
        title.textSize = 17f
        title.setTypeface(null, Typeface.BOLD)
        title.setPadding(dp(6), dp(2), dp(6), 0)
        panel.addView(title)

        if (panelPage == 0) {
            panelRow("播放方式", playModeName()) { showPlayModeDialog() }
            panelRow("线路", if (Prefs.line == 0) "主线路" else "备用线路") { showLineDialog() }
            panelRow("更多", "") { showPanel(1) }
        } else {
            panelRow("清晰度上限", QN_NAME[Prefs.qn] ?: "") { showQnMenu() }
            panelRow("倍速", speedLabel()) { showSpeedMenu() }
            panelRow("画面尺寸", if (Prefs.fillScreen) "铺满" else "适应") { showFillDialog() }
            panelRow("弹幕显示区域", Prefs.danmakuArea.toString() + "%") { showDanmakuAreaDialog() }
            panelRow("完整设置", "") {
                closePanel(false)
                startActivity(Intent(this, SettingsActivity::class.java))
            }
            panelRow("返回", "") { showPanel(0) }
        }
    }

    private fun focusPanelFirst() {
        if (panel.childCount > 1) panel.getChildAt(1).requestFocus()
    }

    private fun showPanel(page: Int) {
        panelPage = page
        panelVisible = true
        handler.removeCallbacks(hideOverlayTask)
        renderPanel()
        panel.visibility = View.VISIBLE
        panel.post { focusPanelFirst() }
    }

    private fun closePanel(refocus: Boolean = true) {
        if (!panelVisible) return
        panelVisible = false
        panel.visibility = View.GONE
        if (refocus && overlayVisible) activeHolder()?.btnSettings?.requestFocus()
        scheduleHideOverlay()
    }

    private fun panelDialog(title: String, labels: Array<String>, checked: Int = -1, onPick: (Int) -> Unit): AlertDialog {
        val b = AlertDialog.Builder(this, R.style.AppDialog).setTitle(title)
        if (checked >= 0) {
            b.setSingleChoiceItems(labels, checked) { d, w ->
                d.dismiss()
                onPick(w)
            }
        } else {
            b.setItems(labels) { d, w ->
                d.dismiss()
                onPick(w)
            }
        }
        val dlg = b.create()
        dlg.setOnDismissListener {
            if (panelVisible) {
                renderPanel()
                panel.post { focusPanelFirst() }
            }
        }
        dlg.show()
        return dlg
    }

    private fun showPlayModeDialog() {
        panelDialog("播放方式", PLAY_MODES, Prefs.playMode.coerceIn(0, 4)) { w ->
            Prefs.playMode = w
            showHint("播放方式：" + PLAY_MODES[w])
        }
    }

    private fun showLineDialog() {
        panelDialog("线路", arrayOf("主线路", "备用线路"), Prefs.line.coerceIn(0, 1)) { w ->
            Prefs.line = w
            playCache.clear()
            showHint("已切换：" + (if (w == 0) "主线路" else "备用线路"))
            val it = items.getOrNull(currentPos)
            val h = activeHolder()
            if (it != null && h != null) playItem(h, it)
        }
    }

    private fun showFillDialog() {
        panelDialog("画面尺寸", arrayOf("适应屏幕", "铺满屏幕"), if (Prefs.fillScreen) 1 else 0) { w ->
            Prefs.fillScreen = (w == 1)
            val h = activeHolder()
            if (h != null) applyViewConfig(h)
        }
    }

    private fun showDanmakuAreaDialog() {
        val values = intArrayOf(10, 15, 20, 25, 30, 40, 50)
        var cur = values.indexOfFirst { it == Prefs.danmakuArea }
        if (cur < 0) cur = 2
        panelDialog("弹幕显示区域占比", values.map { "$it%" }.toTypedArray(), cur) { w ->
            Prefs.danmakuArea = values[w]
            val h = activeHolder()
            if (h != null) applyViewConfig(h)
            showHint("弹幕显示区域：" + values[w] + "%")
        }
    }

    private fun showQnMenu() {
        val values = intArrayOf(127, 120, 80, 64, 32, 16)
        val labels = values.map { QN_NAME[it] ?: it.toString() }.toTypedArray()
        var cur = values.indexOfFirst { it == Prefs.qn }
        if (cur < 0) cur = 0
        panelDialog("清晰度上限（受账号会员状态限制）", labels, cur) { which ->
            Prefs.qn = values[which]
            playCache.clear()
            syncAdapterState()
            showHint("清晰度上限：" + (QN_NAME[Prefs.qn] ?: ""))
            val it = items.getOrNull(currentPos)
            val h = activeHolder()
            if (it != null && h != null) playItem(h, it)
        }
    }

    private fun showSpeedMenu() {
        val values = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        val labels = arrayOf("0.5X", "0.75X", "1.0X", "1.25X", "1.5X", "2.0X")
        var cur = values.indexOfFirst { it == speed }
        if (cur < 0) cur = 2
        panelDialog("播放倍速", labels, cur) { which ->
            speed = values[which]
            player.setPlaybackSpeed(speed)
            syncAdapterState()
            activeHolder()?.btnSpeed?.text = speedLabel()
            showHint("倍速 " + labels[which])
        }
    }

    private fun showEpisodesMenu() {
        val item = items.getOrNull(currentPos) ?: return
        if (seasonEpisodes.size > 1) {
            val curIdx = seasonEpisodes.indexOfFirst { it.bvid == item.bvid }
            val labels = seasonEpisodes.mapIndexed { i, ep ->
                (if (i == curIdx) "▶ " else "") + (i + 1) + ". " + ep.title
            }.toTypedArray()
            AlertDialog.Builder(this, R.style.AppDialog)
                .setTitle(seasonTitle.ifEmpty { "合集" })
                .setItems(labels) { _, which ->
                    val ep = seasonEpisodes.getOrNull(which) ?: return@setItems
                    if (ep.bvid == item.bvid) return@setItems
                    val existing = items.indexOfFirst { it.bvid == ep.bvid }
                    if (existing >= 0) {
                        jumpTo(existing)
                    } else {
                        val at = (currentPos + 1).coerceAtMost(items.size)
                        items.add(at, ep)
                        adapter.notifyItemInserted(at)
                        listAdapter.notifyItemInserted(at)
                        rv.post { jumpTo(at) }
                    }
                }
                .show()
            return
        }
        scope.launch {
            val pages = try {
                Api.videoDetail(item.bvid).arr("pages").objects()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (pages.size > 1) {
                val labels = pages.map { p -> "P" + p.int("page") + "  " + p.str("part") }.toTypedArray()
                AlertDialog.Builder(this@FeedActivity, R.style.AppDialog)
                    .setTitle("选集")
                    .setItems(labels) { _, which ->
                        val cid = pages[which].long("cid")
                        playCache.remove(item.bvid)
                        val cur = items.getOrNull(currentPos) ?: return@setItems
                        items[currentPos] = cur.copy(cid = cid)
                        activeHolder()?.let { h -> playItem(h, items[currentPos]) }
                    }
                    .show()
            } else {
                showFeedListDialog()
            }
        }
    }

    private fun showFeedListDialog() {
        if (items.isEmpty()) return
        val labels = items.mapIndexed { i, it -> (i + 1).toString() + ". " + it.title }.toTypedArray()
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle("选集（当前列表）")
            .setItems(labels) { _, which ->
                if (which != currentPos) jumpTo(which)
            }
            .show()
    }

    // ---------------- 触控 / 相关推荐收纳 ----------------

    private fun handleScreenTap(e: MotionEvent) {
        feedTouched = true
        if (listVisible) {
            handler.removeCallbacks(autoFullTask)
            // 点到列表项/顶部按钮交给控件自己处理；点空白收起列表
            if (findClickableAt(root, e.rawX, e.rawY) == null) hideList()
            return
        }
        val h = activeHolder()
        // 相关推荐收纳条：收起点一下展开；点其他位置则收起并隐藏控件
        if (h != null && overlayVisible && stripVisible(h)) {
            val loc = IntArray(2)
            h.stripBox.getLocationOnScreen(loc)
            val inside = e.rawX >= loc[0] && e.rawX <= loc[0] + h.stripBox.width &&
                e.rawY >= loc[1] && e.rawY <= loc[1] + h.stripBox.height
            if (inside) {
                if (!stripExpanded) {
                    stripHeld = true
                    updateStripExpand()
                }
                return
            }
            if (stripHeld) {
                stripHeld = false
                updateStripExpand()
            }
        }
        if (overlayVisible) {
            // 点在控件/横条上交给控件自己处理；点空白画面才收起控件
            if (h != null && findClickableAt(h.overlay, e.rawX, e.rawY) != null) return
            hideOverlay()
        } else {
            showOverlay(false)
        }
    }

    // ---------------- 触控手势（双击暂停 / 横向拖动进度 / 长按倍速） ----------------

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        try {
            if (!panelVisible && !listVisible) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        touchDownX = ev.x
                        touchDownY = ev.y
                        touchSeeking = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!touchSeeking) {
                            val dx = ev.x - touchDownX
                            val dy = ev.y - touchDownY
                            if (kotlin.math.abs(dx) > dp(26) && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.6f) {
                                touchSeeking = true
                                touchSeekStartMs = player.currentPosition
                                touchSeekTargetMs = touchSeekStartMs
                            }
                        }
                        if (touchSeeking) {
                            val dur = player.duration
                            if (dur > 0) {
                                val w = root.width.coerceAtLeast(1)
                                val delta = ((ev.x - touchDownX) / w * dur * 0.8).toLong()
                                touchSeekTargetMs = (touchSeekStartMs + delta).coerceIn(0L, dur)
                                val p = ((touchSeekTargetMs * 1000) / dur).toInt().coerceIn(0, 1000)
                                activeHolder()?.let { h ->
                                    h.seekBar.progress = p
                                    h.tvTime.text = formatDuration(touchSeekTargetMs / 1000) + " / " + formatDuration(dur / 1000)
                                }
                                showHint("进度 " + formatDuration(touchSeekTargetMs / 1000))
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (touchSeeking) {
                            try { player.seekTo(touchSeekTargetMs) } catch (_: Exception) {}
                            touchSeeking = false
                        }
                        if (touchBoosting) stopBoostByTouch()
                    }
                }
            }
            touchGesture.onTouchEvent(ev)
        } catch (_: Exception) {
        }
        if (touchSeeking && ev.actionMasked == MotionEvent.ACTION_MOVE) return true
        return super.dispatchTouchEvent(ev)
    }

    private fun fmtSpeed(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()

    private fun startBoostByTouch() {
        if (!player.isPlaying || playError) return
        touchBoosting = true
        try { player.setPlaybackSpeed(Prefs.playBoostSpeed) } catch (_: Exception) {}
        showHint("倍速 " + fmtSpeed(Prefs.playBoostSpeed) + "×（松开恢复）")
    }

    private fun stopBoostByTouch() {
        if (!touchBoosting) return
        touchBoosting = false
        try { player.setPlaybackSpeed(speed) } catch (_: Exception) {}
    }

    private fun startBoostByRemote() {
        if (!player.isPlaying || playError) return
        remoteBoosting = true
        try { player.setPlaybackSpeed(Prefs.playBoostSpeed) } catch (_: Exception) {}
        showHint("倍速 " + fmtSpeed(Prefs.playBoostSpeed) + "×（松开恢复）")
    }

    private fun stopBoostByRemote() {
        if (!remoteBoosting) return
        remoteBoosting = false
        try { player.setPlaybackSpeed(speed) } catch (_: Exception) {}
    }

    private fun stripVisible(h: FeedAdapter.VH): Boolean = h.upHeader.visibility == View.VISIBLE

    private fun updateStripExpand() {
        val h = activeHolder() ?: return
        if (!overlayVisible) return
        val f: View? = currentFocus ?: rv.findFocus()
        // 焦点移到「合集/投稿/相关」或排序按钮、或进入封面列表，都展开视频栏
        val inStrip = f != null && isInside(h.stripBox, f)
        val want = (inStrip || stripHeld) && h.relatedAdapter.itemCount > 0
        if (!stripVisible(h)) return
        if (want == stripExpanded) return
        stripExpanded = want
        applyStripState(h)
    }

    /** 收起=只留标题栏（封面列表不占高度，整块贴底）；展开=封面列表显示，整块一起往上顶 */
    private fun applyStripState(h: FeedAdapter.VH) {
        h.rvRelated.visibility = if (stripExpanded) View.VISIBLE else View.GONE
        h.tvUpHint.visibility = if (stripExpanded) View.GONE else View.VISIBLE
        h.stripBox.translationY = 0f
    }

    /** 从标题按钮按下方向键：展开并把焦点放进封面列表 */
    private fun enterStripList(h: FeedAdapter.VH) {
        if (!stripVisible(h) || h.relatedAdapter.itemCount <= 0) return
        stripHeld = false
        stripExpanded = true
        applyStripState(h)
        h.rvRelated.post { focusStripItem(h, 8) }
    }

    /** 等列表布局出来再把焦点放到第一个封面（列表还在加载时不要聚焦 RecyclerView 自身，会崩） */
    private fun focusStripItem(h: FeedAdapter.VH, tries: Int) {
        if (!stripExpanded || !stripVisible(h)) return
        val vh = h.rvRelated.findViewHolderForAdapterPosition(0)
        if (vh != null) {
            vh.itemView.requestFocus()
            return
        }
        if (tries > 0) h.rvRelated.postDelayed({ focusStripItem(h, tries - 1) }, 40)
    }

    private fun resetStripState(h: FeedAdapter.VH) {
        stripExpanded = false
        stripHeld = false
        h.stripBox.translationY = 0f
        h.rvRelated.visibility = View.GONE
        h.rvRelated.setOnTouchListener { _, ev ->
            if (!stripExpanded) {
                if (ev.action == MotionEvent.ACTION_UP) {
                    stripHeld = true
                    updateStripExpand()
                }
                true
            } else false
        }
    }

    private fun findClickableAt(v: View, rx: Float, ry: Float): View? {
        if (v.visibility != View.VISIBLE) return null
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        if (rx < loc[0] || rx > loc[0] + v.width || ry < loc[1] || ry > loc[1] + v.height) return null
        if (v is ViewGroup) {
            for (i in v.childCount - 1 downTo 0) {
                findClickableAt(v.getChildAt(i), rx, ry)?.let { return it }
            }
        }
        return if (v.isClickable && v.isShown && v.isEnabled) v else null
    }

    // ---------------- 首页分区栏编辑 ----------------

    private fun showTabEditor() {
        val editable = allTabs.filter { it.key !in fixedKeys }
        val savedRaw = Prefs.homeTabs
        val order = ArrayList<String>()
        val visible = HashSet<String>()
        if (savedRaw.isNotEmpty()) {
            if (savedRaw.trim() != "-") {
                for (k in savedRaw.split(",").map { it.trim() }) {
                    if (k.isEmpty() || editable.none { it.key == k } || order.contains(k)) continue
                    order.add(k)
                    visible.add(k)
                }
            }
            for (t in editable) if (!order.contains(t.key)) order.add(t.key)
        } else {
            for (t in editable) {
                order.add(t.key)
                visible.add(t.key)
            }
        }
        fun commit() {
            val vis = order.filter { visible.contains(it) }
            Prefs.homeTabs = if (vis.isEmpty()) "-" else vis.joinToString(",")
            applyTabs()
        }
        var dialogRef: AlertDialog? = null
        fun render(focusKey: String?) {
            val box = LinearLayout(this)
            box.orientation = LinearLayout.VERTICAL
            box.setPadding(dp(24), dp(8), dp(24), dp(8))
            val tip = TextView(this)
            tip.text = "点分区名可显示/隐藏；◀ ▶ 调整顺序（音乐之后的标签）"
            tip.setTextColor(Color.parseColor("#FFA9A29B"))
            tip.textSize = 13f
            tip.setPadding(0, 0, 0, dp(8))
            box.addView(tip)
            val scroll = android.widget.ScrollView(this)
            val rows = LinearLayout(this)
            rows.orientation = LinearLayout.VERTICAL
            scroll.addView(rows)
            box.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(380)))
            var focusTarget: View? = null
            for ((idx, key) in order.withIndex()) {
                val name = editable.firstOrNull { it.key == key }?.name ?: key
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                val label = TextView(this)
                label.text = (if (visible.contains(key)) "● " else "○ ") + name
                label.setTextColor(if (visible.contains(key)) Color.parseColor("#FFF2EDE8") else Color.parseColor("#FFA9A29B"))
                label.textSize = 17f
                label.isFocusable = true
                label.isFocusableInTouchMode = true
                label.setBackgroundResource(R.drawable.bg_list_item)
                label.setPadding(dp(14), dp(10), dp(14), dp(10))
                label.setOnClickListener {
                    if (visible.contains(key)) visible.remove(key) else visible.add(key)
                    commit()
                    dialogRef?.dismiss()
                    render(key)
                }
                val left = TextView(this)
                left.text = "◀"
                left.textSize = 17f
                left.isFocusable = true
                left.isFocusableInTouchMode = true
                left.setPadding(dp(14), dp(10), dp(14), dp(10))
                left.setBackgroundResource(R.drawable.bg_list_item)
                left.setOnClickListener {
                    val i = order.indexOf(key)
                    if (i > 0) {
                        order.removeAt(i)
                        order.add(i - 1, key)
                        commit()
                        dialogRef?.dismiss()
                        render(key)
                    }
                }
                val right = TextView(this)
                right.text = "▶"
                right.textSize = 17f
                right.isFocusable = true
                right.isFocusableInTouchMode = true
                right.setPadding(dp(14), dp(10), dp(14), dp(10))
                right.setBackgroundResource(R.drawable.bg_list_item)
                right.setOnClickListener {
                    val i = order.indexOf(key)
                    if (i in 0 until order.size - 1) {
                        order.removeAt(i)
                        order.add(i + 1, key)
                        commit()
                        dialogRef?.dismiss()
                        render(key)
                    }
                }
                row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(left)
                row.addView(right)
                rows.addView(row)
                if (focusKey == key || (focusKey == null && idx == 0)) focusTarget = label
            }
            val d = AlertDialog.Builder(this, R.style.AppDialog)
                .setTitle("编辑首页分区栏")
                .setView(box)
                .setPositiveButton("完成", null)
                .create()
            dialogRef = d
            d.show()
            val ft = focusTarget
            if (ft != null) rows.post { if (ft.isAttachedToWindow) ft.requestFocus() }
        }
        if (order.isEmpty()) return
        render(null)
    }

    private fun applyTabs() {
        val cur = tabs.getOrNull(curTab)?.key
        tabs = buildHomeTabs()
        tabAdapter.notifyDataSetChanged()
        val idx = tabs.indexOfFirst { it.key == cur }
        if (idx >= 0) {
            curTab = idx
            tabAdapter.select(idx)
        } else if (curTab !in tabs.indices) {
            curTab = 0
            tabAdapter.select(0)
            if (fromList) return
            selectTab(0)
        } else {
            tabAdapter.select(curTab)
        }
    }

    private fun showMenu() {
        val opts = arrayOf(
            "刷新列表",
            "搜索视频",
            "编辑首页分区栏",
            "设置"
        )
        AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle("更多")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> refreshFeed()
                    1 -> startActivity(Intent(this, SearchActivity::class.java))
                    2 -> showTabEditor()
                    3 -> startActivity(Intent(this, SettingsActivity::class.java))
                }
            }
            .show()
    }

    /** 退出确认弹窗：按钮在右下角，默认焦点在「确定」 */
    private fun confirmExit() {
        val dlg = AlertDialog.Builder(this, R.style.AppDialog)
            .setTitle("退出")
            .setMessage("你确定要退出BBTV吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("确定") { _, _ -> finish() }
            .create()
        dlg.setOnShowListener {
            try {
                dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.requestFocus()
            } catch (_: Exception) {
            }
        }
        dlg.show()
    }

    private fun digitOfKey(k: Int): Int = when (k) {
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> 0
        KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_1 -> 1
        KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_NUMPAD_2 -> 2
        KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_NUMPAD_3 -> 3
        KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_NUMPAD_4 -> 4
        KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_NUMPAD_5 -> 5
        KeyEvent.KEYCODE_6, KeyEvent.KEYCODE_NUMPAD_6 -> 6
        KeyEvent.KEYCODE_7, KeyEvent.KEYCODE_NUMPAD_7 -> 7
        KeyEvent.KEYCODE_8, KeyEvent.KEYCODE_NUMPAD_8 -> 8
        KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_9 -> 9
        else -> -1
    }

    private fun runRemoteAction(action: String) {
        when (action) {
            "history" -> startActivity(Intent(this, LibraryActivity::class.java))
            "account" -> startActivity(Intent(this, MineActivity::class.java))
            "settings" -> startActivity(Intent(this, SettingsActivity::class.java))
            "search" -> startActivity(Intent(this, SearchActivity::class.java))
            "search_clear" -> startActivity(
                Intent(this, SearchActivity::class.java).putExtra(SearchActivity.EXTRA_ACTION, "clear")
            )
            "toggle_danmaku" -> handleAction(FeedAdapter.A_DANMAKU, currentPos)
            "toggle_subtitle" -> handleAction(FeedAdapter.A_SUBTITLE, currentPos)
            "follow" -> handleAction(FeedAdapter.A_FOLLOW, currentPos)
            "like" -> handleAction(FeedAdapter.A_LIKE, currentPos)
            "dislike" -> handleAction(FeedAdapter.A_DISLIKE, currentPos)
            "fav" -> handleAction(FeedAdapter.A_FAV, currentPos)
            "boost" -> { /* 长按倍速：双击后长按触发 */ }
        }
    }

    private fun refreshFeed() {
        handler.removeCallbacks(startPlayRunnable)
        playJob?.cancel()
        listRetainer.reset(0)
        items.clear()
        adapter.notifyDataSetChanged()
        listAdapter.notifyDataSetChanged()
        freshIdx = 1
        popPn = 1
        areaPn = 1
        noMore = false
        loadingMore = false
        attachedPos = -1
        currentPos = 0
        overlayVisible = false
        readyPos = -1
        if (panelVisible) closePanel(false)
        if (playingBvid.isNotEmpty() && player.currentPosition > 0) Prefs.saveProgress(playingBvid, player.currentPosition)
        playingBvid = ""
        playCache.clear()
        player.stop()
        if (fromList) {
            finish()
            return
        }
        selectTab(curTab)
    }

    // ---------------- 按键 ----------------

    private fun isOkKey(k: Int): Boolean {
        return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER ||
            k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_SPACE
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val k = event.keyCode
        // 双击（同一键快速按两次）后长按 → 倍速播放：OK 键或绑定为 boost 的按键
        val boostEligible = isOkKey(k) || Prefs.keyAction(k) == "boost"
        if (boostEligible && !panelVisible && !listVisible) {
            val now = android.os.SystemClock.uptimeMillis()
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (boostArmedKey == k && now - boostArmedAt <= 2500L) {
                    if (!remoteBoosting) startBoostByRemote()
                    return true
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                if (remoteBoosting && boostArmedKey == k) {
                    stopBoostByRemote()
                    boostArmedKey = -1
                    return true
                }
                if (tapKey == k && now - tapTime <= 420L) {
                    boostArmedKey = k
                    boostArmedAt = now
                    tapKey = -1
                } else {
                    tapKey = k
                    tapTime = now
                }
            }
        }
        if (event.action == KeyEvent.ACTION_UP) {
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (seekHoldDir != 0) {
                    val dir = seekHoldDir
                    val moved = stopSeekHold()
                    if (!moved) seekBy(if (dir < 0) -10000L else 10000L)
                    return true
                }
            }
            if (isOkKey(k)) {
                if (panelVisible || listVisible) return super.dispatchKeyEvent(event)
                // 记录按下 OK 时控件是否可见：若按下时控件可见（由控件自己处理），松手时不要再触发一次 togglePlay
                val downOverlay = okDownWhenOverlay
                okDownWhenOverlay = false
                if (currentSeasonItem() != null) {
                    handler.removeCallbacks(longPressTask)
                    okLongFired = false
                    currentSeasonItem()?.let { openBangumi(it) }
                    return true
                }
                if (pressedKind != -1) {
                    handler.removeCallbacks(btnLongRunnable)
                    val fired = btnLongFired
                    val kind = pressedKind
                    pressedKind = -1
                    btnLongFired = false
                    if (!fired) handleAction(kind, currentPos)
                    return true
                }
                handler.removeCallbacks(longPressTask)
                if (!overlayVisible) {
                    if (!okLongFired && !downOverlay) togglePlay()
                    okLongFired = false
                    return true
                }
                if (!isControlFocused()) {
                    okLongFired = false
                    return true
                }
            }
            return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (isOkKey(k) && event.repeatCount == 0) okDownWhenOverlay = overlayVisible
            val act = Prefs.keyAction(k)
            if (act != "none" && act != "boost") {
                if (event.repeatCount == 0) runRemoteAction(act)
                return true
            }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                val dir = if (k == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                if (panelVisible || listVisible) {
                    // 交给面板/列表处理
                } else if (overlayVisible) {
                    if (isControlFocused() && currentFocus?.id == R.id.seekBar) {
                        if (event.repeatCount == 0) startSeekHold(dir)
                        return true
                    }
                } else {
                    if (event.repeatCount == 0) startSeekHold(dir)
                    return true
                }
            }
            if (panelVisible) {
                when (k) {
                    KeyEvent.KEYCODE_BACK -> {
                        if (panelPage != 0) showPanel(0) else closePanel()
                        return true
                    }
                    KeyEvent.KEYCODE_MENU -> {
                        closePanel()
                        return true
                    }
                }
                return super.dispatchKeyEvent(event)
            }
            if (listVisible) {
                feedTouched = true
                val f = currentFocus
                if (f == null && (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN ||
                        k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_DPAD_CENTER)) {
                    val p = lastListPos.coerceIn(0, (items.size - 1).coerceAtLeast(0))
                    if (items.isNotEmpty()) focusListItem(p)
                    return true
                }
                val inList = f != null && isDescendant(plList, f)
                val inTabs = f != null && isDescendant(plTabs, f)
                when (k) {
                    KeyEvent.KEYCODE_BACK -> {
                        if (inTabs) confirmExit() else focusSelectedTab()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        if (inList && f != null) {
                            val pos = plList.getChildAdapterPosition(f)
                            if (pos <= 0) {
                                focusSelectedTab()
                                return true
                            }
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (inTabs) {
                            if (items.isNotEmpty()) focusListItem(lastListPos.coerceIn(0, items.size - 1))
                            return true
                        }
                    }
                    KeyEvent.KEYCODE_MENU -> {
                        showMenu()
                        return true
                    }
                }
                return super.dispatchKeyEvent(event)
            }
            if (overlayVisible) {
                if (k == KeyEvent.KEYCODE_BACK) {
                    // 从搜索/历史等列表进来的：控件已显示时再按返回才回到列表界面
                    if (fromList) finish() else hideOverlay()
                    return true
                }
                if (k == KeyEvent.KEYCODE_MENU) {
                    hideOverlay()
                    return true
                }
                if (isControlFocused()) {
                    scheduleHideOverlay()
                    val hNow = activeHolder()
                    val fNow = currentFocus
                    if (hNow != null && fNow != null) {
                        if (k == KeyEvent.KEYCODE_DPAD_DOWN &&
                            (fNow.id == R.id.tvUpTag || fNow.id == R.id.btnSort) && stripVisible(hNow)) {
                            enterStripList(hNow)
                            return true
                        }
                    }
                    if (isOkKey(k)) {
                        val f = currentFocus
                        val kind = when (f?.id) {
                            R.id.btnLike -> FeedAdapter.A_LIKE
                            R.id.btnCoin -> FeedAdapter.A_COIN
                            R.id.btnFav -> FeedAdapter.A_FAV
                            else -> -1
                        }
                        if (kind != -1) {
                            if (event.repeatCount == 0) {
                                pressedKind = kind
                                btnLongFired = false
                                handler.postDelayed(btnLongRunnable, 550)
                            }
                            return true
                        }
                    }
                    return super.dispatchKeyEvent(event)
                }
                if (isOkKey(k)) {
                    togglePlay()
                    return true
                }
                if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_DPAD_DOWN ||
                    k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    activeHolder()?.seekBar?.requestFocus()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
            when (k) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    goNext()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    goPrev()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_NUMPAD_ENTER,
                KeyEvent.KEYCODE_SPACE -> {
                    if (currentSeasonItem() == null && event.repeatCount == 0) {
                        okLongFired = false
                        handler.postDelayed(longPressTask, 550)
                    }
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    togglePlay()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    seekBy(-10000)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    seekBy(10000)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    seekBy(30000)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    seekBy(-15000)
                    return true
                }
                KeyEvent.KEYCODE_MENU -> {
                    showOverlay(true)
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    // 从搜索/历史等列表进来的：第一次返回先唤出播放器控件
                    if (fromList) showOverlay(false) else showList()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ---------------- 生命周期 ----------------

    private fun snapshotPrefs() {
        snapQn = Prefs.qn
        snapLine = Prefs.line
        snapCodec = Prefs.preferCodec
        snapCdn = Prefs.cdn
        snapArea = Prefs.danmakuArea
        snapColor = Prefs.danmakuColor
        snapSize = Prefs.danmakuSize
        snapFill = Prefs.fillScreen
        snapDanmaku = Prefs.danmakuOn
        snapOpacity = Prefs.danmakuOpacity
        snapBlock = Prefs.danmakuBlock
        snapProgress = Prefs.alwaysProgress
        snapSubtitle = Prefs.subtitleOn
        snapViewers = Prefs.showViewers
        snapSponsor = Prefs.sponsorBlock
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(autoFullTask)
        stopSeekHold()
        wasPlaying = player.playWhenReady
        player.pause()
        val bvid = playingBvid.ifEmpty { items.getOrNull(currentPos)?.bvid ?: "" }
        if (bvid.isNotEmpty() && player.currentPosition > 0) Prefs.saveProgress(bvid, player.currentPosition)
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(longPressTask)
        snapshotPrefs()
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.appScale != attachedScale) {
            recreate()
            return
        }
        updateAccountPill()
        handler.post(ticker)
        if (listVisible) scheduleAutoFull()
        if (wasPlaying) player.play()
        val h = activeHolder()
        if (h != null) {
            applyViewConfig(h)
            syncAdapterState()
            items.getOrNull(currentPos)?.let { adapter.bindInfo(h, it) }
            val reload = snapQn != Prefs.qn || snapLine != Prefs.line || snapCodec != Prefs.preferCodec || snapCdn != Prefs.cdn
            if (reload) {
                playCache.clear()
                items.getOrNull(currentPos)?.let { playItem(h, it) }
            } else {
                if (snapSubtitle != Prefs.subtitleOn) {
                    if (Prefs.subtitleOn) {
                        items.getOrNull(currentPos)?.let { loadSubtitles(h, it, curCid) }
                    } else {
                        h.tvSubtitle.visibility = View.GONE
                    }
                }
                val dmToggled = snapDanmaku != Prefs.danmakuOn
                if (dmToggled) {
                    dmCid = -1L
                    if (Prefs.danmakuOn) loadDanmaku(h, items.getOrNull(currentPos)?.cid ?: 0L, curDurMs)
                }
                if (snapViewers != Prefs.showViewers) {
                    items.getOrNull(currentPos)?.let { if (Prefs.showViewers && curCid > 0) loadViewers(it.bvid, curCid) }
                }
                if (snapSponsor != Prefs.sponsorBlock) {
                    if (Prefs.sponsorBlock) {
                        items.getOrNull(currentPos)?.let { if (curCid > 0) loadSponsor(it.bvid, curCid) }
                    } else {
                        sponsorSegs = emptyList()
                    }
                }
            }
        }
        snapshotPrefs()
        if (wasLoggedIn != Api.isLogin()) {
            wasLoggedIn = Api.isLogin()
            items.getOrNull(currentPos)?.let { syncActionState(it) }
        }
    }

    override fun onBackPressed() {
        if (panelVisible) {
            if (panelPage != 0) showPanel(0) else closePanel()
            return
        }
        if (listVisible) {
            super.onBackPressed()
            return
        }
        if (overlayVisible) {
            hideOverlay()
            return
        }
        showList()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}
