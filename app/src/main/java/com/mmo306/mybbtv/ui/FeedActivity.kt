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
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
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
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.PlayData
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.net.Api
import com.mmo306.mybbtv.net.arr
import com.mmo306.mybbtv.net.int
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
 * 全屏播放（云视听小电视式）：控件层默认隐藏，菜单键/暂停时显示。
 */
class FeedActivity : Activity() {

    companion object {
        private const val EXTRA_ITEMS = "items"
        private const val EXTRA_INDEX = "index"
        private const val EXTRA_TITLE = "title"

        private val QN_NAME = mapOf(
            127 to "自动", 126 to "杜比", 125 to "HDR", 120 to "4K", 116 to "1080P60",
            112 to "1080P+", 80 to "1080P", 64 to "720P", 32 to "480P", 16 to "360P"
        )
        private val QN_DESC = mapOf(
            127 to "自动", 120 to "4K 超清", 80 to "1080P 高清", 64 to "720P 高清",
            32 to "480P 清晰", 16 to "360P 流畅"
        )
        private val PLAY_MODES = arrayOf("自动连播", "单集循环", "列表循环", "播完暂停", "播完退出")

        fun start(ctx: Context, items: List<VideoItem>? = null, index: Int = 0, title: String = "") {
            val i = Intent(ctx, FeedActivity::class.java)
            if (items != null) i.putExtra(EXTRA_ITEMS, Gson().toJson(items))
            i.putExtra(EXTRA_INDEX, index)
            i.putExtra(EXTRA_TITLE, title)
            ctx.startActivity(i)
        }
    }

    private data class CachedPlay(val data: PlayData, val cid: Long)

    private lateinit var root: FrameLayout
    private lateinit var rv: RecyclerView
    private lateinit var tvHint: TextView
    private lateinit var adapter: FeedAdapter
    private lateinit var snap: PagerSnapHelper
    private lateinit var player: ExoPlayer
    private lateinit var lm: LinearLayoutManager
    private lateinit var panel: LinearLayout

    private val items = ArrayList<VideoItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val playCache = LinkedHashMap<String, CachedPlay>()
    private val preloading = HashSet<String>()
    private val folderIds = HashMap<String, Long>()
    private val upCache = HashMap<Long, List<VideoItem>>()

    private var freshIdx = 1
    private var loadingMore = false
    private var noMore = false
    private var currentPos = 0
    private var attachedPos = -1
    private var playJob: Job? = null
    private var dmJob: Job? = null
    private var detailJob: Job? = null
    private var stateJob: Job? = null
    private var upJob: Job? = null
    private var subJob: Job? = null
    private var subs: List<Triple<Float, Float, String>> = emptyList()
    private var curCid = 0L
    private var snapSubtitle = false
    private var relateJob: Job? = null
    private var dmCid = -1L
    private var curDurMs = 0L
    private var usingDurl = false
    private var wasPlaying = false
    private var fromList = false
    private var overlayVisible = false
    private var panelVisible = false
    private var panelPage = 0
    private var okLongFired = false
    private var wasLoggedIn = false
    private var speed = 1f

    // 设置快照（用于从设置页返回时比对）
    private var snapQn = -1
    private var snapLine = -1
    private var snapCodec = -1
    private var snapArea = -1
    private var snapColor = false
    private var snapSize = -1
    private var snapFill = false
    private var snapDanmaku = false
    private var snapOpacity = -1
    private var snapBlock = ""
    private var snapProgress = false

    private val ticker = object : Runnable {
        override fun run() {
            val h = activeHolder()
            val dur = player.duration
            if (h != null) {
                if (dur > 0) {
                    val p = ((player.currentPosition * 1000) / dur).toInt().coerceIn(0, 1000)
                    h.seekBar.progress = p
                    h.progressAlways.progress = p
                    h.tvTime.text = formatDuration(player.currentPosition / 1000) + " / " + formatDuration(dur / 1000)
                }
                h.btnPlayIcon.text = if (player.isPlaying) "❚❚" else "▶"
                updateSubtitle(h)
            }
            handler.postDelayed(this, 500)
        }
    }

