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
import android.widget.ProgressBar
import android.widget.TextView
import androidx.media3.common.MediaItem as M3MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.DefaultDashChunkSource
import androidx.media3.exoplayer.source.ConcatenatingMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.Episode
import com.mmo306.mybbtv.net.Api
import com.mmo306.mybbtv.player.DanmakuView
import com.mmo306.mybbtv.player.ManifestDataSource
import com.mmo306.mybbtv.player.MpdBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.IOException

class PlayerActivity : Activity() {

    companion object {
        fun start(ctx: Context, episodes: List<Episode>, index: Int, title: String) {
            val i = Intent(ctx, PlayerActivity::class.java)
            i.putExtra("episodes", Gson().toJson(episodes))
            i.putExtra("index", index)
            i.putExtra("title", title)
            ctx.startActivity(i)
        }

        private val QN_LABEL = mapOf(
            16 to "360P", 32 to "480P", 64 to "720P", 80 to "1080P",
            112 to "1080P+", 116 to "1080P60", 120 to "4K", 125 to "HDR",
            126 to "杜比", 127 to "8K"
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var player: ExoPlayer
    private lateinit var playerView: PlayerView
    private lateinit var danmakuView: DanmakuView
    private lateinit var controls: View
    private lateinit var progress: ProgressBar
    private lateinit var tvPos: TextView
    private lateinit var tvDur: TextView
    private lateinit var tvTitle: TextView
    private lateinit var tvMeta: TextView
    private lateinit var tvHint: TextView
    private lateinit var btnQuality: TextView
    private lateinit var btnSpeed: TextView
    private lateinit var btnDanmaku: TextView
    private lateinit var btnEpisodes: TextView
    private lateinit var btnNext: TextView
    private lateinit var tvLoading: TextView

    private var episodes: List<Episode> = emptyList()
    private var index = 0
    private var videoTitle = ""
    private var qualities: List<Pair<Int, String>> = emptyList()
    private var curQn = 80
    private var speed = 1f
    private var controlsVisible = false
    private var playJob: Job? = null
    private var danmakuJob: Job? = null
    private var danmakuOn = true
    private var dmCid = -1L
    private var dmDurationSec = 0L
    private var triedFallback = false
    private var wasPlaying = false

    private val hideTask = Runnable {
        if (controlsVisible) hideControls()
    }

    private val hintTask = Runnable {
        tvHint.visibility = View.GONE
    }

    private val ticker = object : Runnable {
        override fun run() {
            val dur = player.duration
            if (dur > 0) {
                progress.progress = ((player.currentPosition * 1000) / dur).toInt().coerceIn(0, 1000)
                tvPos.text = formatDuration(player.currentPosition / 1000)
                tvDur.text = "-" + formatDuration(((dur - player.currentPosition) / 1000).coerceAtLeast(0))
            } else {
                progress.progress = 0
                tvPos.text = "0:00"
                tvDur.text = "0:00"
            }
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)

        val type = object : TypeToken<List<Episode>>() {}.type
        episodes = try {
            Gson().fromJson<List<Episode>>(intent.getStringExtra("episodes"), type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        index = intent.getIntExtra("index", 0)
        if (episodes.isNotEmpty()) index = index.coerceIn(0, episodes.size - 1)
        videoTitle = intent.getStringExtra("title") ?: ""

        playerView = findViewById(R.id.playerView)
        danmakuView = findViewById(R.id.danmakuView)
        controls = findViewById(R.id.controlsRoot)
        progress = findViewById(R.id.progress)
        tvPos = findViewById(R.id.tvPos)
        tvDur = findViewById(R.id.tvDur)
        tvTitle = findViewById(R.id.tvTitle)
        tvMeta = findViewById(R.id.tvMeta)
        tvHint = findViewById(R.id.tvHint)
        btnQuality = findViewById(R.id.btnQuality)
        btnSpeed = findViewById(R.id.btnSpeed)
        btnDanmaku = findViewById(R.id.btnDanmaku)
        btnEpisodes = findViewById(R.id.btnEpisodes)
        btnNext = findViewById(R.id.btnNext)
        tvLoading = findViewById(R.id.tvLoading)

        tvTitle.text = videoTitle

        player = ExoPlayer.Builder(this).build()
        playerView.player = player
        playerView.setUseController(false)

        danmakuView.positionProvider = { player.currentPosition }

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> {
                        tvLoading.visibility = View.GONE
                        danmakuView.playing = true
                    }
                    Player.STATE_BUFFERING -> {
                        tvLoading.visibility = View.VISIBLE
                        tvLoading.text = "缓冲中…"
                    }
                    Player.STATE_ENDED -> nextEpisode()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!triedFallback) {
                    triedFallback = true
                    loadEpisode(index, curQn, useDurl = true)
                } else {
                    tvLoading.visibility = View.VISIBLE
                    tvLoading.text = "播放失败：${error.errorCodeName}\n按返回键退出"
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                danmakuView.playing = isPlaying
            }
        })

        btnQuality.setOnClickListener { showQualityDialog() }
        btnSpeed.setOnClickListener { showSpeedDialog() }
        btnDanmaku.setOnClickListener { toggleDanmaku() }
        btnEpisodes.setOnClickListener { showEpisodesDialog() }
        btnNext.setOnClickListener { nextEpisode() }

        val focusListener = View.OnFocusChangeListener { _, _ -> scheduleHide() }
        btnQuality.setOnFocusChangeListener(focusListener)
        btnSpeed.setOnFocusChangeListener(focusListener)
        btnDanmaku.setOnFocusChangeListener(focusListener)
        btnEpisodes.setOnFocusChangeListener(focusListener)
        btnNext.setOnFocusChangeListener(focusListener)

        loadEpisode(index)
    }

    private fun qualityLabel(qn: Int): String {
        qualities.firstOrNull { it.first == qn }?.let { return it.second }
        return QN_LABEL[qn] ?: ("QN" + qn)
    }

    private fun loadEpisode(i: Int, qn: Int = curQn, useDurl: Boolean = false) {
        val ep = episodes.getOrNull(i) ?: return
        index = i
        playJob?.cancel()
        tvLoading.visibility = View.VISIBLE
        tvLoading.text = "加载中…"
        playJob = scope.launch {
            try {
                val data = Api.play(ep, qn, useDurl)
                qualities = data.qualities
                curQn = data.qn
                val usingDash = data.dash != null && !useDurl
                btnQuality.text = qualityLabel(curQn)
                tvMeta.text = qualityLabel(curQn) + " · " + speedLabel()
                tvTitle.text = videoTitle

                val source: MediaSource = if (usingDash) {
                    val mpd = MpdBuilder.build(data.dash!!, curQn, data.durationMs / 1000)
                    buildDashSource(mpd)
                } else {
                    if (data.durl.isEmpty()) throw IOException("无可用播放地址")
                    buildProgressiveSource(data.durl)
                }

                triedFallback = false
                player.setMediaSource(source, true)
                player.prepare()
                player.playWhenReady = true
                player.setPlaybackSpeed(speed)

                danmakuView.clear()
                dmCid = -1L
                dmDurationSec = data.durationMs / 1000
                loadDanmaku(ep.cid, dmDurationSec)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!useDurl && !triedFallback) {
                    triedFallback = true
                    loadEpisode(i, qn, useDurl = true)
                } else {
                    tvLoading.visibility = View.VISIBLE
                    tvLoading.text = "加载失败：${e.message ?: "网络异常"}\n按返回键退出"
                }
            }
        }
    }

