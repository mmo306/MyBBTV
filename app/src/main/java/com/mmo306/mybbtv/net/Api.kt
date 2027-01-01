package com.mmo306.mybbtv.net

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mmo306.mybbtv.fixCover
import com.mmo306.mybbtv.formatCount
import com.mmo306.mybbtv.model.Episode
import com.mmo306.mybbtv.model.PlayData
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.player.Danmaku
import com.mmo306.mybbtv.player.DanmakuParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object Api {
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private lateinit var prefs: SharedPreferences
    private var buvidChecked = false

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(CookieStore)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", UA)
                    .header("Referer", "https://www.bilibili.com/")
                    .header("Accept", "application/json, text/plain, */*")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
        CookieStore.init(ctx)
    }

    fun isLogin(): Boolean = prefs.getBoolean("isLogin", false)
    fun loginName(): String = prefs.getString("uname", "") ?: ""
    fun loginFace(): String = prefs.getString("face", "") ?: ""

    fun logout() {
        CookieStore.clear()
        prefs.edit().putBoolean("isLogin", false).putString("uname", "").apply()
    }

    // ---------------- base network ----------------

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private suspend fun getJson(url: String): JsonObject = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).build()
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            try {
                JsonParser.parseString(text).asJsonObject
            } catch (e: Exception) {
                throw IOException("接口返回异常")
            }
        }
    }

    private suspend fun api(
        host: String,
        path: String,
        params: Map<String, String> = emptyMap(),
        signed: Boolean = false
    ): JsonObject {
        ensureBuvidOnce()
        val q: String = if (signed) {
            ensureWbi()
            Wbi.sign(params)
        } else {
            params.entries.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }
        }
        val url = if (q.isEmpty()) "$host$path" else "$host$path?$q"
        return getJson(url)
    }

    private suspend fun ensureBuvidOnce() {
        if (buvidChecked) return
        buvidChecked = true
        if (CookieStore.get("buvid3") != null) return
        try {
            val r = api("https://api.bilibili.com", "/x/frontend/finger/spi")
            val d = r.obj("data")
            val b3 = d.str("b_3")
            val b4 = d.str("b_4")
            if (b3.isNotEmpty()) {
                CookieStore.putRaw("buvid3", b3, ".bilibili.com")
                CookieStore.putRaw("b_nut", (System.currentTimeMillis() / 1000).toString(), ".bilibili.com")
            }
            if (b4.isNotEmpty()) CookieStore.putRaw("buvid4", b4, ".bilibili.com")
        } catch (_: Exception) {
        }
    }

    private suspend fun ensureWbi() {
        if (Wbi.ready() && System.currentTimeMillis() - Wbi.fetchedAt < 6 * 3600_000L) return
        try {
            refreshNav()
        } catch (_: Exception) {
        }
    }

    /** 刷新登录态与 wbi key */
    suspend fun refreshNav(): JsonObject {
        val r = api("https://api.bilibili.com", "/x/web-interface/nav")
        val d = r.obj("data")
        val imgUrl = d.obj("wbi_img").str("img_url")
        val subUrl = d.obj("wbi_img").str("sub_url")
        val img = imgUrl.substringAfterLast("/").substringBefore(".")
        val sub = subUrl.substringAfterLast("/").substringBefore(".")
        if (img.isNotEmpty() && sub.isNotEmpty()) Wbi.setKeys(img, sub)

        val login = r.int("code") == 0 && d.bool("isLogin")
        prefs.edit()
            .putBoolean("isLogin", login)
            .putString("uname", if (login) d.str("uname") else "")
            .putString("face", if (login) d.str("face") else "")
            .putLong("mid", if (login) d.long("mid") else 0L)
            .apply()
        return r
    }

    // ---------------- parsers ----------------

    private fun parseVideo(j: JsonObject): VideoItem {
        val owner = j.obj("owner")
        val stat = j.obj("stat")
        val parts = ArrayList<String>()
        if (owner.str("name").isNotBlank()) parts.add(owner.str("name"))
        if (stat.long("view") > 0) parts.add(formatCount(stat.long("view")) + "播放")
        val badge = j.obj("rcmd_reason").str("content")
        return VideoItem(
            kind = 0,
            bvid = j.str("bvid"),
            aid = j.long("aid"),
            cid = j.long("cid"),
            title = j.str("title"),
            cover = fixCover(j.str("pic")),
            subtitle = parts.joinToString(" · "),
            durationSec = parseDurationValue(j.get("duration")),
            badge = badge
        )
    }

    private fun parsePgc(j: JsonObject, seasonType: Int): VideoItem {
        var score = j.str("score")
        if (score.isBlank()) score = j.obj("rating").str("score")
        val parts = ArrayList<String>()
        if (j.str("index_show").isNotBlank()) parts.add(j.str("index_show"))
        if (score.isNotBlank() && score != "0.0") parts.add("评分 $score")
        val st = j.int("season_type").let { if (it > 0) it else seasonType }
        return VideoItem(
            kind = 1,
            seasonId = j.long("season_id"),
            title = j.str("title"),
            cover = fixCover(j.str("cover")),
            subtitle = parts.joinToString(" · "),
            badge = j.str("badge"),
            seasonType = st
        )
    }

    // ---------------- home feeds ----------------

    suspend fun popular(pn: Int, ps: Int = 20): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/popular",
            mapOf("ps" to ps.toString(), "pn" to pn.toString())
        )
        return r.obj("data").arr("list").objects().map { parseVideo(it) }
    }

    suspend fun ranking(rid: Int): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/ranking/v2",
            mapOf("rid" to rid.toString(), "type" to "all")
        )
        return r.obj("data").arr("list").objects().map { parseVideo(it) }
    }

    suspend fun newlist(rid: Int, pn: Int): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/newlist",
            mapOf("rid" to rid.toString(), "type" to "0", "ps" to "20", "pn" to pn.toString())
        )
        return r.obj("data").arr("archives").objects().map { parseVideo(it) }
    }

    suspend fun feedRcmd(idx: Int): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/index/top/feed/rcmd",
            mapOf("ps" to "12", "fresh_idx" to idx.toString())
        )
        return r.obj("data").arr("item").objects()
            .filter { it.str("goto") == "av" || it.str("goto").isEmpty() }
            .map { parseVideo(it) }
    }

    suspend fun pgcIndex(seasonType: Int, page: Int, order: Int = 3): List<VideoItem> {
        val params = linkedMapOf(
            "page" to page.toString(),
            "season_type" to seasonType.toString(),
            "pagesize" to "20",
            "type" to "1",
            "order" to order.toString(),
            "st" to "1",
            "sort" to "0",
            "season_version" to "-1",
            "spoken_language_type" to "-1",
            "area" to "-1",
            "is_finish" to "-1",
            "copyright" to "-1",
            "season_status" to "-1",
            "season_month" to "-1",
            "year" to "-1",
            "style_id" to "-1"
        )
        val r = api("https://api.bilibili.com", "/pgc/season/index/result", params)
        return r.obj("data").arr("list").objects().map { parsePgc(it, seasonType) }
    }

    // ---------------- detail ----------------

    suspend fun videoView(bvid: String): JsonObject {
        val r = api("https://api.bilibili.com", "/x/web-interface/view", mapOf("bvid" to bvid))
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "视频信息获取失败" })
        return r.obj("data")
    }

    suspend fun related(bvid: String): List<VideoItem> {
        val r = api("https://api.bilibili.com", "/x/web-interface/archive/related", mapOf("bvid" to bvid))
        return r.arr("data").objects().map { parseVideo(it) }
    }

    suspend fun pgcSeason(seasonId: Long): JsonObject {
        val r = api("https://api.bilibili.com", "/pgc/view/web/season", mapOf("season_id" to seasonId.toString()))
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "番剧信息获取失败" })
        return r.obj("result")
    }

    suspend fun history(): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/history/cursor",
            mapOf("ps" to "20", "type" to "archive")
        )
        if (r.int("code") != 0) return emptyList()
        return r.obj("data").arr("list").objects().map { j ->
            val h = j.obj("history")
            var bvid = j.str("bvid")
            if (bvid.isEmpty()) bvid = h.str("bvid")
            var aid = j.long("aid")
            if (aid == 0L) aid = h.long("oid")
            VideoItem(
                kind = 0,
                bvid = bvid,
                aid = aid,
                cid = j.long("cid"),
                title = j.str("title"),
                cover = fixCover(j.str("cover")),
                subtitle = j.str("author_name"),
                durationSec = j.long("duration"),
                badge = j.str("badge")
            )
        }
    }

    // ---------------- search ----------------

    suspend fun search(keyword: String, page: Int): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/wbi/search/type",
            mapOf(
                "search_type" to "video",
                "keyword" to keyword,
                "page" to page.toString(),
                "page_size" to "20"
            ),
            signed = true
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "搜索失败" })
        return r.obj("data").arr("result").objects().map { j ->
            val plain = j.str("title").replace(Regex("<[^>]+>"), "")
            val parts = ArrayList<String>()
            if (j.str("author").isNotBlank()) parts.add(j.str("author"))
            if (j.str("play").isNotBlank()) parts.add(j.str("play") + "播放")
            VideoItem(
                kind = 0,
                bvid = j.str("bvid"),
                aid = j.long("aid"),
                title = plain,
                cover = fixCover(j.str("pic")),
                subtitle = parts.joinToString(" · "),
                durationSec = parseDurationValue(j.get("duration"))
            )
        }
    }

    // ---------------- play url ----------------

    suspend fun play(ep: Episode, qn: Int, useDurl: Boolean = false): PlayData {
        val fnval = if (useDurl) "0" else "4048"
        val params = linkedMapOf(
            "cid" to ep.cid.toString(),
            "qn" to qn.toString(),
            "fnval" to fnval,
            "fnver" to "0",
            "fourk" to "1",
            "try_look" to "1"
        )
        val root: JsonObject
        if (ep.epId > 0) {
            params["ep_id"] = ep.epId.toString()
            if (ep.bvid.isNotEmpty()) params["bvid"] = ep.bvid
            root = api("https://api.bilibili.com", "/pgc/player/web/playurl", params, signed = true)
        } else {
            if (ep.bvid.isNotEmpty()) params["bvid"] = ep.bvid
            if (ep.aid > 0) params["aid"] = ep.aid.toString()
            root = api("https://api.bilibili.com", "/x/player/wbi/playurl", params, signed = true)
        }

        val data = when {
            root.has("data") && root.get("data").isJsonObject -> root.obj("data")
            root.has("result") && root.get("result").isJsonObject -> root.obj("result")
            else -> JsonObject()
        }
        if (root.int("code") != 0 || data.size() == 0) {
            val msg = root.str("message").ifEmpty { root.obj("result").str("message") }
            throw IOException(msg.ifEmpty { "获取播放地址失败" })
        }

        val qArr = data.arr("accept_quality")
        val dArr = data.arr("accept_description")
        val qs = ArrayList<Pair<Int, String>>()
        for (i in 0 until minOf(qArr.size(), dArr.size())) {
            try {
                qs.add(Pair(qArr.get(i).asInt, dArr.get(i).asString))
            } catch (_: Exception) {
            }
        }
        val dash = if (data.has("dash") && data.get("dash").isJsonObject) data.obj("dash") else null
        val durl = data.arr("durl").objects().mapNotNull { o ->
            val u = o.str("url")
            if (u.isNotEmpty()) u else null
        }
        var dur = data.long("timelength")
        if (dur <= 0L && dash != null) dur = dash.long("duration") * 1000
        val actualQn = data.int("quality").let { if (it > 0) it else qn }
        return PlayData(
            qn = actualQn,
            qualities = qs,
            dash = if (useDurl) null else dash,
            durl = durl,
            durationMs = dur
        )
    }

    // ---------------- login ----------------

    suspend fun qrGenerate(): Pair<String, String> {
        val r = api("https://passport.bilibili.com", "/x/passport-login/web/qrcode/generate")
        if (r.int("code") != 0) throw IOException("二维码获取失败")
        val d = r.obj("data")
        return Pair(d.str("url"), d.str("qrcode_key"))
    }

    suspend fun qrPoll(key: String): Pair<Int, String> {
        val r = api(
            "https://passport.bilibili.com", "/x/passport-login/web/qrcode/poll",
            mapOf("qrcode_key" to key)
        )
        val d = r.obj("data")
        return Pair(d.int("code"), d.str("url"))
    }

    // ---------------- danmaku ----------------

    suspend fun danmakuSeg(cid: Long, seg: Int): ByteArray = withContext(Dispatchers.IO) {
        val url = "https://api.bilibili.com/x/v2/dm/web/seg.so?type=1&oid=$cid&pid=0&segment_index=$seg"
        client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) ByteArray(0) else (resp.body?.bytes() ?: ByteArray(0))
        }
    }

    suspend fun danmakuAll(cid: Long, durationSec: Long): List<Danmaku> = coroutineScope {
        val segs = ((durationSec + 359) / 360).toInt().coerceIn(1, 120)
        (1..segs).map { i ->
            async(Dispatchers.IO) {
                try {
                    val bytes = danmakuSeg(cid, i)
                    if (bytes.isEmpty()) emptyList() else DanmakuParser.parse(bytes)
                } catch (_: Exception) {
                    emptyList<Danmaku>()
                }
            }
        }.awaitAll().flatten()
    }
}
