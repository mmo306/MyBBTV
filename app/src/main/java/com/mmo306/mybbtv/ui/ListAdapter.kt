package com.mmo306.mybbtv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.formatCount
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.VideoItem

/** 首页右侧的视频列表条目 */
class ListAdapter(
    private val items: MutableList<VideoItem>,
    private val onFocus: (Int) -> Unit,
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<ListAdapter.VH>() {

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.cover)
        val title: TextView = view.findViewById(R.id.title)
        val meta: TextView = view.findViewById(R.id.meta)
        val duration: TextView = view.findViewById(R.id.duration)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_list, parent, false)
        val vh = VH(v)
        v.setOnFocusChangeListener { view, focused ->
            view.isSelected = focused
            val s = if (focused) 1.02f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(110).start()
            vh.title.setTextColor(if (focused) android.graphics.Color.parseColor("#FB7299") else android.graphics.Color.parseColor("#FFF1F2F3"))
            if (focused) onFocus(vh.bindingAdapterPosition)
        }
        v.setOnClickListener { onClick(vh.bindingAdapterPosition) }
        return vh
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.cover.load(coverUrl(item.cover)) { crossfade(true) }
        holder.title.text = item.title
        val parts = ArrayList<String>()
        if (item.ownerName.isNotBlank()) parts.add(item.ownerName)
        if (item.viewCount > 0) parts.add(formatCount(item.viewCount) + "播放")
        holder.meta.text = parts.joinToString(" · ")
        holder.duration.text = if (item.durationSec > 0) formatDuration(item.durationSec) else ""
    }

    override fun getItemCount(): Int = items.size

    fun addAll(list: List<VideoItem>) {
        if (list.isEmpty()) return
        val start = items.size
        items.addAll(list)
        notifyItemRangeInserted(start, list.size)
    }
}
