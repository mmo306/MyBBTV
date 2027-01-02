package com.mmo306.mybbtv

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mmo306.mybbtv.model.VideoItem
import java.io.File

/** 本地元数据缓存（历史/收藏/稍后/首页列表），首屏秒开 + 增量刷新 */
object LocalCache {
    private var dir: File? = null
    private val gson = Gson()
    private val type = object : TypeToken<List<VideoItem>>() {}.type

    fun init(ctx: Context) {
        try {
            dir = File(ctx.filesDir, "cache").apply { mkdirs() }
        } catch (_: Exception) {
        }
    }

    private fun fileOf(name: String): File? {
        val d = dir ?: return null
        return File(d, "c_" + name.replace(Regex("[^A-Za-z0-9_]"), "_") + ".json")
    }

    @Synchronized
    fun load(name: String): List<VideoItem> {
        return try {
            val f = fileOf(name) ?: return emptyList()
            if (!f.exists()) return emptyList()
            val list: List<VideoItem> = gson.fromJson(f.readText(), type) ?: emptyList()
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(name: String, list: List<VideoItem>, cap: Int = 5000) {
        try {
            val f = fileOf(name) ?: return
            f.writeText(gson.toJson(list.take(cap)))
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun clearAll() {
        try {
            dir?.listFiles()?.forEach { it.delete() }
        } catch (_: Exception) {
        }
    }
}
