package com.mmo306.mybbtv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import com.mmo306.mybbtv.R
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
 * 全屏播放（云视听小电视式）：
 * 控件层（标题、进度条、点赞等）默认隐藏，按任意键短暂显示；
 * 菜单键唤起控件并把焦点移到「赞」，上下键在 赞/评/币/藏 间移动；
 * 长按 OK 一键三连；上下键切换视频；返回键回到侧边列表。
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

        fun start(ctx: Context, items: List<VideoItem>? = null, index: Int = 0, title: String = "") {
            val i = Intent(ctx, FeedActivity::class.java)
            if (items != null) i.putExtra(EXTRA_ITEMS, Gson().toJson(items))
            i.putExtra(EXTRA_INDEX, index)
            i.putExtra(EXTRA_TITLE, title)
            ctx.startActivity(i)
        }
    }

    private data class CachedPlay(val data: PlayData, val cid: Long)

    private lateinit var rv: RecyclerView
    private lateinit var tvHint: TextView
    private lateinit var adapter: FeedAdapter
    private lateinit var snap: PagerSnapHelper
    private lateinit var player: ExoPlayer
    private lateinit var lm: LinearLayoutManager

    private val items = ArrayList<VideoItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val playCache = LinkedHashMap<String, CachedPlay>()
    private val preloading = HashSet<String>()

    private var freshIdx = 1
    private var loadingMore = false
    private var noMore = false
    private var currentPos = 0
    private var attachedPos = -1
    private var playJob: Job? = null
    private var dmJob: Job? = null
    private var detailJob: Job? = null
    private var stateJob: Job? = null
    private var qnPref = 127
    private var danmakuOn = true
    private var dmCid = -1L
    private var curDurMs = 0L
    private var usingDurl = false
    private var wasPlaying = false
    private var fromList = false
    private var overlayVisible = false
    private var okLongFired = false
    private var wasLoggedIn = false

    private val ticker = object : Runnable {
        override fun run() {
            val h = activeHolder()
            val dur = player.duration
            if (h != null && dur > 0) {
                h.progress.progress = ((player.currentPosition * 1000) / dur).toInt().coerceIn(0, 1000)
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

        rv = findViewById(R.id.rv)
        tvHint = findViewById(R.id.tvHint)

        val sp = getSharedPreferences("app", MODE_PRIVATE)
        qnPref = sp.getInt("qn", 127)
        danmakuOn = sp.getBoolean("danmaku", true)
        wasLoggedIn = Api.isLogin()

        player = ExoPlayer.Builder(this).build()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                val h = activeHolder() ?: return
                when (state) {
                    Player.STATE_READY -> {
                        h.tvLoading.visibility = View.GONE
                        h.poster.visibility = View.GONE
                    }
                    Player.STATE_BUFFERING -> {
                        h.tvLoading.visibility = View.VISIBLE
                        h.tvLoading.text = "缓冲中…"
                    }
                    Player.STATE_ENDED -> goNext()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!usingDurl) {
                    val h = activeHolder()
                    val it = items.getOrNull(currentPos)
                    if (h != null && it != null) {
                        playItem(it, h, forceDurl = true)
                    } else {
                        showPlayerError(error)
                    }
                } else {
                    showPlayerError(error)
                }
            }
        })

        adapter = FeedAdapter(items, object : FeedAdapter.Listener {
            override fun onAction(kind: Int, pos: Int) {
                handleAction(kind, pos)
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
                val list = Api.feedRcmd(freshIdx++)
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
                showHint("加载失败：${e.message ?: "网络异常"}（菜单键 → 刷新推荐）")
            }
        }
    }

    private fun maybeLoadMore(pos: Int) {
        if (!fromList && pos >= items.size - 3) loadMore()
    }

    private fun loadMore(onDone: (() -> Unit)? = null) {
        if (fromList) {
            onDone?.invoke()
            return
        }
        if (loadingMore || noMore) {
            onDone?.invoke()
            return
        }
        loadingMore = true
        scope.launch {
            try {
                val list = Api.feedRcmd(freshIdx++)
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
        handler.removeCallbacks(hideOverlayTask)
        attachedPos = pos
        currentPos = pos
        holder.danmaku.positionProvider = { player.currentPosition }
        holder.danmaku.danmakuEnabled = danmakuOn
        holder.playerView.player = player
        holder.poster.visibility = View.VISIBLE
        holder.progress.progress = 0
        playItem(item, holder)
        preload(pos + 1)
        maybeLoadMore(pos)
        syncActionState(item)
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
                    val data = Api.play(key, cid, qnPref, false)
                    playCache[key] = CachedPlay(data, cid)
                    while (playCache.size > 3) {
                        val k = playCache.keys.first()
                        playCache.remove(k)
                    }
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
        holder.danmaku.clear()
        holder.tvLoading.visibility = View.VISIBLE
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
                    data = Api.play(item.bvid, cid, qnPref, forceDurl)
                }
                usingDurl = data.dash == null
                curDurMs = data.durationMs
                if (items.getOrNull(currentPos)?.bvid == item.bvid && item.cid != cid) {
                    items[currentPos] = item.copy(cid = cid)
                }
                val source = PlayerSources.build(data)
                player.setMediaSource(source, true)
                player.prepare()
                player.playWhenReady = true
                player.setPlaybackSpeed(1f)
                loadDanmaku(holder, cid, data.durationMs)
                loadDetail(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!forceDurl) {
                    playItem(item, holder, true)
                } else {
                    holder.tvLoading.visibility = View.VISIBLE
                    holder.tvLoading.text = "加载失败：${e.message ?: "网络异常"}\n菜单键 → 刷新推荐"
                }
            }
        }
    }

    private fun showPlayerError(error: PlaybackException) {
        val h = activeHolder() ?: return
        h.tvLoading.visibility = View.VISIBLE
        h.tvLoading.text = "播放失败：${error.errorCodeName}\n上下键切换其他视频"
    }

    // ---------------- 弹幕 / 详情 ----------------

    private fun loadDanmaku(holder: FeedAdapter.VH, cid: Long, durMs: Long) {
        holder.danmaku.clear()
        if (!danmakuOn || cid <= 0L) return
        if (dmCid == cid) return
        dmCid = cid
        dmJob = scope.launch {
            try {
                val list = Api.danmakuAll(cid, durMs / 1000)
                holder.danmaku.setDanmaku(list)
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
                val d = Api.videoDetail(item.bvid)
                applyDetail(pos, item.bvid, d)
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

    // ---------------- 互动（赞/评/币/藏） ----------------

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

    private val folderIds = HashMap<String, Long>()

    private fun refreshActive(bvid: String) {
        val pos = items.indexOfFirst { it.bvid == bvid }
        if (pos < 0) return
        val h = rv.findViewHolderForAdapterPosition(pos) as? FeedAdapter.VH ?: return
        adapter.bindInfo(h, items[pos])
    }

    private fun handleAction(kind: Int, pos: Int) {
        val item = items.getOrNull(pos) ?: return
        if (!Api.isLogin()) {
            showHint("请先登录：按返回键回到列表，右上角可扫码登录")
            return
        }
        if (item.aid <= 0L) {
            showHint("视频信息加载中，请稍候")
            return
        }
        scope.launch {
            try {
                when (kind) {
                    FeedAdapter.ACTION_LIKE -> {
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
                    FeedAdapter.ACTION_REPLY -> showHint("评论功能开发中，可在手机端查看")
                    FeedAdapter.ACTION_COIN -> {
                        if (adapter.coined.contains(item.bvid)) {
                            showHint("已经投过币啦")
                        } else {
                            Api.coin(item.aid)
                            adapter.coined.add(item.bvid)
                            bumpCount(pos, kind, +1)
                            showHint("已投币")
                        }
                    }
                    FeedAdapter.ACTION_FAV -> {
                        val on = !adapter.faved.contains(item.bvid)
                        var fid = folderIds[item.bvid] ?: 0L
                        if (fid <= 0L) {
                            val info = Api.favInfo(item.aid)
                            fid = info.first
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
            FeedAdapter.ACTION_LIKE -> cur.copy(likeCount = (cur.likeCount + delta).coerceAtLeast(0))
            FeedAdapter.ACTION_COIN -> cur.copy(coinCount = (cur.coinCount + delta).coerceAtLeast(0))
            FeedAdapter.ACTION_FAV -> cur.copy(favCount = (cur.favCount + delta).coerceAtLeast(0))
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
                    bumpCount(currentPos, FeedAdapter.ACTION_LIKE, +1)
                }
                if (!adapter.coined.contains(bvid)) {
                    Api.coin(item.aid)
                    adapter.coined.add(bvid)
                    bumpCount(currentPos, FeedAdapter.ACTION_COIN, +1)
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
                        bumpCount(currentPos, FeedAdapter.ACTION_FAV, +1)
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

    // ---------------- 控件层显示/隐藏 ----------------

    private fun isActionFocused(): Boolean {
        val f = currentFocus ?: return false
        val id = f.id
        return id == R.id.btnLike || id == R.id.btnReply || id == R.id.btnCoin || id == R.id.btnFav
    }

    private fun showOverlay(focusAction: Boolean) {
        val h = activeHolder() ?: return
        h.overlay.visibility = View.VISIBLE
        overlayVisible = true
        if (focusAction) {
            h.btnLike.requestFocus()
            scheduleHideOverlay()
        } else {
            scheduleHideOverlay()
        }
    }

    private fun hideOverlay() {
        handler.removeCallbacks(hideOverlayTask)
        val h = activeHolder()
        if (h != null) {
            h.overlay.visibility = View.GONE
            if (isActionFocused()) currentFocus?.clearFocus()
        }
        overlayVisible = false
    }

    private fun scheduleHideOverlay() {
        handler.removeCallbacks(hideOverlayTask)
        if (overlayVisible) handler.postDelayed(hideOverlayTask, 4500)
    }

    // ---------------- 提示与菜单 ----------------

    private fun togglePlay() {
        if (player.isPlaying) {
            player.pause()
            showHint("已暂停")
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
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

    private fun showMenu() {
        val logged = Api.isLogin()
        val opts = arrayOf(
            if (logged) "退出登录（${Api.loginName()}）" else "扫码登录 B站 账号",
            "搜索视频",
            "清晰度上限：" + (QN_NAME[qnPref] ?: qnPref.toString()),
            "弹幕：" + (if (danmakuOn) "开" else "关"),
            "刷新推荐",
            "退出应用"
        )
        AlertDialog.Builder(this)
            .setTitle("更多")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> if (logged) {
                        Api.logout()
                        showHint("已退出登录")
                    } else {
                        startActivity(Intent(this, LoginActivity::class.java))
                    }
                    1 -> startActivity(Intent(this, SearchActivity::class.java))
                    2 -> showQnMenu()
                    3 -> {
                        danmakuOn = !danmakuOn
                        getSharedPreferences("app", MODE_PRIVATE).edit().putBoolean("danmaku", danmakuOn).apply()
                        val h = activeHolder()
                        if (h != null) {
                            h.danmaku.danmakuEnabled = danmakuOn
                            if (!danmakuOn) h.danmaku.clear()
                        }
                        dmCid = -1L
                        if (danmakuOn && h != null) loadDanmaku(h, items.getOrNull(currentPos)?.cid ?: 0L, curDurMs)
                        showHint("弹幕已" + (if (danmakuOn) "开启" else "关闭"))
                    }
                    4 -> refreshFeed()
                    5 -> finish()
                }
            }
            .show()
    }

    private fun showQnMenu() {
        val values = intArrayOf(127, 120, 80, 64, 32, 16)
        val labels = values.map { QN_NAME[it] ?: it.toString() }.toTypedArray()
        var cur = values.indexOfFirst { it == qnPref }
        if (cur < 0) cur = 0
        AlertDialog.Builder(this)
            .setTitle("清晰度上限（受账号会员状态限制）")
            .setSingleChoiceItems(labels, cur) { d, which ->
                d.dismiss()
                qnPref = values[which]
                getSharedPreferences("app", MODE_PRIVATE).edit().putInt("qn", qnPref).apply()
                playCache.clear()
                showHint("清晰度上限：" + labels[which])
                val it = items.getOrNull(currentPos)
                val h = activeHolder()
                if (it != null && h != null) playItem(it, h)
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
        playCache.clear()
        player.stop()
        loadFirst()
    }

    // ---------------- 按键 ----------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val k = event.keyCode
        if (event.action == KeyEvent.ACTION_UP) {
            if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER || k == KeyEvent.KEYCODE_SPACE) {
                handler.removeCallbacks(longPressTask)
                if (!overlayVisible && !okLongFired) {
                    togglePlay()
                }
                okLongFired = false
                if (!overlayVisible) return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (overlayVisible) {
                when (k) {
                    KeyEvent.KEYCODE_BACK -> {
                        hideOverlay()
                        return true
                    }
                    KeyEvent.KEYCODE_MENU -> {
                        hideOverlay()
                        return true
                    }
                }
                if (isActionFocused()) {
                    scheduleHideOverlay()
                    return super.dispatchKeyEvent(event)
                }
                when (k) {
                    KeyEvent.KEYCODE_DPAD_UP -> {
                        goPrev()
                        return true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                        goNext()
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
                    showOverlay(false)
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    seekBy(10000)
                    showOverlay(false)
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
                    finish()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // ---------------- 生命周期 ----------------

    override fun onPause() {
        super.onPause()
        wasPlaying = player.playWhenReady
        player.pause()
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(longPressTask)
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
        if (wasPlaying) player.play()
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
