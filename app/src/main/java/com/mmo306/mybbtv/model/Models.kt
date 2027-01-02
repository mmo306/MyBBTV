package com.mmo306.mybbtv.model

import java.io.Serializable

data class VideoItem(
    val kind: Int = 0,
    val seasonId: Long = 0,
    val epId: Long = 0,
    val bvid: String = "",
    val aid: Long = 0,
    val cid: Long = 0,
    val title: String = "",
    val cover: String = "",
    val subtitle: String = "",
    val durationSec: Long = 0,
    val badge: String = "",
    val ownerName: String = "",
    val ownerMid: Long = 0,
    val ownerFace: String = "",
    val likeCount: Long = 0,
    val replyCount: Long = 0,
    val coinCount: Long = 0,
    val favCount: Long = 0,
    val danmakuCount: Long = 0,
    val viewCount: Long = 0,
    val pubdate: Long = 0,
    val viewers: String = "",
    val watchedSec: Long = 0,
    val historyKid: String = ""
) : Serializable

data class FavFolder(
    val id: Long = 0L,
    val title: String = "",
    val count: Int = 0,
    val isDefault: Boolean = false
)

data class PlayData(
    val qn: Int = 80,
    val qualities: List<Pair<Int, String>> = emptyList(),
    val dash: com.google.gson.JsonObject? = null,
    val durl: List<String> = emptyList(),
    val durationMs: Long = 0
)


/** 空降助手片段 */
data class SponsorSeg(
    val category: String = "",
    val name: String = "",
    val desc: String = "",
    val start: Float = 0f,
    val end: Float = 0f,
    val uuid: String = ""
)


data class HistoryResult(
    val items: List<VideoItem> = emptyList(),
    val nextMax: Long = 0L,
    val nextViewAt: Long = 0L,
    val hasMore: Boolean = false
)
