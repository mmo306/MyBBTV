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
import androidx.recyclerview.widget.RecyclerView
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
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
 * 首页 = 视频列表（右侧）+ 自动播放预览（左侧）。
 * 打开即加载推荐列表并自动播放当前聚焦的视频；按 OK 进入全屏播放。
 */
class HomeActivity : Activity() {

    companion object {
        private val QN_NAME = mapOf(
            127 to "自动", 120 to "4K", 80 to "1080P", 64 to "720P", 32 to "480P", 16 to "360P"
        )
    }

    private data class CachedPlay(val data: PlayData, val cid: Long)

    private lateinit var rvList: RecyclerView
    private lateinit var listAdapter: ListAdapter
    private lateinit var previewPlayerView: androidx.media3.ui.PlayerView
    private lateinit var previewPoster: android.widget.ImageView
    private lateinit var pvLoading: TextView
    private lateinit var pvTitle: TextView
    private lateinit var pvOwner: TextView
    private lateinit var tvListStatus: TextView
    private lateinit var btnAccount: TextView

    private lateinit var player: ExoPlayer
    private val items = ArrayList<VideoItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val playCache = LinkedHashMap<String, CachedPlay>()

    private var freshIdx = 1
    private var loadingMore = false
    private var noMore = false
    private var previewPos = -1
    private var playJob: Job? = null
    private var detailJob: Job? = null
    private var qnPref = 127
    private var usingDurl = false
    private var wasPlaying = false
    private var wasLoggedIn = false
    private var firstFocusDone = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_home)

        qnPref = getSharedPreferences("app", MODE_PRIVATE).getInt("qn", 127)
        wasLoggedIn = Api.isLogin()

        rvList = findViewById(R.id.rvList)
        previewPlayerView = findViewById(R.id.previewPlayer)
        previewPoster = findViewById(R.id.previewPoster)
        pvLoading = findViewById(R.id.pvLoading)
        pvTitle = findViewById(R.id.pvTitle)
        pvOwner = findViewById(R.id.pvOwner)
        tvListStatus = findViewById(R.id.tvListStatus)
        btnAccount = findViewById(R.id.btnAccount)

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
                    Player.STATE_ENDED -> focusNext()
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

        findViewById<TextView>(R.id.btnSearch).setOnClickListener {
            startActivity(Intent(this, SearchActivity::class.java))
        }
        btnAccount.setOnClickListener { onAccountClick() }

        loadFirst()
    }

    private fun loadFirst() {
        tvListStatus.text = "加载中…"
        scope.launch {
            try {
                val list = Api.feedRcmd(freshIdx++)
                if (list.isEmpty()) {
                    tvListStatus.text = "暂无推荐内容"
                    return@launch
                }
                items.addAll(list)
                listAdapter.notifyDataSetChanged()
                tvListStatus.text = ""
                focusItem(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvListStatus.text = "加载失败：${e.message ?: "网络异常"}"
            }
        }
    }

    private fun focusItem(pos: Int) {
        if (pos < 0 || pos >= items.size) return
        rvList.post {
            rvList.scrollToPosition(pos)
            rvList.post {
                val vh = rvList.findViewHolderForAdapterPosition(pos)
                if (vh != null) {
                    vh.itemView.requestFocus()
                } else if (!firstFocusDone) {
                    rvList.postDelayed({ focusItem(pos) }, 200)
                }
            }
        }
    }

    private fun loadMore() {
        if (loadingMore || noMore) return
        loadingMore = true
        scope.launch {
            try {
                val list = Api.feedRcmd(freshIdx++)
                if (list.isEmpty()) {
                    noMore = true
                } else {
                    listAdapter.addAll(list)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                noMore = true
            } finally {
                loadingMore = false
            }
        }
    }

    // ---------------- 预览播放 ----------------

    private fun onItemFocused(pos: Int) {
        if (pos < 0 || pos >= items.size) return
        firstFocusDone = true
        previewPos = pos
        val item = items[pos]
        pvTitle.text = item.title
        pvOwner.text = "@" + item.ownerName.ifBlank { "UP主" }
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
                    data = Api.play(item.bvid, cid, qnPref, forceDurl)
                }
                usingDurl = data.dash == null
                if (items.getOrNull(previewPos)?.bvid == item.bvid && item.cid != cid) {
                    items[previewPos] = item.copy(cid = cid)
                }
                // 只保留最近 3 条缓存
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
                if (!forceDurl) {
                    playPreview(item, true)
                } else {
                    pvLoading.visibility = View.VISIBLE
                    pvLoading.text = "加载失败：${e.message ?: "网络异常"}"
                }
            }
        }
    }

    private fun showPreviewError(error: PlaybackException) {
        pvLoading.visibility = View.VISIBLE
        pvLoading.text = "播放失败：${error.errorCodeName}"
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
                    likeCount = stat.long("like").let { if (it > 0) it else cur.likeCount },
                    replyCount = stat.long("reply").let { if (it > 0) it else cur.replyCount },
                    coinCount = stat.long("coin").let { if (it > 0) it else cur.coinCount },
                    favCount = stat.long("favorite").let { if (it > 0) it else cur.favCount },
                    danmakuCount = stat.long("danmaku").let { if (it > 0) it else cur.danmakuCount },
                    viewCount = stat.long("view").let { if (it > 0) it else cur.viewCount }
                )
                listAdapter.notifyItemChanged(pos)
                if (previewPos == pos) {
                    pvOwner.text = "@" + items[pos].ownerName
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
        FeedActivity.start(this, items, pos.coerceIn(0, items.size - 1), "推荐")
    }

    private fun onAccountClick() {
        if (Api.isLogin()) {
            AlertDialog.Builder(this)
                .setTitle("账号：" + Api.loginName())
                .setItems(arrayOf("搜索视频", "退出登录")) { _, which ->
                    if (which == 0) {
                        startActivity(Intent(this, SearchActivity::class.java))
                    } else {
                        Api.logout()
                        updateAccountLabel()
                    }
                }
                .show()
        } else {
            startActivity(Intent(this, LoginActivity::class.java))
        }
    }

    private fun updateAccountLabel() {
        if (Api.isLogin()) {
            val name = Api.loginName()
            btnAccount.text = if (name.length > 6) name.substring(0, 6) else name.ifBlank { "我的" }
        } else {
            btnAccount.text = "登录"
        }
    }

    private fun showMenu() {
        val logged = Api.isLogin()
        val opts = arrayOf(
            if (logged) "退出登录（${Api.loginName()}）" else "扫码登录 B站 账号",
            "搜索视频",
            "清晰度上限：" + (QN_NAME[qnPref] ?: qnPref.toString()),
            "刷新列表",
            "退出应用"
        )
        AlertDialog.Builder(this)
            .setTitle("更多")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> if (logged) {
                        Api.logout()
                        updateAccountLabel()
                    } else {
                        startActivity(Intent(this, LoginActivity::class.java))
                    }
                    1 -> startActivity(Intent(this, SearchActivity::class.java))
                    2 -> showQnMenu()
                    3 -> refreshList()
                    4 -> finish()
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
            .setTitle("清晰度上限")
            .setSingleChoiceItems(labels, cur) { d, which ->
                d.dismiss()
                qnPref = values[which]
                getSharedPreferences("app", MODE_PRIVATE).edit().putInt("qn", qnPref).apply()
                playCache.clear()
                items.getOrNull(previewPos)?.let { playPreview(it) }
            }
            .show()
    }

    private fun refreshList() {
        playJob?.cancel()
        items.clear()
        listAdapter.notifyDataSetChanged()
        freshIdx = 1
        noMore = false
        loadingMore = false
        previewPos = -1
        playCache.clear()
        player.stop()
        tvListStatus.text = ""
        loadFirst()
    }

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
        player.pause()
    }

    override fun onResume() {
        super.onResume()
        updateAccountLabel()
        if (wasPlaying) player.play()
        if (wasLoggedIn != Api.isLogin()) {
            wasLoggedIn = Api.isLogin()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}
