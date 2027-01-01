package com.mmo306.mybbtv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.Episode
import com.mmo306.mybbtv.model.VideoItem

class VideoAdapter(
    private val items: MutableList<VideoItem>,
    private val grid: Boolean,
    private val onClick: (VideoItem) -> Unit
) : RecyclerView.Adapter<VideoAdapter.VH>() {

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val coverBox: FrameLayout = view.findViewById(R.id.coverBox)
        val cover: ImageView = view.findViewById(R.id.cover)
        val title: TextView = view.findViewById(R.id.title)
        val meta: TextView = view.findViewById(R.id.meta)
        val badge: TextView = view.findViewById(R.id.badge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_video, parent, false)
        if (grid) {
            val m = (8 * v.resources.displayMetrics.density).toInt()
            val lp = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(m, m, m, m)
            v.layoutParams = lp
        }
        v.setOnFocusChangeListener { view, focused ->
            view.isSelected = focused
            val s = if (focused) 1.06f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(120).start()
            view.translationZ = if (focused) 12f else 0f
        }
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.cover.load(coverUrl(item.cover)) { crossfade(true) }
        holder.title.text = item.title
        holder.meta.text = item.subtitle
        val b = when {
            item.badge.isNotEmpty() -> item.badge
            item.durationSec > 0 -> formatDuration(item.durationSec)
            else -> ""
        }
        holder.badge.text = b
        holder.badge.visibility = if (b.isEmpty()) View.GONE else View.VISIBLE
        holder.view.setOnClickListener { onClick(item) }
        if (grid) {
            holder.view.post {
                val w = holder.view.width
                if (w > 0) {
                    val lp = holder.coverBox.layoutParams
                    val h = w * 9 / 16
                    if (lp.height != h) {
                        lp.height = h
                        holder.coverBox.layoutParams = lp
                    }
                }
            }
        }
    }

    override fun getItemCount(): Int = items.size

    fun setAll(list: List<VideoItem>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun addAll(list: List<VideoItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }
}

class BannerAdapter(
    private val items: List<VideoItem>,
    private val onClick: (VideoItem) -> Unit
) : RecyclerView.Adapter<BannerAdapter.VH>() {

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.bannerCover)
        val title: TextView = view.findViewById(R.id.bannerTitle)
        val meta: TextView = view.findViewById(R.id.bannerMeta)
        val badge: TextView = view.findViewById(R.id.bannerBadge)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_banner, parent, false)
        v.setOnFocusChangeListener { view, focused ->
            view.isSelected = focused
            val s = if (focused) 1.03f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(120).start()
            view.translationZ = if (focused) 12f else 0f
        }
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.cover.load(coverUrl(item.cover, "@960w_540h_1c")) { crossfade(true) }
        holder.title.text = item.title
        holder.meta.text = item.subtitle
        holder.badge.text = item.badge
        holder.badge.visibility = if (item.badge.isBlank()) View.GONE else View.VISIBLE
        holder.view.setOnClickListener { onClick(item) }
    }

    override fun getItemCount(): Int = items.size
}

class EpisodeAdapter(
    private val items: List<Episode>,
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<EpisodeAdapter.VH>() {

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view.findViewById(R.id.epText)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_episode, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.text.text = item.title
        holder.text.setOnClickListener { onClick(position) }
    }

    override fun getItemCount(): Int = items.size
}
