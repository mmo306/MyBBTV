package com.mmo306.mybbtv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.RoundedCornersTransformation
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.coverUrl
import com.mmo306.mybbtv.formatCount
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
        fun onSeek(deltaMs: Long)
        fun onSeekTo(progress: Int)
        fun onSeekStart() {}
        fun onSeekEnd() {}
        fun onTogglePlay()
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
        const val A_STRIP_TOGGLE = 14
        const val A_LATER = 15
        const val A_UP_AVATAR = 16
        const val A_STRIP_SORT = 17
    }

    val liked = HashSet<String>()
    val coined = HashSet<String>()
    val faved = HashSet<String>()
    val followed = HashSet<String>()
    val disliked = HashSet<String>()
    val later = HashSet<String>()

    var autoNextOn: Boolean = true
    var danmakuOn: Boolean = true
    var subtitleOn: Boolean = true
    var speedText: String = "1.0X"
    var qualityText: String = "1080P 高清"

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val poster: ImageView = view.findViewById(R.id.poster)
        val danmaku: DanmakuView = view.findViewById(R.id.danmakuView)
        val tvSubtitle: TextView = view.findViewById(R.id.tvSubtitle)
        val loadingInfo: View = view.findViewById(R.id.loadingInfo)
        val tvLoadingTitle: TextView = view.findViewById(R.id.tvLoadingTitle)
        val tvLoadingMeta: TextView = view.findViewById(R.id.tvLoadingMeta)
        val overlay: View = view.findViewById(R.id.overlay)
        val tvTitle: TextView = view.findViewById(R.id.tvTitle)
        val tvMeta: TextView = view.findViewById(R.id.tvMeta)
        val btnPlayIcon: TextView = view.findViewById(R.id.btnPlayIcon)
        val seekBar: SeekBar = view.findViewById(R.id.seekBar)
        val tvTime: TextView = view.findViewById(R.id.tvTime)
        val btnSettings: TextView = view.findViewById(R.id.btnSettings)
        val btnAuto: TextView = view.findViewById(R.id.btnAuto)
        val btnSubtitle: TextView = view.findViewById(R.id.btnSubtitle)
        val btnSpeed: TextView = view.findViewById(R.id.btnSpeed)
        val btnQuality: TextView = view.findViewById(R.id.btnQuality)
        val btnUpAvatar: ImageView = view.findViewById(R.id.btnUpAvatar)
        val btnFollow: TextView = view.findViewById(R.id.btnFollow)
        val btnLike: ImageView = view.findViewById(R.id.btnLike)
        val btnDislike: ImageView = view.findViewById(R.id.btnDislike)
        val btnCoin: TextView = view.findViewById(R.id.btnCoin)
        val btnFav: TextView = view.findViewById(R.id.btnFav)
        val btnLater: TextView = view.findViewById(R.id.btnLater)
        val btnDanmaku: TextView = view.findViewById(R.id.btnDanmaku)
        val rvRelated: RecyclerView = view.findViewById(R.id.rvRelated)
        val stripBox: View = view.findViewById(R.id.stripBox)
        val upHeader: View = view.findViewById(R.id.upHeader)
        val tvUpTag: TextView = view.findViewById(R.id.tvUpTag)
        val tvUpTitle: TextView = view.findViewById(R.id.tvUpTitle)
        val tvUpHint: TextView = view.findViewById(R.id.tvUpHint)
        val btnSort: TextView = view.findViewById(R.id.btnSort)
        val progressAlways: ProgressBar = view.findViewById(R.id.progressAlways)
        val tvLoadingBox: View = view.findViewById(R.id.tvLoadingBox)
        val tvLoading: TextView = view.findViewById(R.id.tvLoading)
        lateinit var relatedAdapter: UpVideoAdapter
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_feed, parent, false)
        val vh = VH(v)
        vh.tvTitle.outline(4f)
        vh.tvMeta.outline(3f)
        vh.tvLoadingTitle.outline(4f)
        vh.tvLoadingMeta.outline(3f)
        vh.tvSubtitle.outline(3.5f)
        vh.tvTime.outline(3f)
        vh.tvUpTitle.outline(3f)
        bindButton(vh.btnUpAvatar, A_UP_AVATAR)
        bindButton(vh.btnFollow, A_FOLLOW)
        bindButton(vh.btnLike, A_LIKE)
        bindButton(vh.btnDislike, A_DISLIKE)
        bindButton(vh.btnCoin, A_COIN)
        bindButton(vh.btnFav, A_FAV)
        bindButton(vh.btnLater, A_LATER)
        bindButton(vh.btnDanmaku, A_DANMAKU)
        bindButton(vh.btnAuto, A_AUTO)
        bindButton(vh.btnSubtitle, A_SUBTITLE)
        bindButton(vh.btnSpeed, A_SPEED)
        bindButton(vh.btnQuality, A_QUALITY)
        bindButton(vh.btnSettings, A_SETTINGS)
        bindButton(vh.tvUpTag, A_STRIP_TOGGLE)
        bindButton(vh.btnSort, A_STRIP_SORT)
        val circles = listOf(vh.btnFollow, vh.btnLike, vh.btnDislike, vh.btnCoin, vh.btnFav, vh.btnLater, vh.btnDanmaku)
        circles.forEach { it.nextFocusDownId = R.id.seekBar }
        vh.seekBar.nextFocusUpId = R.id.btnLike
        vh.seekBar.nextFocusDownId = R.id.btnAuto
        listOf(vh.btnAuto, vh.btnSubtitle, vh.btnSpeed, vh.btnQuality, vh.btnSettings).forEach {
            it.nextFocusUpId = R.id.seekBar
            it.nextFocusDownId = R.id.tvUpTag
        }
        vh.tvUpTag.nextFocusUpId = R.id.btnAuto
        vh.tvUpTag.nextFocusDownId = R.id.rvRelated
        // 控件上的播放/暂停按钮：支持触控点击
        vh.btnPlayIcon.setOnClickListener { listener?.onTogglePlay() }
        vh.seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) listener?.onSeekTo(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                listener?.onSeekStart()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                listener?.onSeekEnd()
            }
        })
        vh.seekBar.setOnFocusChangeListener { v, focused ->
            // 进度条聚焦只轻微放大（原 2.4 倍会把缓冲条/进度条拉成粗块）
            v.animate().scaleY(if (focused) 1.35f else 1f).setDuration(110).start()
        }
        vh.seekBar.setOnKeyListener { _, keyCode, event ->
            if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                        listener?.onSeek(-10_000)
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        listener?.onSeek(10_000)
                        true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                    android.view.KeyEvent.KEYCODE_ENTER,
                    android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                        listener?.onTogglePlay()
                        true
                    }
                    else -> false
                }
            } else false
        }
        vh.rvRelated.clipChildren = false
        vh.rvRelated.clipToPadding = false
        vh.relatedAdapter = UpVideoAdapter { idx -> listener?.onAction(A_RELATED, idx) }
        vh.relatedAdapter.attachRv(vh.rvRelated)
        vh.rvRelated.layoutManager = LinearLayoutManager(v.context, RecyclerView.HORIZONTAL, false)
        vh.rvRelated.adapter = vh.relatedAdapter
        return vh
    }

    private fun bindButton(btn: View, kind: Int) {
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
        holder.danmaku.clear()
        holder.overlay.visibility = View.GONE
        holder.tvSubtitle.visibility = View.GONE
        holder.tvSubtitle.text = ""
        holder.loadingInfo.visibility = View.GONE
        holder.seekBar.progress = 0
        holder.progressAlways.progress = 0
        holder.progressAlways.visibility = if (Prefs.alwaysProgress) View.VISIBLE else View.GONE
        holder.tvLoadingBox.visibility = View.GONE
        holder.poster.visibility = View.VISIBLE
        holder.relatedAdapter.setAll(emptyList(), "")
        holder.rvRelated.visibility = View.GONE
        holder.upHeader.visibility = View.GONE
        holder.btnUpAvatar.tag = position
        holder.btnFollow.tag = position
        holder.btnLike.tag = position
        holder.btnDislike.tag = position
        holder.btnCoin.tag = position
        holder.btnFav.tag = position
        holder.btnLater.tag = position
        holder.btnDanmaku.tag = position
        holder.btnAuto.tag = position
        holder.btnSubtitle.tag = position
        holder.btnSpeed.tag = position
        holder.btnQuality.tag = position
        holder.btnSettings.tag = position
        bindInfo(holder, item)
    }

    fun bindInfo(holder: VH, item: VideoItem) {
        val bvid = item.bvid
        holder.poster.load(coverUrl(item.cover, "@640w_360h_1c")) { crossfade(false) }
        holder.tvTitle.text = item.title
        if (item.ownerFace.isBlank()) {
            holder.btnUpAvatar.setImageDrawable(null)
        } else {
            val ar = 20f * holder.view.resources.displayMetrics.density
            holder.btnUpAvatar.load(coverUrl(item.ownerFace, "@80w_80h_1c")) {
                crossfade(false)
                transformations(RoundedCornersTransformation(ar))
            }
        }
        val meta = ArrayList<String>()
        if (item.kind == 2 && item.ownerName.isBlank()) {
            meta.add(item.subtitle.ifBlank { "番剧" })
        } else if (item.kind == 1) {
            meta.add(if (item.subtitle.isNotBlank()) item.subtitle else "番剧")
        } else {
            meta.add("@" + item.ownerName.ifBlank { "UP主" })
        }
        if (item.viewCount > 0) meta.add(formatCount(item.viewCount) + "播放")
        if (Prefs.showViewers && item.viewers.isNotBlank()) {
            meta.add(item.viewers + "人正在看")
        } else if (item.danmakuCount > 0) {
            meta.add(formatCount(item.danmakuCount) + "弹幕")
        }
        holder.tvMeta.text = meta.joinToString(" · ")
        holder.tvLoadingTitle.text = item.title
        holder.tvLoadingMeta.text = meta.joinToString(" · ")
        holder.tvLoadingMeta.visibility = View.VISIBLE
        with(holder) {
            btnLike.isSelected = liked.contains(bvid)
            btnDislike.isSelected = disliked.contains(bvid)
            btnCoin.isSelected = coined.contains(bvid)
            btnFav.isSelected = faved.contains(bvid)
            btnLater.isSelected = later.contains(bvid)
            btnFollow.isSelected = followed.contains(bvid)
            btnFollow.text = if (followed.contains(bvid)) "√" else "+"
            btnDanmaku.isSelected = danmakuOn
            btnSubtitle.isSelected = subtitleOn
            btnAuto.isSelected = autoNextOn
            btnAuto.text = if (autoNextOn) "自动连播 开" else "自动连播 关"
            btnSpeed.text = speedText
            btnQuality.text = qualityText
            progressAlways.visibility = if (Prefs.alwaysProgress) View.VISIBLE else View.GONE
        }
    }

    override fun getItemCount(): Int = items.size
}

