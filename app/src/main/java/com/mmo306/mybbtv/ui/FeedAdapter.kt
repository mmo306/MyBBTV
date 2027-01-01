package com.mmo306.mybbtv.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.formatCount
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.player.DanmakuView

/** 全屏竖向视频流单页（视频 + 可整体隐藏的控件层） */
class FeedAdapter(
    private val items: List<VideoItem>,
    private val listener: Listener? = null
) : RecyclerView.Adapter<FeedAdapter.VH>() {

    interface Listener {
        fun onAction(kind: Int, pos: Int)
    }

    companion object {
        const val ACTION_LIKE = 0
        const val ACTION_REPLY = 1
        const val ACTION_COIN = 2
        const val ACTION_FAV = 3
        private val PINK = Color.parseColor("#FB7299")
        private val WHITE = Color.parseColor("#FFFFFFFF")
    }

    val liked = HashSet<String>()
    val coined = HashSet<String>()
    val faved = HashSet<String>()

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val poster: ImageView = view.findViewById(R.id.poster)
        val playerView: PlayerView = view.findViewById(R.id.playerView)
        val danmaku: DanmakuView = view.findViewById(R.id.danmakuView)
        val overlay: View = view.findViewById(R.id.overlay)
        val avatar: ImageView = view.findViewById(R.id.avatar)
        val tvOwner: TextView = view.findViewById(R.id.tvOwner)
        val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        val tvMeta: TextView = view.findViewById(R.id.tvMeta)
        val btnLike: TextView = view.findViewById(R.id.btnLike)
        val btnReply: TextView = view.findViewById(R.id.btnReply)
        val btnCoin: TextView = view.findViewById(R.id.btnCoin)
        val btnFav: TextView = view.findViewById(R.id.btnFav)
        val tvLike: TextView = view.findViewById(R.id.tvLike)
        val tvReply: TextView = view.findViewById(R.id.tvReply)
        val tvCoin: TextView = view.findViewById(R.id.tvCoin)
        val tvFav: TextView = view.findViewById(R.id.tvFav)
        val progress: ProgressBar = view.findViewById(R.id.progress)
        val tvLoading: TextView = view.findViewById(R.id.tvLoading)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_feed, parent, false)
        val vh = VH(v)
        bindButton(vh.btnLike, 0)
        bindButton(vh.btnReply, 1)
        bindButton(vh.btnCoin, 2)
        bindButton(vh.btnFav, 3)
        return vh
    }

    private fun bindButton(btn: TextView, kind: Int) {
        btn.setOnFocusChangeListener { view, focused ->
            val s = if (focused) 1.15f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(120).start()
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
        holder.progress.progress = 0
        holder.tvLoading.visibility = View.GONE
        holder.poster.visibility = View.VISIBLE
        holder.btnLike.tag = position
        holder.btnReply.tag = position
        holder.btnCoin.tag = position
        holder.btnFav.tag = position
        bindInfo(holder, item)
    }

    fun bindInfo(holder: VH, item: VideoItem) {
        val bvid = item.bvid
        holder.poster.load(coverUrl(item.cover, "@960w_540h_1c")) { crossfade(true) }
        holder.tvOwner.text = "@" + item.ownerName.ifBlank { "UP主" }
        holder.tvTitle.text = item.title
        val meta = ArrayList<String>()
        if (item.viewCount > 0) meta.add(formatCount(item.viewCount) + "播放")
        if (item.danmakuCount > 0) meta.add(formatCount(item.danmakuCount) + "弹幕")
        if (item.durationSec > 0) meta.add(formatDuration(item.durationSec))
        holder.tvMeta.text = meta.joinToString(" · ")
        if (item.ownerFace.isNotBlank()) {
            holder.avatar.load(coverUrl(item.ownerFace, "@120w_120h_1c")) { crossfade(true) }
        }
        val isLiked = liked.contains(bvid)
        val isCoined = coined.contains(bvid)
        val isFaved = faved.contains(bvid)
        holder.btnLike.isSelected = isLiked
        holder.btnCoin.isSelected = isCoined
        holder.btnFav.isSelected = isFaved
        holder.tvLike.text = stat(item.likeCount + if (isLiked) 0 else 0)
        holder.tvReply.text = stat(item.replyCount)
        holder.tvCoin.text = stat(item.coinCount)
        holder.tvFav.text = stat(item.favCount)
        holder.tvLike.setTextColor(if (isLiked) PINK else WHITE)
        holder.tvCoin.setTextColor(if (isCoined) PINK else WHITE)
        holder.tvFav.setTextColor(if (isFaved) PINK else WHITE)
    }

    private fun stat(n: Long): String = if (n <= 0L) "0" else formatCount(n)

    override fun getItemCount(): Int = items.size
}