    private fun speedLabel(): String = when (speed) {
        0.5f -> "0.5x"
        0.75f -> "0.75x"
        1f -> "1.0x"
        1.25f -> "1.25x"
        1.5f -> "1.5x"
        2f -> "2.0x"
        else -> speed.toString() + "x"
    }

    private fun httpFactory(): DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent(Api.UA)
        .setDefaultRequestProperties(mapOf("Referer" to "https://www.bilibili.com/"))
        .setConnectTimeoutMs(15000)
        .setReadTimeoutMs(15000)
        .setAllowCrossProtocolRedirects(true)

    private fun buildDashSource(mpd: String): MediaSource {
        val http = httpFactory()
        val chunk = DefaultDashChunkSource.Factory(http)
        val manifest = DataSource.Factory { ManifestDataSource(mpd.toByteArray(Charsets.UTF_8)) }
        return DashMediaSource.Factory(chunk, manifest)
            .createMediaSource(M3MediaItem.fromUri("mybbtv://manifest.mpd"))
    }

    private fun buildProgressiveSource(urls: List<String>): MediaSource {
        val http = httpFactory()
        val factory = ProgressiveMediaSource.Factory(http)
        val sources = urls.map { factory.createMediaSource(M3MediaItem.fromUri(it)) }
        return if (sources.size == 1) sources[0] else ConcatenatingMediaSource(*sources.toTypedArray())
    }

