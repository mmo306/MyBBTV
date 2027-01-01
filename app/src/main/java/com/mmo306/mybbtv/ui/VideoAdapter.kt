package com.mmo306.mybbtv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.RoundedCornersTransformation
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.VideoItem

/** 搜索结果网格用的卡片适配器 */
class VideoAdapter(
    private val items: MutableList<VideoItem>,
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
        val m = (8 * v.resources.displayMetrics.density).toInt()
        val lp = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.setMargins(m, m, m, m)
        v.layoutParams = lp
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
        val r = 12f * holder.view.resources.displayMetrics.density
        holder.cover.load(coverUrl(item.cover)) {
            crossfade(false)
            transformations(RoundedCornersTransformation(r))
        }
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
