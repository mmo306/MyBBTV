package com.mmo306.mybbtv.ui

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

/** 全屏竖向视频流（类似抖音 / 云视听小电视刷视频）单页布局 */
class FeedAdapter(private val items: List<VideoItem>) : RecyclerView.Adapter<FeedAdapter.VH>() {

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val poster: ImageView = view.findViewById(R.id.poster)
        val playerView: PlayerView = view.findViewById(R.id.playerView)
        val danmaku: DanmakuView = view.findViewById(R.id.danmakuView)
        val avatar: ImageView = view.findViewById(R.id.avatar)
        val tvOwner: TextView = view.findViewById(R.id.tvOwner)
        val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        val tvMeta: TextView = view.findViewById(R.id.tvMeta)
        val tvLike: TextView = view.findViewById(R.id.tvLike)
        val tvReply: TextView = view.findViewById(R.id.tvReply)
        val tvCoin: TextView = view.findViewById(R.id.tvCoin)
        val tvFav: TextView = view.findViewById(R.id.tvFav)
        val progress: ProgressBar = view.findViewById(R.id.progress)
        val tvLoading: TextView = view.findViewById(R.id.tvLoading)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_feed, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.playerView.player = null
        holder.danmaku.clear()
        holder.progress.progress = 0
        holder.tvLoading.visibility = View.GONE
        holder.poster.visibility = View.VISIBLE
        bindInfo(holder, item)
    }

    fun bindInfo(holder: VH, item: VideoItem) {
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
        holder.tvLike.text = stat(item.likeCount)
        holder.tvReply.text = stat(item.replyCount)
        holder.tvCoin.text = stat(item.coinCount)
        holder.tvFav.text = stat(item.favCount)
    }

    private fun stat(n: Long): String = if (n <= 0L) "0" else formatCount(n)

    override fun getItemCount(): Int = items.size
}
