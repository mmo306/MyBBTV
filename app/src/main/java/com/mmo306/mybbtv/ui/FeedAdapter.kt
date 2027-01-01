package com.mmo306.mybbtv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.player.DanmakuView

/** 全屏竖向视频流单页：视频 + 可整体隐藏的控件层 */
class FeedAdapter(
    private val items: List<VideoItem>,
    private val listener: Listener? = null
) : RecyclerView.Adapter<FeedAdapter.VH>() {

    interface Listener {
        fun onAction(kind: Int, pos: Int)
    }

    companion object {
        const val A_FOLLOW = 0
        const val A_LIKE = 1
        const val A_COIN = 2
        const val A_FAV = 3
        const val A_DANMAKU = 4
        const val A_ORIGINAL = 5
        const val A_QUALITY = 6
        const val A_SETTINGS = 7
        const val A_RELATED = 8
        const val A_DISLIKE = 9
        const val A_AUTO = 10
        const val A_SUBTITLE = 11
        const val A_SPEED = 12
        const val A_EPISODES = 13
    }

    val liked = HashSet<String>()
    val coined = HashSet<String>()
    val faved = HashSet<String>()
    val followed = HashSet<String>()
    val disliked = HashSet<String>()

    /** 由 Activity 同步的控件文本状态 */
    var autoNextOn: Boolean = true
    var danmakuOn: Boolean = true
    var speedText: String = "1.0X"
    var qualityText: String = "1080P 高清"

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val poster: ImageView = view.findViewById(R.id.poster)
        val playerView: PlayerView = view.findViewById(R.id.playerView)
        val danmaku: DanmakuView = view.findViewById(R.id.danmakuView)
        val overlay: View = view.findViewById(R.id.overlay)
        val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        val tvMeta: TextView = view.findViewById(R.id.tvMeta)
        val btnPlayIcon: TextView = view.findViewById(R.id.btnPlayIcon)
        val seekBar: SeekBar = view.findViewById(R.id.seekBar)
        val tvTime: TextView = view.findViewById(R.id.tvTime)
        val btnOriginal: TextView = view.findViewById(R.id.btnOriginal)
        val btnSettings: TextView = view.findViewById(R.id.btnSettings)
        val btnAuto: TextView = view.findViewById(R.id.btnAuto)
        val btnSubtitle: TextView = view.findViewById(R.id.btnSubtitle)
        val btnSpeed: TextView = view.findViewById(R.id.btnSpeed)
        val btnQuality: TextView = view.findViewById(R.id.btnQuality)
        val btnFollow: TextView = view.findViewById(R.id.btnFollow)
        val btnLike: TextView = view.findViewById(R.id.btnLike)
        val btnDislike: TextView = view.findViewById(R.id.btnDislike)
        val btnFav: TextView = view.findViewById(R.id.btnFav)
        val btnDanmaku: TextView = view.findViewById(R.id.btnDanmaku)
        val btnEpisodes: TextView = view.findViewById(R.id.btnEpisodes)
        val rvRelated: RecyclerView = view.findViewById(R.id.rvRelated)
        val tvLoading: TextView = view.findViewById(R.id.tvLoading)
        lateinit var relatedAdapter: RelatedAdapter
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_feed, parent, false)
        val vh = VH(v)
        bindButton(vh.btnFollow, A_FOLLOW)
        bindButton(vh.btnLike, A_LIKE)
        bindButton(vh.btnDislike, A_DISLIKE)
        bindButton(vh.btnFav, A_FAV)
        bindButton(vh.btnDanmaku, A_DANMAKU)
        bindButton(vh.btnEpisodes, A_EPISODES)
        bindButton(vh.btnAuto, A_AUTO)
        bindButton(vh.btnSubtitle, A_SUBTITLE)
        bindButton(vh.btnSpeed, A_SPEED)
        bindButton(vh.btnQuality, A_QUALITY)
        bindButton(vh.btnOriginal, A_ORIGINAL)
        bindButton(vh.btnSettings, A_SETTINGS)
        vh.relatedAdapter = RelatedAdapter { idx -> listener?.onAction(A_RELATED, idx) }
        vh.rvRelated.layoutManager = LinearLayoutManager(v.context, RecyclerView.HORIZONTAL, false)
        vh.rvRelated.adapter = vh.relatedAdapter
        return vh
    }

    private fun bindButton(btn: TextView, kind: Int) {
        btn.setOnFocusChangeListener { view, focused ->
            val s = if (focused) 1.08f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(110).start()
        }
        btn.setOnClickListener {
            listener?.onAction(kind, (btn.tag as? Int) ?: 0)
        }
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.playerView.player = null
        holder.danmaku.clear()
        holder.overlay.visibility = View.GONE
        holder.seekBar.progress = 0
        holder.tvLoading.visibility = View.GONE
        holder.poster.visibility = View.VISIBLE
        holder.relatedAdapter.setAll(emptyList())
        holder.rvRelated.visibility = View.GONE
        holder.btnFollow.tag = position
        holder.btnLike.tag = position
        holder.btnDislike.tag = position
        holder.btnFav.tag = position
        holder.btnDanmaku.tag = position
        holder.btnEpisodes.tag = position
        holder.btnAuto.tag = position
        holder.btnSubtitle.tag = position
        holder.btnSpeed.tag = position
        holder.btnQuality.tag = position
        holder.btnOriginal.tag = position
        holder.btnSettings.tag = position
        bindInfo(holder, item)
    }

    fun bindInfo(holder: VH, item: VideoItem) {
        val bvid = item.bvid
        holder.poster.load(coverUrl(item.cover, "@960w_540h_1c")) { crossfade(true) }
        holder.tvTitle.text = item.title
        val meta = ArrayList<String>()
        meta.add("@" + item.ownerName.ifBlank { "UP主" })
        if (item.viewCount > 0) meta.add(com.mmo306.mybbtv.formatCount(item.viewCount) + "播放")
        if (item.danmakuCount > 0) meta.add(com.mmo306.mybbtv.formatCount(item.danmakuCount) + "弹幕")
        holder.tvMeta.text = meta.joinToString(" · ")
        holder.btnAlso(holder, bvid)
    }

    private fun VH.btnAlso(holder: VH, bvid: String) {
        btnLike.isSelected = liked.contains(bvid)
        btnDislike.isSelected = disliked.contains(bvid)
        btnFav.isSelected = faved.contains(bvid)
        btnFollow.isSelected = followed.contains(bvid)
        btnFollow.text = if (followed.contains(bvid)) "已追更" else "追更"
        btnDanmaku.isSelected = danmakuOn
        btnDanmaku.text = if (danmakuOn) "弹幕 开" else "弹幕 关"
        btnAuto.isSelected = autoNextOn
        btnAuto.text = if (autoNextOn) "自动连播 开" else "自动连播 关"
        btnSpeed.text = speedText
        btnQuality.text = qualityText
    }

    override fun getItemCount(): Int = items.size
}

/** 全屏底部相关推荐缩略图 */
class RelatedAdapter(private val onClick: (Int) -> Unit) : RecyclerView.Adapter<RelatedAdapter.VH>() {

    val items = ArrayList<VideoItem>()

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.cover)
        val dur: TextView = view.findViewById(R.id.dur)
    }

    fun setAll(list: List<VideoItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_related, parent, false)
        val vh = VH(v)
        v.setOnFocusChangeListener { view, focused ->
            view.isSelected = focused
            val s = if (focused) 1.08f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(110).start()
            view.translationZ = if (focused) 10f else 0f
        }
        v.setOnClickListener { onClick(vh.bindingAdapterPosition) }
        return vh
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.cover.load(coverUrl(item.cover, "@360w_200h_1c")) { crossfade(true) }
        holder.dur.text = if (item.durationSec > 0) formatDuration(item.durationSec) else ""
    }

    override fun getItemCount(): Int = items.size
}