    private fun loadDanmaku(cid: Long, durSec: Long) {
        if (cid <= 0 || !danmakuOn || dmCid == cid) return
        dmCid = cid
        danmakuJob?.cancel()
        danmakuJob = scope.launch {
            try {
                val list = Api.danmakuAll(cid, durSec)
                danmakuView.setDanmaku(list)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun toggleDanmaku() {
        danmakuOn = !danmakuOn
        danmakuView.danmakuEnabled = danmakuOn
        btnDanmaku.text = if (danmakuOn) "弹幕 开" else "弹幕 关"
        if (danmakuOn) {
            val ep = episodes.getOrNull(index)
            if (ep != null && danmakuView.isEmpty) {
                dmCid = -1L
                loadDanmaku(ep.cid, dmDurationSec)
            }
        } else {
            danmakuView.clear()
            dmCid = -1L
        }
        scheduleHide()
    }

    private fun showQualityDialog() {
        if (qualities.isEmpty()) return
        val labels = qualities.map { it.second }.toTypedArray()
        var cur = qualities.indexOfFirst { it.first == curQn }
        if (cur < 0) cur = 0
        val dlg = AlertDialog.Builder(this)
            .setTitle("清晰度")
            .setSingleChoiceItems(labels, cur) { d, which ->
                d.dismiss()
                val q = qualities[which].first
                if (q != curQn) {
                    curQn = q
                    loadEpisode(index, q)
                }
            }
            .create()
        dlg.setOnDismissListener { scheduleHide() }
        dlg.show()
    }

    private fun showSpeedDialog() {
        val speeds = floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        val labels = arrayOf("0.5x", "0.75x", "1.0x", "1.25x", "1.5x", "2.0x")
        var cur = speeds.indexOfFirst { it == speed }
        if (cur < 0) cur = 2
        val dlg = AlertDialog.Builder(this)
            .setTitle("播放倍速")
            .setSingleChoiceItems(labels, cur) { d, which ->
                d.dismiss()
                speed = speeds[which]
                player.setPlaybackSpeed(speed)
                btnSpeed.text = "倍速 " + labels[which]
                tvMeta.text = qualityLabel(curQn) + " · " + labels[which]
                scheduleHide()
            }
            .create()
        dlg.setOnDismissListener { scheduleHide() }
        dlg.show()
    }

    private fun showEpisodesDialog() {
        if (episodes.isEmpty()) return
        val titles = episodes.map { (it.index + 1).toString() + ". " + it.title }.toTypedArray()
        val dlg = AlertDialog.Builder(this)
            .setTitle("选集")
            .setItems(titles) { d, which ->
                d.dismiss()
                loadEpisode(which)
            }
            .create()
        dlg.setOnDismissListener { scheduleHide() }
        dlg.show()
    }

    private fun nextEpisode() {
        if (index + 1 < episodes.size) {
            loadEpisode(index + 1)
        } else {
            showHint("已是最后一集")
            showControls()
        }
    }

    private fun togglePlay() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }

    private fun seekBy(deltaMs: Long) {
        val dur = player.duration
        var target = player.currentPosition + deltaMs
        if (target < 0) target = 0
        if (dur > 0 && target > dur) target = dur
        player.seekTo(target)
        val word = if (deltaMs >= 0) "快进 " else "快退 "
        showHint(word + Math.abs(deltaMs) / 1000 + " 秒")
    }

    private fun showHint(text: String) {
        tvHint.text = text
        tvHint.visibility = View.VISIBLE
        handler.removeCallbacks(hintTask)
        handler.postDelayed(hintTask, 1400)
    }

    private fun showControls() {
        controlsVisible = true
        controls.visibility = View.VISIBLE
        btnQuality.requestFocus()
        scheduleHide()
    }

    private fun hideControls() {
        controlsVisible = false
        controls.visibility = View.GONE
        currentFocus?.clearFocus()
        handler.removeCallbacks(hideTask)
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideTask)
        if (controlsVisible) handler.postDelayed(hideTask, 6000)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val k = event.keyCode
            if (!controlsVisible) {
                when (k) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_NUMPAD_ENTER,
                    KeyEvent.KEYCODE_SPACE,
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
                    KeyEvent.KEYCODE_DPAD_UP,
                    KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_MENU -> {
                        showControls()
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
                }
            } else if (k == KeyEvent.KEYCODE_BACK) {
                hideControls()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        super.onPause()
        wasPlaying = player.playWhenReady
        player.pause()
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(hideTask)
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
        if (wasPlaying) player.play()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}