    private val hintTask = Runnable { tvHint.visibility = View.GONE }
    private val hideOverlayTask = Runnable { hideOverlay() }
    private val longPressTask = Runnable {
        okLongFired = true
        tripleAll()
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_feed)

        root = findViewById(R.id.root)
        rv = findViewById(R.id.rv)
        tvHint = findViewById(R.id.tvHint)
        wasLoggedIn = Api.isLogin()

        player = PlayerSources.newPlayer(this)
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                val h = activeHolder() ?: return
                when (state) {
                    Player.STATE_READY -> {
                        h.tvLoadingBox.visibility = View.GONE
                        h.poster.visibility = View.GONE
                        if (overlayVisible) scheduleHideOverlay()
                    }
                    Player.STATE_BUFFERING -> {
                        h.tvLoadingBox.visibility = View.VISIBLE
                        h.tvLoading.text = "缓冲中…"
                    }
                    Player.STATE_ENDED -> handleEnded()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    scheduleHideOverlay()
                } else if (player.playbackState == Player.STATE_READY && attachedPos >= 0) {
                    // 暂停（任意方式）时显示控件层
                    showOverlay(false)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!usingDurl) {
                    val h = activeHolder()
                    val it = items.getOrNull(currentPos)
                    if (h != null && it != null) playItem(it, h, forceDurl = true) else showPlayerError(error)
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

            override fun onTogglePlay() {
                togglePlay()
            }
        })

        lm = LinearLayoutManager(this)
        rv.layoutManager = lm
        rv.adapter = adapter
        rv.itemAnimator = null
        rv.setHasFixedSize(true)
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        snap = PagerSnapHelper()
        snap.attachToRecyclerView(rv)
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

        buildPanel()

        val extra = intent.getStringExtra(EXTRA_ITEMS)
        if (extra != null) {
            fromList = true
            try {
                val type = object : TypeToken<List<VideoItem>>() {}.type
                val list: List<VideoItem> = Gson().fromJson(extra, type) ?: emptyList()
                items.addAll(list)
            } catch (_: Exception) {
            }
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
            loadFirst()
        }
    }

    // ---------------- 数据加载 ----------------

    private fun loadFirst() {
        scope.launch {
            try {
                val list = Api.feedRcmd(freshIdx++, Prefs.pageSize)
                if (list.isEmpty()) {
                    showHint("推荐为空，按菜单键刷新")
                    return@launch
                }
                val start = items.size
                items.addAll(list)
                adapter.notifyItemRangeInserted(start, list.size)
                rv.post {
                    rv.scrollToPosition(0)
                    rv.post { onPageSettled(0) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showHint("加载失败：${e.message ?: "网络异常"}")
            }
        }
    }

    private fun maybeLoadMore(pos: Int) {
        if (!fromList && pos >= items.size - 3) loadMore()
    }

    private fun loadMore(onDone: (() -> Unit)? = null) {
        if (fromList || loadingMore || noMore) {
            onDone?.invoke()
            return
        }
        loadingMore = true
        scope.launch {
            try {
                val list = Api.feedRcmd(freshIdx++, Prefs.pageSize)
                if (list.isEmpty()) {
                    noMore = true
                } else {
                    val start = items.size
                    items.addAll(list)
                    adapter.notifyItemRangeInserted(start, list.size)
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

    private fun handleEnded() {
        when (Prefs.playMode) {
            0 -> goNext()
            1 -> {
                player.seekTo(0)
                player.play()
            }
            2 -> {
                if (currentPos + 1 < items.size) goNext()
                else if (items.isNotEmpty()) rv.smoothScrollToPosition(0)
            }
            3 -> {
                showOverlay(false)
                showHint("播放结束")
            }
            else -> finish()
        }
    }

    // ---------------- 页面切换 ----------------

    private fun snapPosition(): Int {
        val v = snap.findSnapView(lm) ?: return -1
        return rv.getChildAdapterPosition(v)
    }

    private fun activeHolder(): FeedAdapter.VH? {
        if (attachedPos < 0) return null
        return rv.findViewHolderForAdapterPosition(attachedPos) as? FeedAdapter.VH
    }

    private fun onPageSettled(pos: Int) {
        val item = items.getOrNull(pos) ?: return
        val holder = rv.findViewHolderForAdapterPosition(pos) as? FeedAdapter.VH
        if (holder == null) {
            rv.postDelayed({ if (attachedPos != pos) onPageSettled(pos) }, 150)
            return
        }
        if (attachedPos == pos && holder.playerView.player === player && player.mediaItemCount > 0) {
            currentPos = pos
            return
        }
        if (attachedPos >= 0 && attachedPos != pos) {
            (rv.findViewHolderForAdapterPosition(attachedPos) as? FeedAdapter.VH)?.let {
                it.playerView.player = null
                it.danmaku.clear()
                it.overlay.visibility = View.GONE
            }
            player.pause()
        }
        overlayVisible = false
        if (panelVisible) closePanel(false)
        handler.removeCallbacks(hideOverlayTask)
        attachedPos = pos
        currentPos = pos
        applyViewConfig(holder)
        holder.danmaku.positionProvider = { player.currentPosition }
        holder.playerView.setUseController(false)
        holder.playerView.player = player
        holder.poster.visibility = View.VISIBLE
        holder.seekBar.progress = 0
        holder.progressAlways.progress = 0
        syncAdapterState()
        adapter.bindInfo(holder, item)
        playItem(item, holder)
        preload(pos + 1)
        maybeLoadMore(pos)
        syncActionState(item)
        loadUpVideos(holder, item)
    }

    private fun applyViewConfig(holder: FeedAdapter.VH) {
        holder.danmaku.areaRatio = Prefs.danmakuArea / 100f
        holder.danmaku.colorful = Prefs.danmakuColor
        holder.danmaku.opacity = Prefs.danmakuOpacity / 100f
        holder.danmaku.blockWords = Prefs.danmakuBlock
        holder.danmaku.setTextSizeSp(Prefs.danmakuTextSp())
        holder.danmaku.danmakuEnabled = Prefs.danmakuOn
        holder.playerView.resizeMode =
            if (Prefs.fillScreen) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        holder.progressAlways.visibility = if (Prefs.alwaysProgress) View.VISIBLE else View.GONE
    }

    private fun goNext() {
        val target = currentPos + 1
        if (target < items.size) {
            rv.smoothScrollToPosition(target)
        } else if (!fromList) {
            loadMore {
                rv.post {
                    if (target < items.size) rv.smoothScrollToPosition(target)
                }
            }
        }
    }

    private fun goPrev() {
        if (currentPos > 0) rv.smoothScrollToPosition(currentPos - 1)
    }

    // ---------------- 播放 ----------------

    private fun preload(pos: Int) {
        val item = items.getOrNull(pos) ?: return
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

    private fun playItem(item: VideoItem, holder: FeedAdapter.VH, forceDurl: Boolean = false) {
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
                curDurMs = data.durationMs
                curCid = cid
                if (items.getOrNull(currentPos)?.bvid == item.bvid && item.cid != cid) {
                    items[currentPos] = item.copy(cid = cid)
                }
                player.setMediaSource(PlayerSources.build(data, Prefs.line == 1), true)
                player.prepare()
                player.playWhenReady = true
                player.setPlaybackSpeed(speed)
                loadDanmaku(holder, cid, data.durationMs)
                loadSubtitles(holder, item, cid)
                loadDetail(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!forceDurl) {
                    playItem(item, holder, true)
                } else {
                    holder.tvLoadingBox.visibility = View.VISIBLE
                    holder.tvLoading.text = "加载失败：${e.message ?: "网络异常"}"
                }
            }
        }
    }

    private fun showPlayerError(error: PlaybackException) {
        val h = activeHolder() ?: return
        h.tvLoadingBox.visibility = View.VISIBLE
        h.tvLoading.text = "播放失败：${error.errorCodeName}"
    }

    // ---------------- 弹幕 / 详情 / UP 主视频 ----------------

    private fun loadDanmaku(holder: FeedAdapter.VH, cid: Long, durMs: Long) {
        holder.danmaku.clear()
        if (!Prefs.danmakuOn || cid <= 0L) return
        if (dmCid == cid) return
        dmCid = cid
        dmJob = scope.launch {
            try {
                holder.danmaku.setDanmaku(Api.danmakuAll(cid, durMs / 1000))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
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
        if (!Prefs.subtitleOn || subs.isEmpty()) {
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
        val h = rv.findViewHolderForAdapterPosition(pos) as? FeedAdapter.VH ?: return
        adapter.bindInfo(h, upd)
    }

    private fun loadUpVideos(holder: FeedAdapter.VH, item: VideoItem) {
        upJob?.cancel()
        if (item.ownerMid > 0L) {
            fetchUp(holder, item.bvid, item.ownerMid)
        } else {
            holder.relatedAdapter.setAll(emptyList(), item.bvid)
            holder.rvRelated.visibility = View.GONE
            holder.upHeader.visibility = View.GONE
            upJob = scope.launch {
                try {
                    val d = Api.videoDetail(item.bvid)
                    val mid = d.obj("owner").long("mid")
                    val pos = items.indexOfFirst { it.bvid == item.bvid }
                    if (pos >= 0 && mid > 0L) items[pos] = items[pos].copy(ownerMid = mid)
                    if (mid > 0L && items.getOrNull(currentPos)?.bvid == item.bvid) {
                        fetchUp(holder, item.bvid, mid)
                    } else if (items.getOrNull(currentPos)?.bvid == item.bvid) {
                        fallbackRelated(holder, item.bvid)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (items.getOrNull(currentPos)?.bvid == item.bvid) fallbackRelated(holder, item.bvid)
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
                setStrip(holder, bvid, list, isUp = true)
            } else {
                // 风控导致 UP 主投稿不可用 → 回落到相关推荐
                fallbackRelated(holder, bvid)
            }
        }
    }

    private fun setStrip(holder: FeedAdapter.VH, bvid: String, list: List<VideoItem>, isUp: Boolean = true) {
        if (list.isEmpty()) {
            holder.relatedAdapter.setAll(emptyList(), bvid)
            holder.rvRelated.visibility = View.GONE
            holder.upHeader.visibility = View.GONE
            return
        }
        holder.relatedAdapter.setAll(list, bvid)
        holder.rvRelated.visibility = View.VISIBLE
        holder.upHeader.visibility = View.VISIBLE
        if (isUp) {
            val idx = holder.relatedAdapter.currentIndex()
            holder.tvUpTag.text = "≡ 最新"
            holder.tvUpTitle.text = "Ta的作品 (" + (if (idx >= 0) idx + 1 else 1) + "/" + list.size + ")"
        } else {
            holder.tvUpTag.text = "≡ 推荐"
            holder.tvUpTitle.text = "相关推荐"
        }
    }

    /** UP 主投稿接口被风控时，回落到相关推荐 */
    private fun fallbackRelated(holder: FeedAdapter.VH, bvid: String) {
        relateJob?.cancel()
        relateJob = scope.launch {
            val list = try {
                Api.related(bvid).filter { it.bvid.isNotEmpty() && it.bvid != bvid }.take(30)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (items.getOrNull(currentPos)?.bvid == bvid) setStrip(holder, bvid, list, isUp = false)
        }
    }

    // ---------------- 互动 ----------------

    private fun syncActionState(item: VideoItem) {
        stateJob?.cancel()
        if (!Api.isLogin() || item.aid <= 0L) return
        val bvid = item.bvid
        val aid = item.aid
        stateJob = scope.launch {
            try {
                if (Api.hasLike(aid)) adapter.liked.add(bvid)
                if (Api.coinCount(aid) > 0) adapter.coined.add(bvid)
                val (fid, faved) = Api.favInfo(aid)
                if (faved) adapter.faved.add(bvid)
                if (fid > 0L) folderIds[bvid] = fid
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
            FeedAdapter.A_EPISODES -> {
                showEpisodesMenu()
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
                rv.post { rv.smoothScrollToPosition(insertAt) }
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
            try {
                when (kind) {
                    FeedAdapter.A_FOLLOW -> {
                        var mid = item.ownerMid
                        if (mid <= 0L) {
                            val d = Api.videoDetail(item.bvid)
                            mid = d.obj("owner").long("mid")
                            if (mid > 0L) items[pos] = item.copy(ownerMid = mid)
                        }
                        if (mid <= 0L) throw IOException("UP主信息获取失败")
                        Api.follow(mid)
                        adapter.followed.add(item.bvid)
                        showHint("已追更 " + items[pos].ownerName)
                    }
                    FeedAdapter.A_LIKE -> {
                        val on = !adapter.liked.contains(item.bvid)
                        Api.like(item.aid, on)
                        if (on) {
                            adapter.liked.add(item.bvid)
                            bumpCount(pos, kind, +1)
                        } else {
                            adapter.liked.remove(item.bvid)
                            bumpCount(pos, kind, -1)
                        }
                        showHint(if (on) "已点赞" else "已取消点赞")
                    }
                    FeedAdapter.A_DISLIKE -> {
                        val on = !adapter.disliked.contains(item.bvid)
                        if (on) adapter.disliked.add(item.bvid) else adapter.disliked.remove(item.bvid)
                        showHint(if (on) "已点踩" else "已取消点踩")
                        scope.launch {
                            try {
                                Api.dislike(item.aid, on)
                            } catch (_: Exception) {
                            }
                        }
                    }
                    FeedAdapter.A_COIN -> {
                        if (adapter.coined.contains(item.bvid)) {
                            showHint("已经投过币啦")
                        } else {
                            Api.coin(item.aid)
                            adapter.coined.add(item.bvid)
                            bumpCount(pos, kind, +1)
                            showHint("已投币")
                        }
                    }
                    FeedAdapter.A_FAV -> {
                        val on = !adapter.faved.contains(item.bvid)
                        var fid = folderIds[item.bvid] ?: 0L
                        if (fid <= 0L) {
                            fid = Api.favInfo(item.aid).first
                            if (fid > 0L) folderIds[item.bvid] = fid
                        }
                        if (fid <= 0L) throw IOException("未找到默认收藏夹")
                        Api.fav(item.aid, fid, on)
                        if (on) {
                            adapter.faved.add(item.bvid)
                            bumpCount(pos, kind, +1)
                            showHint("已收藏")
                        } else {
                            adapter.faved.remove(item.bvid)
                            bumpCount(pos, kind, -1)
                            showHint("已取消收藏")
                        }
                    }
                }
                refreshActive(item.bvid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showHint(e.message ?: "操作失败")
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

    private fun tripleAll() {
        val item = items.getOrNull(currentPos) ?: return
        if (!Api.isLogin()) {
            showHint("登录后可长按 OK 一键三连")
            return
        }
        if (item.aid <= 0L) return
        scope.launch {
            try {
                val bvid = item.bvid
                if (!adapter.liked.contains(bvid)) {
                    Api.like(item.aid, true)
                    adapter.liked.add(bvid)
                    bumpCount(currentPos, FeedAdapter.A_LIKE, +1)
                }
                if (!adapter.coined.contains(bvid)) {
                    Api.coin(item.aid)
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
        if (focusAction) h.btnLike.requestFocus()
        scheduleHideOverlay()
    }

    private fun hideOverlay() {
        handler.removeCallbacks(hideOverlayTask)
        if (panelVisible) closePanel(false)
        val h = activeHolder()
        if (h != null) {
            h.overlay.visibility = View.GONE
            if (isControlFocused()) currentFocus?.clearFocus()
        }
        overlayVisible = false
    }

    private fun scheduleHideOverlay() {
        handler.removeCallbacks(hideOverlayTask)
        if (overlayVisible && !panelVisible && player.isPlaying) {
            handler.postDelayed(hideOverlayTask, 5000)
        }
    }

    private fun togglePlay() {
        if (player.isPlaying) {
            player.pause()
            showOverlay(false)
            showHint("已暂停")
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
            scheduleHideOverlay()
            showHint("继续播放")
        }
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

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildPanel() {
        panel = LinearLayout(this)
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
        val colors = resources.getColorStateList(R.color.panel_text)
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
            if (it != null && h != null) playItem(it, h)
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
            if (it != null && h != null) playItem(it, h)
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
                        activeHolder()?.let { h -> playItem(items[currentPos], h) }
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
                if (which != currentPos) rv.smoothScrollToPosition(which)
            }
            .show()
    }

    private fun refreshFeed() {
        playJob?.cancel()
        items.clear()
        adapter.notifyDataSetChanged()
        freshIdx = 1
        noMore = false
        loadingMore = false
        attachedPos = -1
        currentPos = 0
        overlayVisible = false
        if (panelVisible) closePanel(false)
        playCache.clear()
        player.stop()
        loadFirst()
    }

    // ---------------- 按键 ----------------

    private fun isOkKey(k: Int): Boolean {
        return k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER ||
            k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_SPACE
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val k = event.keyCode
        if (event.action == KeyEvent.ACTION_UP) {
            if (isOkKey(k)) {
                if (panelVisible) return super.dispatchKeyEvent(event)
                handler.removeCallbacks(longPressTask)
                if (!overlayVisible) {
                    if (!okLongFired) togglePlay()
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
            // 设置面板打开时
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
            if (overlayVisible) {
                if (k == KeyEvent.KEYCODE_BACK) {
                    finish()
                    return true
                }
                if (k == KeyEvent.KEYCODE_MENU) {
                    hideOverlay()
                    return true
                }
                if (isControlFocused()) {
                    scheduleHideOverlay()
                    return super.dispatchKeyEvent(event)
                }
                when {
                    isOkKey(k) -> {
                        togglePlay()
                        return true
                    }
                    k == KeyEvent.KEYCODE_DPAD_UP -> {
                        goPrev()
                        return true
                    }
                    k == KeyEvent.KEYCODE_DPAD_DOWN -> {
                        goNext()
                        return true
                    }
                    k == KeyEvent.KEYCODE_DPAD_LEFT -> {
                        seekBy(-10000)
                        return true
                    }
                    k == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        seekBy(10000)
                        return true
                    }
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
                    if (event.repeatCount == 0) {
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
                    showOverlay(false)
                    showHint("再按返回键退出全屏")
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
        snapArea = Prefs.danmakuArea
        snapColor = Prefs.danmakuColor
        snapSize = Prefs.danmakuSize
        snapFill = Prefs.fillScreen
        snapDanmaku = Prefs.danmakuOn
        snapOpacity = Prefs.danmakuOpacity
        snapBlock = Prefs.danmakuBlock
        snapProgress = Prefs.alwaysProgress
        snapSubtitle = Prefs.subtitleOn
    }

    override fun onPause() {
        super.onPause()
        wasPlaying = player.playWhenReady
        player.pause()
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(longPressTask)
        snapshotPrefs()
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
        if (wasPlaying) player.play()
        val h = activeHolder()
        if (h != null) {
            applyViewConfig(h)
            syncAdapterState()
            items.getOrNull(currentPos)?.let { adapter.bindInfo(h, it) }
            val reload = snapQn != Prefs.qn || snapLine != Prefs.line || snapCodec != Prefs.preferCodec
            if (reload) {
                playCache.clear()
                items.getOrNull(currentPos)?.let { playItem(it, h) }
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
            }
        }
        snapshotPrefs()
        if (wasLoggedIn != Api.isLogin()) {
            wasLoggedIn = Api.isLogin()
            items.getOrNull(currentPos)?.let { syncActionState(it) }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}