/** 全屏底部横条：当前 UP 主的其他视频，按发布时间倒序，当前视频描边高亮 */
class UpVideoAdapter(private val onClick: (Int) -> Unit) : RecyclerView.Adapter<UpVideoAdapter.VH>() {

    val items = ArrayList<VideoItem>()
    private var currentBvid = ""

    class VH(val view: View) : RecyclerView.ViewHolder(view) {
        val coverBox: View = view.findViewById(R.id.coverBox)
        val cover: ImageView = view.findViewById(R.id.cover)
        val dur: TextView = view.findViewById(R.id.dur)
        val title: TextView = view.findViewById(R.id.upItemTitle)
        val date: TextView = view.findViewById(R.id.upItemDate)
    }

    private var rvRef: RecyclerView? = null
    private var retainer: FocusRetainer? = null

    fun attachRv(rv: RecyclerView) {
        rvRef = rv
        retainer = FocusRetainer(rv)
    }

    fun setAll(list: List<VideoItem>, current: String) {
        // 保留横条滚动位置与焦点，避免数据刷新把横条回滚到第一个
        val rv = rvRef
        var focusPos = -1
        var firstVisible = -1
        if (rv != null) {
            val f = rv.findFocus()
            if (f != null) {
                val p = rv.getChildAdapterPosition(f)
                if (p >= 0) focusPos = p
            }
            val lm = rv.layoutManager as? LinearLayoutManager
            firstVisible = lm?.findFirstVisibleItemPosition() ?: -1
        }
        retainer?.reset(0, 80)
        items.clear()
        items.addAll(list)
        currentBvid = current
        notifyDataSetChanged()
        if (rv != null && items.isNotEmpty()) {
            if (focusPos >= 0) {
                retainer?.refocus(focusPos.coerceIn(0, items.size - 1), 60)
            } else if (firstVisible > 0) {
                val target = firstVisible.coerceIn(0, items.size - 1)
                rv.post { rv.scrollToPosition(target) }
            }
        }
    }

