package com.mmo306.mybbtv.ui

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.net.Api
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** 历史 / 收藏 列表页 */
class LibraryActivity : Activity() {

    private lateinit var rvList: RecyclerView
    private lateinit var listAdapter: ListAdapter
    private lateinit var btnHistory: TextView
    private lateinit var btnFav: TextView
    private lateinit var btnLater: TextView
    private lateinit var tvStatus: TextView
    private val items = ArrayList<VideoItem>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var mode = 0
    private val pink = Color.parseColor("#FB7299")

    private var attachedScale = 100

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = com.mmo306.mybbtv.Prefs.appScale
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_library)
        fitSystemBars()
        rvList = findViewById(R.id.rvList)
        btnHistory = findViewById(R.id.btnHistory)
        btnFav = findViewById(R.id.btnFav)
        btnLater = findViewById(R.id.btnLater)
        tvStatus = findViewById(R.id.tvLibraryStatus)

        listAdapter = ListAdapter(items, true, { }, { pos ->
            if (pos in items.indices) {
                val t = when (mode) {
                    0 -> "历史"
                    1 -> "收藏"
                    else -> "稍后播放"
                }
                FeedActivity.start(this, items, pos, t)
            }
        })
        rvList.layoutManager = LinearLayoutManager(this)
        rvList.adapter = listAdapter
        rvList.itemAnimator = null
        rvList.overScrollMode = View.OVER_SCROLL_NEVER

        btnHistory.setOnClickListener { load(0) }
        btnFav.setOnClickListener { load(1) }
        btnLater.setOnClickListener { load(2) }
        load(0)
    }

    private fun load(m: Int) {
        mode = m
        val dim = Color.parseColor("#B3B8BF")
        btnHistory.setTextColor(if (m == 0) pink else dim)
        btnFav.setTextColor(if (m == 1) pink else dim)
        btnLater.setTextColor(if (m == 2) pink else dim)
        job?.cancel()
        items.clear()
        listAdapter.notifyDataSetChanged()
        tvStatus.text = "加载中…"
        job = scope.launch {
            try {
                if (m != 0 && !Api.isLogin()) {
                    tvStatus.text = if (m == 1) "登录后可查看收藏" else "登录后可查看稍后再看"
                    return@launch
                }
                val list = when (m) {
                    0 -> Api.history()
                    1 -> {
                        val fid = Api.favFolderId()
                        if (fid <= 0L) {
                            tvStatus.text = "未找到收藏夹"
                            return@launch
                        }
                        Api.favList(fid, 1)
                    }
                    else -> Api.laterList(1)
                }
                items.addAll(list)
                listAdapter.notifyDataSetChanged()
                tvStatus.text = if (items.isEmpty()) {
                    when (m) {
                        0 -> "还没有观看记录"
                        1 -> "收藏夹是空的"
                        else -> "稍后再看列表是空的"
                    }
                } else ""
                if (items.isNotEmpty()) {
                    rvList.postDelayed({
                        rvList.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
                    }, 120)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvStatus.text = "加载失败：${e.message ?: "网络异常"}"
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
            finish()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (attachedScale != 0 && com.mmo306.mybbtv.Prefs.appScale != attachedScale) recreate()
    }
}
