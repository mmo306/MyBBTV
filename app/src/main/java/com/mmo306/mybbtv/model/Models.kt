package com.mmo306.mybbtv.model

import java.io.Serializable

/** kind: 0 = UGC 视频, 1 = PGC 番剧 / 影视 */
data class VideoItem(
    val kind: Int = 0,
    val bvid: String = "",
    val aid: Long = 0,
    val cid: Long = 0,
    val seasonId: Long = 0,
    val epId: Long = 0,
    val title: String = "",
    val cover: String = "",
    val subtitle: String = "",
    val durationSec: Long = 0,
    val badge: String = "",
    val seasonType: Int = 0
) : Serializable

data class Episode(
    val index: Int = 0,
    val title: String = "",
    val cid: Long = 0,
    val bvid: String = "",
    val aid: Long = 0,
    val epId: Long = 0,
    val cover: String = "",
    val durationSec: Long = 0
) : Serializable

data class PlayData(
    val qn: Int = 80,
    val qualities: List<Pair<Int, String>> = emptyList(),
    val dash: com.google.gson.JsonObject? = null,
    val durl: List<String> = emptyList(),
    val durationMs: Long = 0
)
