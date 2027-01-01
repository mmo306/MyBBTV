package com.mmo306.mybbtv.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.RoundedCornersTransformation
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.formatCount
import com.mmo306.mybbtv.formatDuration
import com.mmo306.mybbtv.model.VideoItem

/** 首页 / 历史收藏 列表条目（半透明卡片 + 白色描边焦点 + 播放中标记） */
class ListAdapter(
    private val items: MutableList<VideoItem>,
    private val showMeta: Boolean = false,
    private val onFocus: (Int) -> Unit,
    private val onClick: (Int) -> Unit,
    private val metaFormatter: ((VideoItem) -> String)? = null,
    private val onLongClick: ((Int) -> Unit)? = null
) : RecyclerView.Adapter<ListAdapter.VH>() {

    private val pink = Color.parseColor("#FB7299")
    private val white = Color.parseColor("#FFF2EDE8")

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.cover)
        val title: TextView = view.findViewById(R.id.title)
        val meta: TextView = view.findViewById(R.id.meta)
        val duration: TextView = view.findViewById(R.id.duration)
        val playingTag: TextView = view.findViewById(R.id.playingTag)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_list, parent, false)
        val vh = VH(v)
        vh.title.outline(4f)
        vh.meta.outline(3f)
        v.setOnFocusChangeListener { view, focused ->
            view.isSelected = focused
            val s = if (focused) 1.02f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(90).start()
            vh.title.setTextColor(if (focused) pink else white)
            vh.playingTag.visibility = if (focused) View.VISIBLE else View.GONE
            if (focused) onFocus(vh.bindingAdapterPosition)
        }
        v.setOnClickListener { onClick(vh.bindingAdapterPosition) }
        if (onLongClick != null) {
            v.setOnLongClickListener {
                val p = vh.bindingAdapterPosition
                if (p >= 0) onLongClick(p)
                true
            }
        }
        return vh
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val r = 12f * holder.view.resources.displayMetrics.density
        holder.cover.load(coverUrl(item.cover, "@320w_180h_1c")) {
            crossfade(false)
            transformations(RoundedCornersTransformation(r))
        }
        holder.title.text = item.title
        holder.title.setTextColor(if (holder.view.isFocused) pink else white)
        holder.playingTag.visibility = if (holder.view.isFocused) View.VISIBLE else View.GONE
        if (showMeta) {
            val txt = metaFormatter?.invoke(item)?.takeIf { it.isNotBlank() } ?: run {
                val parts = ArrayList<String>()
                if (item.ownerName.isNotBlank()) parts.add(item.ownerName)
                if (item.viewCount > 0) parts.add(formatCount(item.viewCount) + "播放")
                parts.joinToString(" · ")
            }
            holder.meta.text = txt
            holder.meta.visibility = if (txt.isEmpty()) View.GONE else View.VISIBLE
        } else {
            holder.meta.visibility = View.GONE
        }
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
