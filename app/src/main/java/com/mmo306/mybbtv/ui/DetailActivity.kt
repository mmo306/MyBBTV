package com.mmo306.mybbtv.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.formatCount
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.Episode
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DetailActivity : Activity() {

    companion object {
        private const val EXTRA_ITEM = "item"
        fun start(ctx: Context, item: VideoItem) {
            val i = Intent(ctx, DetailActivity::class.java)
            i.putExtra(EXTRA_ITEM, Gson().toJson(item))
            ctx.startActivity(i)
        }
    }

    private lateinit var item: VideoItem
    private val episodes = ArrayList<Episode>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var seasonType = 1

    private lateinit var tvTitle: TextView
    private lateinit var tvMeta: TextView
    private lateinit var tvDesc: TextView
    private lateinit var cover: ImageView
    private lateinit var btnPlay: TextView
    private lateinit var epHeader: TextView
    private lateinit var rvEpisodes: RecyclerView
    private lateinit var relHeader: TextView
    private lateinit var rvRelated: RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)

        item = try {
            Gson().fromJson(intent.getStringExtra(EXTRA_ITEM), VideoItem::class.java) ?: VideoItem()
        } catch (_: Exception) {
            VideoItem()
        }

        tvTitle = findViewById(R.id.title)
        tvMeta = findViewById(R.id.meta)
        tvDesc = findViewById(R.id.desc)
        cover = findViewById(R.id.cover)
        btnPlay = findViewById(R.id.btnPlay)
        epHeader = findViewById(R.id.epHeader)
        rvEpisodes = findViewById(R.id.rvEpisodes)
        relHeader = findViewById(R.id.relHeader)
        rvRelated = findViewById(R.id.rvRelated)

        tvTitle.text = item.title
        tvMeta.text = item.subtitle
        cover.load(coverUrl(item.cover, "@960w_540h_1c"))

        epHeader.visibility = View.GONE
        rvEpisodes.visibility = View.GONE
        relHeader.visibility = View.GONE
        rvRelated.visibility = View.GONE
        rvEpisodes.isNestedScrollingEnabled = false
        rvRelated.isNestedScrollingEnabled = false

        btnPlay.setOnClickListener { playEpisode(0) }
        btnPlay.setOnFocusChangeListener { v, focused ->
            val s = if (focused) 1.05f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        }

        scope.launch {
            try {
                if (item.kind == 1) loadPgc() else loadUgc()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvDesc.text = "加载失败：${e.message ?: "网络异常"}"
            }
        }
    }

    private suspend fun loadUgc() {
        val d = Api.videoView(item.bvid)
        val title = d.str("title").ifEmpty { item.title }
        val owner = d.obj("owner").str("name")
        val viewCount = d.obj("stat").long("view")
        val duration = d.long("duration")
        val bvid = d.str("bvid").ifEmpty { item.bvid }
        val aid = d.long("aid")

        val metaParts = ArrayList<String>()
        if (owner.isNotBlank()) metaParts.add(owner)
        if (viewCount > 0) metaParts.add(formatCount(viewCount) + "播放")
        if (duration > 0) metaParts.add(formatDuration(duration))

        tvTitle.text = title
        tvMeta.text = metaParts.joinToString(" · ")
        tvDesc.text = d.str("desc").ifBlank { "暂无简介" }
        cover.load(coverUrl(d.str("pic").ifEmpty { item.cover }, "@960w_540h_1c"))
        btnPlay.text = "▶  立即播放"

        episodes.clear()
        val pages = d.arr("pages").objects()
        if (pages.size > 1) {
            pages.forEachIndexed { i, p ->
                episodes.add(
                    Episode(
                        index = i,
                        title = "P" + p.int("page").toString() + "  " + p.str("part"),
                        cid = p.long("cid"),
                        bvid = bvid,
                        aid = aid,
                        epId = 0,
                        cover = d.str("pic"),
                        durationSec = p.long("duration")
                    )
                )
            }
        } else {
            val cid = pages.firstOrNull()?.long("cid") ?: item.cid
            episodes.add(Episode(0, title, cid, bvid, aid, 0, d.str("pic"), duration))
        }
        if (episodes.size > 1) showEpisodes()

        val rel = try {
            Api.related(bvid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val filtered = rel.filter { it.bvid.isNotBlank() && it.bvid != bvid }
        if (filtered.isNotEmpty()) showRelated(filtered)
    }

    private suspend fun loadPgc() {
        val r = Api.pgcSeason(item.seasonId)
        val title = r.str("title").ifEmpty { item.title }
        val score = r.obj("rating").str("score")
        val views = r.obj("stat").long("views")
        val st = r.int("type")
        seasonType = when {
            st > 0 -> st
            item.seasonType > 0 -> item.seasonType
            else -> 1
        }

        val metaParts = ArrayList<String>()
        if (score.isNotBlank() && score != "0.0") metaParts.add("评分 $score")
        if (views > 0) metaParts.add(formatCount(views) + "播放")
        if (r.str("subtitle").isNotBlank()) metaParts.add(r.str("subtitle"))

        tvTitle.text = title
        tvMeta.text = metaParts.joinToString(" · ")
        tvDesc.text = r.str("evaluate").ifBlank { "暂无简介" }
        cover.load(coverUrl(r.str("cover").ifEmpty { item.cover }, "@960w_540h_1c"))
        btnPlay.text = "▶  立即播放"

        episodes.clear()
        var idx = 0
        fun addEp(e: JsonObject) {
            episodes.add(
                Episode(
                    index = idx++,
                    title = epLabel(e),
                    cid = e.long("cid"),
                    bvid = e.str("bvid"),
                    aid = e.long("aid"),
                    epId = e.long("ep_id"),
                    cover = e.str("cover"),
                    durationSec = e.long("duration") / 1000
                )
            )
        }
        r.arr("episodes").objects().forEach { addEp(it) }
        r.arr("section").objects().forEach { s ->
            s.arr("episodes").objects().forEach { addEp(it) }
        }
        if (episodes.isNotEmpty()) showEpisodes()

        val rel = try {
            Api.pgcIndex(seasonType, 1)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        val filtered = rel.filter { it.seasonId != item.seasonId }
        if (filtered.isNotEmpty()) showRelated(filtered)
    }

    private fun epLabel(e: JsonObject): String {
        val t = e.str("title")
        val lt = e.str("long_title")
        val name = if (lt.isNotBlank()) "$t  $lt" else t
        return name.ifBlank { "正片" }
    }

    private fun showEpisodes() {
        epHeader.visibility = View.VISIBLE
        epHeader.text = if (item.kind == 1) "选集 (${episodes.size})" else "分P (${episodes.size})"
        rvEpisodes.visibility = View.VISIBLE
        rvEpisodes.layoutManager = GridLayoutManager(this, 5)
        rvEpisodes.adapter = EpisodeAdapter(episodes) { i -> playEpisode(i) }
    }

    private fun showRelated(list: List<VideoItem>) {
        relHeader.visibility = View.VISIBLE
        rvRelated.visibility = View.VISIBLE
        rvRelated.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        rvRelated.clipChildren = false
        rvRelated.clipToPadding = false
        rvRelated.setPadding(dp(10), dp(10), dp(10), dp(12))
        rvRelated.adapter = VideoAdapter(list.toMutableList(), false) { v -> DetailActivity.start(this, v) }
    }

    private fun playEpisode(i: Int) {
        if (episodes.isEmpty()) {
            btnPlay.text = "正在加载…"
            return
        }
        val idx = i.coerceIn(0, episodes.size - 1)
        val title = tvTitle.text.toString().ifBlank { item.title }
        PlayerActivity.start(this, episodes, idx, title)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
