package com.mmo306.mybbtv.ui

import android.app.Activity
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.GridLayoutManager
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

class SearchActivity : Activity() {

    private var attachedScale = 100

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = com.mmo306.mybbtv.Prefs.appScale
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var adapter: VideoAdapter? = null
    private var page = 1
    private var keyword = ""
    private var loading = false
    private var hasMore = true
    private var job: Job? = null
    private var results: ArrayList<VideoItem> = ArrayList()
    private lateinit var et: EditText
    private lateinit var rv: RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search)
        et = findViewById(R.id.etSearch)
        rv = findViewById(R.id.rvResults)
        rv.layoutManager = GridLayoutManager(this, 4)
        val btn = findViewById<TextView>(R.id.btnSearch)

        btn.setOnClickListener { doSearch(et.text.toString().trim()) }
        btn.setOnFocusChangeListener { v, focused ->
            val s = if (focused) 1.05f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(120).start()
        }
        et.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                doSearch(et.text.toString().trim())
                true
            } else {
                false
            }
        }
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (!recyclerView.canScrollVertically(1)) loadMore()
            }
        })
        et.requestFocus()
    }

    private fun doSearch(kw: String) {
        if (kw.isEmpty()) return
        keyword = kw
        page = 1
        hasMore = true
        loading = false
        job?.cancel()
        adapter = VideoAdapter(mutableListOf()) { v -> openInFeed(v) }
        rv.adapter = adapter
        results = ArrayList()
        rv.scrollToPosition(0)
        loadPage()
    }

    private fun loadMore() {
        if (hasMore && !loading && keyword.isNotEmpty()) loadPage()
    }

    private fun loadPage() {
        if (loading) return
        loading = true
        val p = page
        val kw = keyword
        job = scope.launch {
            try {
                val list = Api.search(kw, p)
                val ad = adapter ?: return@launch
                if (p == 1) {
                    results = ArrayList(list)
                    ad.setAll(list)
                } else {
                    results.addAll(list)
                    ad.addAll(list)
                }
                if (list.isEmpty()) hasMore = false else page = p + 1
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(this@SearchActivity, "搜索失败：${e.message ?: ""}", Toast.LENGTH_SHORT).show()
            } finally {
                loading = false
            }
        }
    }

    private fun openInFeed(v: VideoItem) {
        val idx = results.indexOfFirst { it.bvid == v.bvid && it.bvid.isNotEmpty() }
        FeedActivity.start(this, results, if (idx >= 0) idx else 0, "搜索：" + keyword)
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