    /** 当前适配器展示的是否就是这份列表（同顺序同当前项），用来跳过重复加载 */
    fun matches(list: List<VideoItem>, current: String): Boolean {
        if (current != currentBvid || items.size != list.size) return false
        for (i in items.indices) {
            if (items[i].bvid != list[i].bvid) return false
        }
        return true
    }

    fun setCurrent(bvid: String) {
        if (bvid == currentBvid) return
        val oldIdx = items.indexOfFirst { it.bvid == currentBvid }
        currentBvid = bvid
        val newIdx = items.indexOfFirst { it.bvid == bvid }
        if (oldIdx >= 0) notifyItemChanged(oldIdx)
        if (newIdx >= 0) notifyItemChanged(newIdx)
    }

    fun currentIndex(): Int = items.indexOfFirst { it.bvid == currentBvid }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_related, parent, false)
        val vh = VH(v)
        v.setOnFocusChangeListener { view, focused ->
            val s = if (focused) 1.08f else 1f
            view.animate().scaleX(s).scaleY(s).setDuration(110).start()
            view.translationZ = if (focused) 10f else 0f
        }
        v.setOnClickListener { onClick(vh.bindingAdapterPosition) }
        return vh
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val r = 12f * holder.view.resources.displayMetrics.density
        holder.cover.load(coverUrl(item.cover, "@360w_200h_1c")) {
            crossfade(false)
            transformations(RoundedCornersTransformation(r))
        }
        holder.dur.text = if (item.durationSec > 0) formatDuration(item.durationSec) else ""
        holder.title.text = item.title
        holder.date.text = formatPubDate(item.pubdate)
        holder.view.isSelected = item.bvid == currentBvid
    }

    private fun formatPubDate(sec: Long): String {
        if (sec <= 0L) return ""
        return try {
            val sdf = java.text.SimpleDateFormat("yyyy年M月d日", java.util.Locale.CHINA)
            sdf.format(java.util.Date(sec * 1000L)) + " 更新"
        } catch (_: Exception) {
            ""
        }
    }

    override fun getItemCount(): Int = items.size
}
