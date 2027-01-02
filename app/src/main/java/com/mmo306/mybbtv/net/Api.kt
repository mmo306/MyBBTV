package com.mmo306.mybbtv.net

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.fixCover
import com.mmo306.mybbtv.formatCount
import com.mmo306.mybbtv.model.PlayData
import com.mmo306.mybbtv.model.VideoItem
import com.mmo306.mybbtv.player.Danmaku
import com.mmo306.mybbtv.player.DanmakuParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object Api {
    const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private lateinit var prefs: SharedPreferences
    private var buvidChecked = false
    private val buvidMutex = kotlinx.coroutines.sync.Mutex()
    private val wbiMutex = kotlinx.coroutines.sync.Mutex()

    const val APP_UA = "Mozilla/5.0 BiliDroid/8.43.0 (bbcallen@gmail.com) os/android model/Pixel 6 mobi_app/android build/8430300 channel/master innerVer/8430300 osVer/13 network/2"

    private var cachedClient: OkHttpClient? = null
    private var clientKey: String = ""

    val client: OkHttpClient
        get() {
            val key = Prefs.http2.toString() + "|" + Prefs.proxy
            val c = cachedClient
            if (c != null && key == clientKey) return c
            val b = OkHttpClient.Builder()
                .dns(Net.ipv4Dns)
                .cookieJar(CookieStore)
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .connectionPool(okhttp3.ConnectionPool(6, 5, TimeUnit.MINUTES))
                .addInterceptor { chain ->
                    val orig = chain.request()
                    val req = orig.newBuilder()
                        .header("User-Agent", orig.header("User-Agent") ?: UA)
                        .header("Referer", orig.header("Referer") ?: "https://www.bilibili.com/")
                        .header("Origin", "https://www.bilibili.com")
                        .header("Accept", orig.header("Accept") ?: "application/json, text/plain, */*")
                        .build()
                    chain.proceed(req)
                }
            if (!Prefs.http2) b.protocols(listOf(Protocol.HTTP_1_1))
            val px = parseProxy()
            if (px != null) b.proxy(px)
            val nc = b.build()
            cachedClient = nc
            clientKey = key
            return nc
        }

    /** 空降助手等第三方服务专用客户端（不带 B站 Referer / Cookie） */
    private val thirdPartyClient: OkHttpClient by lazy {
        val b = OkHttpClient.Builder()
            .dns(Net.ipv4Dns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
        if (!Prefs.http2) b.protocols(listOf(Protocol.HTTP_1_1))
        parseProxy()?.let { b.proxy(it) }
        b.build()
    }

    private fun parseProxy(): Proxy? {
        val s = Prefs.proxy
        if (s.isEmpty()) return null
        val i = s.lastIndexOf(':')
        if (i <= 0) return null
        val host = s.substring(0, i).trim()
        val port = s.substring(i + 1).trim().toIntOrNull() ?: return null
        return try {
            Proxy(Proxy.Type.HTTP, InetSocketAddress(host, port))
        } catch (_: Exception) {
            null
        }
    }

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("app", Context.MODE_PRIVATE)
        CookieStore.init(ctx)
    }

    fun isLogin(): Boolean = prefs.getBoolean("isLogin", false)
    fun loginName(): String = prefs.getString("uname", "") ?: ""
    fun loginMid(): Long = prefs.getLong("mid", 0L)
    fun loginFace(): String = prefs.getString("face", "") ?: ""
    fun loginLevel(): String = prefs.getString("level", "") ?: ""
    fun loginLevelInt(): Int = loginLevel().toIntOrNull() ?: 0

    /** 会员类型：0 无 1 月度大会员 2 年度大会员 */
    fun loginVipType(): Int = prefs.getInt("vip_type", 0)
    fun loginVipStatus(): Int = prefs.getInt("vip_status", 0)
    fun loginVipLabel(): String = prefs.getString("vip_label", "") ?: ""
    fun loginCoins(): Int = prefs.getInt("coin", 0)

    fun logout() {
        CookieStore.clear()
        prefs.edit().putBoolean("isLogin", false).putString("uname", "").apply()
    }

    // ---------------- base network ----------------

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private suspend fun getJson(url: String): JsonObject = withContext(Dispatchers.IO) {
        var lastErr: IOException? = null
        val attempts = Prefs.retryCount.coerceIn(0, 5) + 1
        for (a in 1..attempts) {
            try {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string() ?: ""
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    try {
                        return@withContext JsonParser.parseString(text).asJsonObject
                    } catch (e: Exception) {
                        throw IOException("接口返回异常")
                    }
                }
            } catch (e: IOException) {
                lastErr = e
                if (a < attempts) {
                    try {
                        Thread.sleep((Prefs.retryIntervalMs.toLong()) * a)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        throw lastErr ?: IOException("网络异常")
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
        buvidMutex.withLock {
            if (buvidChecked) return
            buvidChecked = true
            if (CookieStore.get("buvid3") != null) return
            doEnsureBuvid()
        }
    }

    private suspend fun doEnsureBuvid() {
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
        wbiMutex.withLock {
            if (Wbi.ready() && System.currentTimeMillis() - Wbi.fetchedAt < 6 * 3600_000L) return
            try {
                refreshNav()
            } catch (_: Exception) {
            }
        }
    }

    /** 刷新登录态与 wbi key（nav 接口） */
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
            .putString("level", if (login) d.obj("level_info").int("current_level").toString() else "")
            .putLong("mid", if (login) d.long("mid") else 0L)
            .putInt("vip_type", if (login) d.int("vipType") else 0)
            .putInt("vip_status", if (login) d.int("vipStatus") else 0)
            .putString("vip_label", if (login) d.obj("vip_label").str("text") else "")
            .putInt("coin", if (login) d.int("money") else 0)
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
        return VideoItem(
            bvid = j.str("bvid"),
            aid = j.long("aid").let { if (it > 0) it else j.long("id") },
            cid = j.long("cid"),
            title = j.str("title"),
            cover = fixCover(j.str("pic")),
            subtitle = parts.joinToString(" · "),
            durationSec = parseDurationValue(j.get("duration")),
            badge = j.obj("rcmd_reason").str("content"),
            ownerName = owner.str("name"),
            ownerMid = owner.long("mid"),
            ownerFace = fixCover(owner.str("face")),
            viewCount = stat.long("view"),
            likeCount = stat.long("like"),
            danmakuCount = stat.long("danmaku"),
            replyCount = stat.long("reply"),
            coinCount = stat.long("coin"),
            favCount = stat.long("favorite")
        )
    }

    // ---------------- feeds ----------------

    /** 首页推荐流：按设置选择来源（0 Web 端 / 1 桌面端 PC / 2 App 端） */
    suspend fun feedRcmd(idx: Int, ps: Int = 10, source: Int = Prefs.feedSource): List<VideoItem> {
        return when (source) {
            1 -> feedRcmdDesktop(idx, ps)
            2 -> try {
                val l = feedRcmdApp(idx)
                if (l.isNotEmpty()) l else feedRcmdWeb(idx, ps)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                feedRcmdWeb(idx, ps)
            }
            else -> feedRcmdWeb(idx, ps)
        }
    }

    private suspend fun feedRcmdWeb(idx: Int, ps: Int): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/wbi/index/top/feed/rcmd",
            linkedMapOf(
                "version" to "1",
                "feed_version" to "V8",
                "homepage_ver" to "1",
                "ps" to ps.toString(),
                "fresh_idx" to idx.toString(),
                "brush" to idx.toString(),
                "fresh_type" to "4"
            ),
            signed = true
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "推荐加载失败" })
        return r.obj("data").arr("item").objects()
            .filter { it.str("goto") == "av" }
            .map { parseVideo(it) }
    }

    /** 桌面端 / PC：同一公开网页接口，按 Windows 客户端首页的参数组合请求 */
    private suspend fun feedRcmdDesktop(idx: Int, ps: Int): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/wbi/index/top/feed/rcmd",
            linkedMapOf(
                "plat" to "1",
                "feed_version" to "V1",
                "ps" to ps.toString(),
                "fresh_idx" to idx.toString(),
                "fresh_type" to (if (idx <= 1) "0" else "4"),
                "x_num" to "3",
                "y_num" to "4",
                "pc_wx_install" to "0",
                "pc_wx_gm_install" to "0"
            ),
            signed = true
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "推荐加载失败" })
        return r.obj("data").arr("item").objects()
            .filter { it.str("goto") == "av" }
            .map { parseVideo(it) }
    }

    /** App 端推荐流 */
    private suspend fun feedRcmdApp(idx: Int): List<VideoItem> {
        val params = linkedMapOf(
            "build" to "8430300", "c_locale" to "zh_CN", "channel" to "master", "column" to "2",
            "device" to "phone", "device_name" to "android", "device_type" to "0",
            "disable_rcmd" to "0", "flush" to "8", "fnval" to "976", "fnver" to "0",
            "force_host" to "2", "fourk" to "1", "guidance" to "1", "https_url_req" to "1",
            "idx" to idx.toString(), "mobi_app" to "android_i", "network" to "wifi",
            "platform" to "android", "player_net" to "1",
            "pull" to (if (idx <= 1) "true" else "false"), "qn" to "32",
            "recsys_mode" to "0", "s_locale" to "zh_CN", "splash_id" to "", "voice_balance" to "0"
        )
        val url = "https://api.bilibili.com/x/v2/feed/index?" + params.entries.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }
        val root = withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url)
                .header("User-Agent", APP_UA)
                .header("buvid", CookieStore.get("buvid3") ?: "")
                .header("fp_local", "1111111111111111111111111111111111111111111111111111111111111111")
                .header("fp_remote", "1111111111111111111111111111111111111111111111111111111111111111")
                .header("session_id", "11111111")
                .header("env", "prod")
                .header("app-key", "android_hd")
                .build()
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
        if (root.int("code") != 0) throw IOException(root.str("message").ifEmpty { "推荐加载失败" })
        return root.obj("data").arr("items").objects()
            .filter { it.str("card_goto") == "av" }
            .map { j ->
                val pa = j.obj("player_args")
                val args = j.obj("args")
                var aid = pa.long("aid")
                if (aid <= 0L) aid = j.str("param").toLongOrNull() ?: 0L
                VideoItem(
                    bvid = j.str("bvid"),
                    aid = aid,
                    cid = pa.long("cid"),
                    title = j.str("title"),
                    cover = fixCover(j.str("cover")),
                    subtitle = "",
                    durationSec = pa.long("duration"),
                    badge = j.str("rcmd_reason"),
                    ownerName = args.str("up_name"),
                    ownerMid = args.long("up_id"),
                    viewCount = 0,
                    likeCount = 0
                )
            }
    }

    /** 同时在看人数（字符串，如 "600+"） */
    suspend fun viewerCount(bvid: String, cid: Long): String {
        return try {
            val r = api(
                "https://api.bilibili.com", "/x/player/online/total",
                mapOf("bvid" to bvid, "cid" to cid.toString()),
                signed = true
            )
            if (r.int("code") != 0) "" else r.obj("data").str("total")
        } catch (_: Exception) {
            ""
        }
    }

    /** 空降助手（BilibiliSponsorBlock）片段列表 */
    suspend fun sponsorSegments(bvid: String, cid: Long): List<com.mmo306.mybbtv.model.SponsorSeg> {
        val meta = com.mmo306.mybbtv.model.SponsorMeta.entries.associateBy { it.key }
        return try {
            val url = "https://bsb.prts.cc/api/skipSegments?videoID=" + enc(bvid) + "&cid=" + cid
            val arr = withContext(Dispatchers.IO) {
                val req = Request.Builder().url(url)
                    .header("Accept", "application/json")
                    .header("User-Agent", "MyBBTV/2.2")
                    .build()
                thirdPartyClient.newCall(req).execute().use { resp ->
                    val text = resp.body?.string() ?: ""
                    if (!resp.isSuccessful) return@use com.google.gson.JsonArray()
                    try {
                        JsonParser.parseString(text)
                    } catch (_: Exception) {
                        com.google.gson.JsonArray()
                    }
                }
            }
            if (!arr.isJsonArray) return emptyList()
            val out = ArrayList<com.mmo306.mybbtv.model.SponsorSeg>()
            for (e in arr.asJsonArray) {
                if (!e.isJsonObject) continue
                val o = e.asJsonObject
                val act = o.str("actionType")
                if (act.isNotEmpty() && act != "skip") continue
                val seg = o.arr("segment")
                if (seg.size() < 2) continue
                val st = seg.get(0).asFloat
                val en = seg.get(1).asFloat
                val cat = o.str("category")
                val m = meta[cat]
                out.add(
                    com.mmo306.mybbtv.model.SponsorSeg(
                        category = cat,
                        name = m?.label ?: cat,
                        desc = m?.desc ?: "",
                        start = st,
                        end = en,
                        uuid = o.str("UUID")
                    )
                )
            }
            out.sortedBy { it.start }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 空降助手服务器是否正常 */
    suspend fun sponsorReady(): Boolean {
        return try {
            withContext(Dispatchers.IO) {
                val req = Request.Builder().url("https://bsb.prts.cc/api/ready")
                    .header("User-Agent", "MyBBTV/2.2")
                    .build()
                thirdPartyClient.newCall(req).execute().use { resp -> resp.isSuccessful }
            }
        } catch (_: Exception) {
            false
        }
    }

    /** 上报已观看片段（跳过次数统计跟踪） */
    suspend fun reportSponsorViewed(uuid: String) {
        if (uuid.isEmpty()) return
        try {
            withContext(Dispatchers.IO) {
                val body = okhttp3.FormBody.Builder().add("UUID", uuid).build()
                val req = Request.Builder().url("https://bsb.prts.cc/api/viewedVideoSponsorTime")
                    .header("User-Agent", "MyBBTV/2.2")
                    .post(body).build()
                thirdPartyClient.newCall(req).execute().close()
            }
        } catch (_: Exception) {
        }
    }

    // 启动预热：并行拿 buvid 与 wbi key，缩短首次进入推荐流时间
    suspend fun warmUp() {
        try {
            coroutineScope {
                launch {
                    try {
                        ensureBuvidOnce()
                    } catch (_: Exception) {
                    }
                }
                launch {
                    try {
                        refreshNav()
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    /** 视频详情（wbi 签名版，未签名接口会被风控返回 HTML） */
    suspend fun videoDetail(bvid: String): JsonObject {
        val r = api("https://api.bilibili.com", "/x/web-interface/wbi/view", mapOf("bvid" to bvid), signed = true)
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "视频信息获取失败" })
        return r.obj("data")
    }

    /** 热门视频 */
    suspend fun popular(pn: Int, ps: Int = 20): List<VideoItem> {
        val r = api("https://api.bilibili.com", "/x/web-interface/popular", mapOf("ps" to ps.toString(), "pn" to pn.toString()))
        return r.obj("data").arr("list").objects().map { parseVideo(it) }
    }

    /** 分区排行榜 */
    suspend fun ranking(rid: Int): List<VideoItem> {
        val r = api("https://api.bilibili.com", "/x/web-interface/ranking/v2", mapOf("rid" to rid.toString(), "type" to "all"))
        return r.obj("data").arr("list").objects().map { parseVideo(it) }
    }

    /** 分区最新投稿 */
    suspend fun newlist(rid: Int, pn: Int): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/newlist",
            mapOf("rid" to rid.toString(), "type" to "0", "ps" to "20", "pn" to pn.toString())
        )
        return r.obj("data").arr("archives").objects().map { parseVideo(it) }
    }

    /** UP 主投稿视频（按发布时间倒序） */
    private fun md5Hex(str: String): String {
        val d = java.security.MessageDigest.getInstance("MD5").digest(str.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }

    /** UP 主投稿（App 接口，风控较松）：/x/v2/space/archive/cursor */
    private suspend fun userVideosAppPage(mid: Long, ps: Int, aidCursor: String): List<VideoItem> = withContext(Dispatchers.IO) {
        val params = sortedMapOf<String, String>()
        params["appkey"] = "dfca71928277209b"
        params["build"] = "8430300"
        params["channel"] = "master"
        params["c_locale"] = "zh_CN"
        params["mobi_app"] = "android"
        params["order"] = "pubdate"
        params["platform"] = "android"
        if (aidCursor.isNotEmpty()) params["aid"] = aidCursor
        params["ps"] = ps.toString()
        params["qn"] = "80"
        params["s_locale"] = "zh_CN"
        params["statistics"] = "{\"appId\":1,\"platform\":3,\"version\":\"8.43.0\",\"abtest\":\"\"}"
        params["ts"] = (System.currentTimeMillis() / 1000).toString()
        params["version"] = "8.43.0"
        params["vmid"] = mid.toString()
        val query = params.entries.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }
        val sign = md5Hex(query + "b5475a8825547a4fc26c7d518eaaa02e")
        val url = "https://app.bilibili.com/x/v2/space/archive/cursor?$query&sign=$sign"
        val req = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 BiliDroid/8.43.0 (bbcallen@gmail.com) os/android model/android mobi_app/android build/8430300 channel/master innerVer/8430300 osVer/15 network/2")
            .header("Referer", "https://www.bilibili.com/")
            .build()
        val text = client.newCall(req).execute().use { resp -> resp.body?.string() ?: "" }
        val r = try { JsonParser.parseString(text).asJsonObject } catch (_: Exception) { JsonObject() }
        com.mmo306.mybbtv.AppLog.d("Api.userVideos", "app aid=$aidCursor code=" + r.int("code") + " msg=" + r.str("message") + " n=" + r.obj("data").arr("item").size() + " hasNext=" + r.obj("data").get("has_next"))
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "App 投稿接口失败" })
        val items = r.obj("data").arr("item").objects()
        items.map { j ->
            val stat = j.obj("stat")
            val owner = j.obj("owner")
            val aid = j.str("param").toLongOrNull() ?: j.long("aid")
            VideoItem(
                bvid = j.str("bvid"),
                aid = aid,
                cid = j.long("first_cid").let { if (it > 0) it else j.long("cid") },
                title = j.str("title"),
                cover = fixCover(j.str("cover")),
                subtitle = "",
                durationSec = j.long("duration"),
                ownerName = owner.str("name").ifEmpty { j.str("author") },
                ownerMid = owner.long("mid").let { if (it > 0) it else mid },
                viewCount = stat.long("play").let { if (it > 0) it else j.long("play") },
                pubdate = j.long("ctime")
            )
        }
    }

    private suspend fun userVideosApp(mid: Long, ps: Int): List<VideoItem> {
        val out = ArrayList<VideoItem>()
        val seen = HashSet<String>()
        var aidCursor = ""
        var pages = 0
        while (pages < 20) {
            val page = try {
                userVideosAppPage(mid, ps, aidCursor)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            if (page.isEmpty()) break
            var added = 0
            for (v in page) {
                if (v.bvid.isNotEmpty() && seen.add(v.bvid)) {
                    out.add(v)
                    added++
                }
            }
            pages++
            if (added == 0) break
            val lastAid = page.lastOrNull()?.aid ?: 0L
            if (lastAid <= 0L) break
            val nextCursor = lastAid.toString()
            if (nextCursor == aidCursor) break
            aidCursor = nextCursor
        }
        return out
    }

    suspend fun userVideos(mid: Long, ps: Int = 30): List<VideoItem> {
        if (mid <= 0L) return emptyList()
        // 1) 优先 App 接口
        val appList = try {
            userVideosApp(mid, ps)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (appList.isNotEmpty()) return appList
        // 2) Web 空间接口（wbi + 完整 dm 参数）
        var r = try {
            api(
                "https://api.bilibili.com", "/x/space/wbi/arc/search",
                linkedMapOf(
                    "mid" to mid.toString(),
                    "ps" to ps.toString(),
                    "tid" to "0",
                    "pn" to "1",
                    "keyword" to "",
                    "order" to "pubdate",
                    "platform" to "web",
                    "web_location" to "1550101",
                    "order_avoided" to "true",
                    "dm_img_list" to "[]",
                    "dm_img_str" to "V2ViR0wgMS4wIChPcGVuR0wgRVMgMi4wIENocm9taXVtKQ",
                    "dm_cover_img_str" to "QU5HTEUgKEludGVsLCBJbnRlbChSKSBVSEQgR3JhcGhpY3MgNjMwLCBPcGVuR0wgNC41KUdvb2dsZSBJbmMuIChJbnRlbC",
                    "dm_img_inter" to "{\"ds\":[],\"wh\":[0,0,0],\"of\":[0,0,0]}"
                ),
                signed = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            JsonObject()
        }
        if (r.int("code") != 0 || r.obj("data").obj("list").arr("vlist").size() == 0) {
            r = try {
                api(
                    "https://api.bilibili.com", "/x/space/arc/search",
                    linkedMapOf(
                        "mid" to mid.toString(), "ps" to ps.toString(), "tid" to "0", "pn" to "1",
                        "keyword" to "", "order" to "pubdate", "platform" to "web", "jsonp" to "jsonp"
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                JsonObject()
            }
        }
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "获取 UP 主视频失败" })
        val vlist = r.obj("data").obj("list").arr("vlist").objects()
        return vlist.map { j ->
            VideoItem(
                bvid = j.str("bvid"),
                aid = j.long("aid"),
                cid = j.long("cid"),
                title = j.str("title"),
                cover = fixCover(j.str("pic")),
                subtitle = "",
                durationSec = parseDurationValue(j.get("length")),
                ownerName = j.obj("author").str("name"),
                ownerMid = mid,
                viewCount = j.obj("stat").long("view")
            )
        }
    }

    /** 相关推荐 */
    suspend fun related(bvid: String): List<VideoItem> {
        val r = api("https://api.bilibili.com", "/x/web-interface/archive/related", mapOf("bvid" to bvid))
        return r.arr("data").objects().map { parseVideo(it) }
    }

    /** 观看历史 */
    suspend fun history(max: Long = 0L, viewAt: Long = 0L): com.mmo306.mybbtv.model.HistoryResult {
        // 观看历史：/x/web-interface/history/cursor（type=all, ps=20, max, view_at 游标翻页）
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/history/cursor",
            linkedMapOf(
                "type" to "all",
                "ps" to "20",
                "max" to max.toString(),
                "view_at" to viewAt.toString()
            )
        )
        val d = r.obj("data")
        val list = d.arr("list").objects()
        try {
            if (list.isNotEmpty()) {
                val f = list[0]
                com.mmo306.mybbtv.AppLog.d(
                    "Api.history",
                    "code=" + r.int("code") + " n=" + list.size + " keys=" + f.keySet() +
                        " title=" + f.str("title") + " hasHistory=" + f.has("history")
                )
            }
        } catch (_: Exception) {
        }
        if (r.int("code") != 0) return com.mmo306.mybbtv.model.HistoryResult()
        val out = ArrayList<VideoItem>()
        for (j in list) {
            val h = j.obj("history")
            var bvid = h.str("bvid")
            if (bvid.isEmpty()) bvid = j.str("bvid")
            var aid = h.long("oid")
            if (aid <= 0L) aid = j.long("aid")
            var cid = h.long("cid")
            if (cid <= 0L) cid = j.long("cid")
            if (bvid.isEmpty()) continue
            val dur = j.long("duration")
            val prog = j.long("progress").let { if (it < 0) dur else it }
            out.add(
                VideoItem(
                    bvid = bvid,
                    aid = aid,
                    cid = cid,
                    title = j.str("title"),
                    cover = fixCover(j.str("cover")),
                    durationSec = dur,
                    ownerName = j.str("author_name").ifEmpty { j.str("author") },
                    pubdate = j.long("view_at"),
                    watchedSec = prog.coerceAtLeast(0),
                    historyKid = j.str("kid")
                )
            )
        }
        val cursor = d.obj("cursor")
        val nextMax = cursor.long("max")
        val nextViewAt = cursor.long("view_at")
        val hasMore = out.isNotEmpty() && (nextMax > 0L || nextViewAt > 0L) &&
            !(nextMax == max && nextViewAt == viewAt && max != 0L)
        return com.mmo306.mybbtv.model.HistoryResult(out, nextMax, nextViewAt, hasMore)
    }

    /** 稍后再看列表 */
    suspend fun laterList(page: Int = 1): List<VideoItem> {
        val params = linkedMapOf(
            "pn" to page.toString(),
            "ps" to "20",
            "viewed" to "0",
            "key" to "",
            "asc" to "false",
            "need_split" to "true",
            "web_location" to "333.881"
        )
        val r = api("https://api.bilibili.com", "/x/v2/history/toview/web", params, signed = true)
        val list = r.obj("data").arr("list").objects()
        try {
            com.mmo306.mybbtv.AppLog.d(
                "Api.later",
                "code=" + r.int("code") + " n=" + list.size + " msg=" + r.str("message") +
                    (if (list.isNotEmpty()) " keys=" + list[0].keySet() else "")
            )
        } catch (_: Exception) {
        }
        if (r.int("code") != 0) return emptyList()
        return list.mapNotNull { j ->
            val bvid = j.str("bvid")
            if (bvid.isEmpty()) return@mapNotNull null
            val owner = j.obj("owner")
            val stat = j.obj("stat")
            VideoItem(
                bvid = bvid,
                aid = j.long("aid"),
                cid = j.long("cid"),
                title = j.str("title"),
                cover = fixCover(j.str("pic").ifEmpty { j.str("cover") }),
                durationSec = j.long("duration"),
                ownerName = owner.str("name").ifEmpty { j.str("author") },
                viewCount = stat.long("view").let { if (it > 0) it else j.long("videos") },
                pubdate = j.long("add_at")
            )
        }
    }

    /** 加入稍后再看 */
    suspend fun laterAdd(aid: Long, bvid: String): Boolean {
        var last = ""
        val variants = ArrayList<Pair<String, Map<String, String>>>()
        if (bvid.isNotEmpty()) variants.add("bvid" to mapOf("bvid" to bvid, "csrf" to csrf()))
        if (aid > 0L) variants.add("aid" to mapOf("aid" to aid.toString(), "csrf" to csrf()))
        if (bvid.isNotEmpty() && aid > 0L) variants.add("both" to mapOf("aid" to aid.toString(), "bvid" to bvid, "csrf" to csrf()))
        for ((tag, p) in variants) {
            try {
                val r = postForm("https://api.bilibili.com", "/x/v2/history/toview/add", p)
                com.mmo306.mybbtv.AppLog.d("Api.laterAdd", "tag=$tag aid=$aid bvid=$bvid code=" + r.int("code") + " msg=" + r.str("message"))
                if (r.int("code") == 0) return true
                last = r.str("message")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e.message ?: ""
            }
        }
        throw IOException(last.ifEmpty { "加入稍后再看失败" })
    }

    /** 移出稍后再看 */
    suspend fun laterDel(aid: Long): Boolean {
        var last = ""
        val variants = ArrayList<Pair<String, Map<String, String>>>()
        variants.add("del" to mapOf("aid" to aid.toString(), "csrf" to csrf()))
        variants.add("dels" to mapOf("resources" to aid.toString(), "csrf" to csrf()))
        for ((tag, p) in variants) {
            val path = if (tag == "dels") "/x/v2/history/toview/v2/dels" else "/x/v2/history/toview/del"
            try {
                val r = postForm("https://api.bilibili.com", path, p)
                com.mmo306.mybbtv.AppLog.d("Api.laterDel", "tag=$tag aid=$aid code=" + r.int("code") + " msg=" + r.str("message"))
                if (r.int("code") == 0) return true
                last = r.str("message")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e.message ?: ""
            }
        }
        throw IOException(last.ifEmpty { "移出稍后再看失败" })
    }

    /** 删除单条观看历史 */
    suspend fun delHistory(kid: String): Boolean {
        val r = postForm(
            "https://api.bilibili.com", "/x/v2/history/delete",
            mapOf("kid" to kid, "jsonp" to "jsonp", "csrf" to csrf())
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "删除历史失败" })
        return true
    }

    /** 上报观看历史 */
    suspend fun historyReport(aid: Long, type: Int = 3): Boolean {
        val r = postForm(
            "https://api.bilibili.com", "/x/v2/history/report",
            mapOf("aid" to aid.toString(), "type" to type.toString(), "csrf" to csrf())
        )
        return r.int("code") == 0
    }

    /** 上报播放进度（web heartbeat） */
    suspend fun heartBeat(bvid: String, cid: Long, playedSec: Long): Boolean {
        val r = postForm(
            "https://api.bilibili.com", "/x/click-interface/web/heartbeat",
            mapOf(
                "bvid" to bvid,
                "cid" to cid.toString(),
                "played_time" to playedSec.toString(),
                "type" to "3",
                "csrf" to csrf()
            )
        )
        com.mmo306.mybbtv.AppLog.d("Api.report", "heartbeat bvid=$bvid cid=$cid t=$playedSec code=" + r.int("code") + " msg=" + r.str("message"))
        return r.int("code") == 0
    }

    /** 全部收藏夹（创建的 + 收藏的） */
    suspend fun favFolders(): List<com.mmo306.mybbtv.model.FavFolder> {
        val out = ArrayList<com.mmo306.mybbtv.model.FavFolder>()
        val mid = loginMid()
        if (mid <= 0L) return out
        try {
            val r = api(
                "https://api.bilibili.com", "/x/v3/fav/folder/created/list-all",
                mapOf("up_mid" to mid.toString(), "web_location" to "333.1387"),
                signed = true
            )
            for (f in r.obj("data").arr("list").objects()) {
                val id = f.long("id")
                if (id <= 0L) continue
                out.add(
                    com.mmo306.mybbtv.model.FavFolder(
                        id = id,
                        title = f.str("title").ifEmpty { "未命名收藏夹" },
                        count = f.int("media_count"),
                        isDefault = f.int("fav_state") != 0 && out.isEmpty()
                    )
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        try {
            val r = api(
                "https://api.bilibili.com", "/x/v3/fav/folder/collected/list",
                mapOf("up_mid" to mid.toString(), "pn" to "1", "ps" to "100", "platform" to "web"),
                signed = true
            )
            for (f in r.obj("data").arr("list").objects()) {
                val id = f.long("id")
                if (id <= 0L || out.any { it.id == id }) continue
                out.add(
                    com.mmo306.mybbtv.model.FavFolder(
                        id = id,
                        title = f.str("title").ifEmpty { "未命名收藏夹" },
                        count = f.int("media_count")
                    )
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        return out
    }

    /** 收藏夹：默认收藏夹（第一个）id */
    suspend fun favFolderId(): Long {
        val r = api(
            "https://api.bilibili.com", "/x/v3/fav/folder/created/list-all",
            mapOf("up_mid" to loginMid().toString())
        )
        if (r.int("code") != 0) return 0L
        return r.obj("data").arr("list").objects().firstOrNull()?.long("id") ?: 0L
    }

    /** 收藏夹内容 */
    suspend fun favList(folderId: Long, pn: Int): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/v3/fav/resource/list",
            linkedMapOf("media_id" to folderId.toString(), "pn" to pn.toString(), "ps" to "20", "keyword" to "", "order" to "mtime", "type" to "0", "tid" to "0", "platform" to "web")
        )
        if (r.int("code") != 0) return emptyList()
        return r.obj("data").arr("medias").objects().map { j ->
            val upper = j.obj("upper")
            VideoItem(
                bvid = j.str("bvid"),
                aid = j.long("id"),
                title = j.str("title"),
                cover = fixCover(j.str("cover")),
                durationSec = j.long("duration"),
                ownerName = upper.str("name"),
                ownerMid = upper.long("mid"),
                viewCount = j.obj("cnt_info").long("play"),
                badge = j.str("bvid")
            )
        }
    }

    /** 关注 / 取消关注 UP 主 */
    /** 查询是否已关注该 UP 主 */
    suspend fun relationFollowed(mid: Long): Boolean {
        if (mid <= 0L) return false
        return try {
            val r = api(
                "https://api.bilibili.com", "/x/relation",
                mapOf("fid" to mid.toString(), "jsonp" to "jsonp")
            )
            if (r.int("code") != 0) return false
            val attr = r.obj("data").int("attribute")
            attr == 2 || attr == 6
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun follow(mid: Long, on: Boolean = true): Boolean {
        val r = postForm(
            "https://api.bilibili.com", "/x/relation/modify",
            mapOf("fid" to mid.toString(), "act" to (if (on) "1" else "2"), "re_src" to "11", "csrf" to csrf())
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { if (on) "关注失败" else "取消关注失败" })
        return true
    }

    // ---------------- search ----------------

    suspend fun search(keyword: String, page: Int, order: String = "totalrank"): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/x/web-interface/wbi/search/type",
            linkedMapOf(
                "search_type" to "video",
                "keyword" to keyword,
                "page" to page.toString(),
                "page_size" to "20",
                "order" to order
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
                bvid = j.str("bvid"),
                aid = j.long("aid"),
                title = plain,
                cover = fixCover(j.str("pic")),
                subtitle = parts.joinToString(" · "),
                durationSec = parseDurationValue(j.get("duration")),
                ownerName = j.str("author")
            )
        }
    }

    /** 搜索联想词 */
    suspend fun searchSuggest(term: String): List<String> {
        if (term.isBlank()) return emptyList()
        return try {
            val url = "https://s.search.bilibili.com/main/suggest?term=" + enc(term)
            val arr = withContext(Dispatchers.IO) {
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string() ?: ""
                    val root = try {
                        JsonParser.parseString(text).asJsonObject
                    } catch (_: Exception) {
                        JsonObject()
                    }
                    root.obj("result").arr("tag")
                }
            }
            arr.objects().mapNotNull { j ->
                val v = j.str("term").ifEmpty { j.str("value") }
                if (v.isNotEmpty()) v else null
            }.distinct().take(12)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 搜索影视（番剧 / 影视） */
    suspend fun searchPgc(keyword: String, bangumiOnly: Boolean = false): List<VideoItem> {
        val out = ArrayList<VideoItem>()
        for (t in if (bangumiOnly) listOf("media_bangumi") else listOf("media_bangumi", "media_ft")) {
            try {
                val r = api(
                    "https://api.bilibili.com", "/x/web-interface/wbi/search/type",
                    linkedMapOf(
                        "search_type" to t,
                        "keyword" to keyword,
                        "page" to "1",
                        "page_size" to "20"
                    ),
                    signed = true
                )
                if (r.int("code") != 0) continue
                for (j in r.obj("data").arr("result").objects()) {
                    val title = j.str("title").replace(Regex("<[^>]+>"), "")
                    val sub = ArrayList<String>()
                    val desc = j.str("desc")
                    if (desc.isNotBlank()) sub.add(desc)
                    val styles = j.str("styles")
                    if (styles.isNotBlank()) sub.add(styles)
                    val score = j.obj("rating").str("score")
                    if (score.isNotBlank() && score != "0.0") sub.add("评分 " + score)
                    out.add(
                        VideoItem(
                            title = title,
                            cover = fixCover(j.str("cover")),
                            subtitle = sub.joinToString(" · "),
                            seasonId = j.long("season_id"),
                            badge = j.str("season_type_name").ifEmpty { "影视" },
                            kind = 1
                        )
                    )
                }
            } catch (_: Exception) {
            }
        }
        return out
    }

    // ---------------- 番剧 / 影视 ----------------

    private fun parsePgcEpisode(j: JsonObject, seasonId: Long, seasonTitle: String, seasonCover: String): VideoItem? {
        val epId = j.long("id").let { if (it > 0) it else j.long("ep_id") }
        if (epId <= 0L) return null
        val lt = j.str("long_title")
        val st = j.str("title")
        val durMs = j.long("duration")
        val cover = fixCover(j.str("cover")).ifEmpty { seasonCover }
        return VideoItem(
            kind = 2,
            seasonId = seasonId,
            epId = epId,
            bvid = j.str("bvid"),
            aid = j.long("aid"),
            cid = j.long("cid"),
            title = if (lt.isNotBlank()) lt else st,
            cover = cover,
            durationSec = if (durMs > 100000L) durMs / 1000 else durMs,
            subtitle = seasonTitle,
            badge = j.str("badge").ifEmpty { seasonTitle }
        )
    }

    /** 番剧 / 影视排行：seasonType 1 番剧 4 国创 2 电影 3 纪录片 5 电视剧 */
    suspend fun pgcRank(seasonType: Int = 1, day: Int = 3): List<VideoItem> {
        val r = api(
            "https://api.bilibili.com", "/pgc/web/rank/list",
            linkedMapOf("day" to day.toString(), "season_type" to seasonType.toString()),
            signed = true
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "请求错误" })
        val arr = r.obj("result").arr("list")
        val out = ArrayList<VideoItem>()
        for (j in arr.objects()) {
            val url = j.str("url")
            val sid = Regex("ss(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()
                ?: j.long("season_id").takeIf { it > 0L }
                ?: 0L
            val title = j.str("title").replace(Regex("<[^>]+>"), "")
            val parts = ArrayList<String>()
            val stat = j.obj("stat")
            if (stat.long("follow") > 0) parts.add(formatCount(stat.long("follow")) + "追番")
            if (stat.long("view") > 0) parts.add(formatCount(stat.long("view")) + "播放")
            out.add(
                VideoItem(
                    kind = 1,
                    seasonId = sid,
                    title = title,
                    cover = fixCover(j.str("cover")),
                    subtitle = parts.joinToString(" · "),
                    badge = j.obj("new_ep").str("index_show").ifEmpty { "番剧" },
                    ownerName = j.str("subTitle").ifEmpty { "" }
                )
            )
        }
        return out
    }

    /** 番剧 / 影视详情：返回该季全部剧集 */
    suspend fun pgcEpisodes(seasonId: Long): List<VideoItem> {
        if (seasonId <= 0L) return emptyList()
        val r = api("https://api.bilibili.com", "/pgc/view/web/season", mapOf("season_id" to seasonId.toString()))
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "获取番剧信息失败" })
        val res = r.obj("result")
        val title = res.str("title")
        val cover = fixCover(res.str("cover"))
        val out = ArrayList<VideoItem>()
        val main = res.obj("main_section").arr("episodes")
        val eps = if (main.size() > 0) main else res.arr("episodes")
        for (j in eps.objects()) {
            parsePgcEpisode(j, seasonId, title, cover)?.let { out.add(it) }
        }
        return out
    }

    /** 番剧 / 影视播放地址（优先 v2 接口，失败回退 wbi playurl） */
    suspend fun pgcPlay(epId: Long, cid: Long, qn: Int, useDurl: Boolean = false): PlayData {
        val params = linkedMapOf(
            "ep_id" to epId.toString(),
            "cid" to cid.toString(),
            "qn" to qn.toString(),
            "fnval" to (if (useDurl) "0" else "4048"),
            "fnver" to "0",
            "fourk" to "1"
        )
        if (!useDurl) {
            params["try_look"] = "1"
            params["from_client"] = "BROWSER"
            params["drm_tech_type"] = "0"
            params["web_location"] = "1315873"
        }
        var root: JsonObject? = null
        try {
            root = api("https://api.bilibili.com", "/pgc/player/web/v2/playurl", params, signed = true)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
        }
        if (root == null || root.int("code") != 0) {
            val p2 = linkedMapOf("ep_id" to epId.toString(), "cid" to cid.toString(), "qn" to qn.toString(), "fnval" to (if (useDurl) "0" else "4048"), "fnver" to "0", "fourk" to "1")
            root = api("https://api.bilibili.com", "/x/player/wbi/playurl", p2, signed = true)
        }
        com.mmo306.mybbtv.AppLog.d("Api.pgcPlay", "ep=" + epId + " cid=" + cid + " qn=" + qn + " durl=" + useDurl + " code=" + root.int("code") + " msg=" + root.str("message"))
        return parsePlayData(root, qn, useDurl)
    }

    /** 追番列表（type=1 番剧 4 国创；follow_status=0 全部） */
    suspend fun bangumiFollowList(vmid: Long, pn: Int, ps: Int = 24): List<VideoItem> {
        if (vmid <= 0L) return emptyList()
        val r = api(
            "https://api.bilibili.com", "/x/space/bangumi/follow/list",
            linkedMapOf("vmid" to vmid.toString(), "type" to "1", "follow_status" to "0", "pn" to pn.toString(), "ps" to ps.toString(), "order" to "follow"),
            signed = true
        )
        if (r.int("code") != 0) return emptyList()
        val out = ArrayList<VideoItem>()
        for (j in r.obj("data").arr("list").objects()) {
            val sid = j.long("season_id")
            val title = j.str("title")
            out.add(
                VideoItem(
                    kind = 1,
                    seasonId = sid,
                    title = title,
                    cover = fixCover(j.str("cover")),
                    subtitle = j.obj("new_ep").str("index_show").ifEmpty { j.str("evaluate") },
                    badge = j.obj("new_ep").str("index_show").ifEmpty { "追番" },
                    viewCount = j.obj("stat").long("view")
                )
            )
        }
        return out
    }

    // ---------------- play url ----------------

    suspend fun play(bvid: String, cid: Long, qn: Int, useDurl: Boolean = false): PlayData {
        val params = linkedMapOf(
            "bvid" to bvid,
            "cid" to cid.toString(),
            "qn" to qn.toString(),
            "fnval" to (if (useDurl) "0" else "4048"),
            "fnver" to "0",
            "fourk" to "1"
        )
        if (!useDurl) {
            if (Prefs.tryLook) params["try_look"] = "1"
            params["web_location"] = "1315873"
            params["voice_balance"] = "0"
        }
        val root = api("https://api.bilibili.com", "/x/player/wbi/playurl", params, signed = true)

        val data = when {
            root.has("data") && root.get("data").isJsonObject -> root.obj("data")
            root.has("result") && root.get("result").isJsonObject -> root.obj("result")
            else -> JsonObject()
        }
        com.mmo306.mybbtv.AppLog.d("Api.play", "bvid=$bvid cid=$cid qn=$qn durl=$useDurl code=" + root.int("code") + " msg=" + root.str("message") + " outQn=" + data.int("quality"))
        if (root.int("code") != 0 || data.size() == 0) {
            throw IOException(root.str("message").ifEmpty { "获取播放地址失败" })
        }
        return parsePlayData(root, qn, useDurl)
    }

    /** 解析 playurl 返回（data / result 两种结构） */
    private fun parsePlayData(root: JsonObject, qn: Int, useDurl: Boolean): PlayData {
        var data = when {
            root.has("result") && root.get("result").isJsonObject -> root.obj("result")
            root.has("data") && root.get("data").isJsonObject -> root.obj("data")
            else -> JsonObject()
        }
        // 番剧 v2 接口把播放地址放在 result.video_info 里
        if (data.has("video_info") && data.get("video_info").isJsonObject) {
            val vi = data.obj("video_info")
            if (vi.size() > 0) data = vi
        }
        if (root.int("code") != 0 && data.size() == 0) {
            throw IOException(root.str("message").ifEmpty { "获取播放地址失败" })
        }
        if (data.size() == 0) throw IOException(root.str("message").ifEmpty { "获取播放地址失败" })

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
        try {
            if (dash != null) {
                val vs = dash.arr("video").objects()
                val v0 = vs.firstOrNull { it.int("codecid") == 7 } ?: vs.firstOrNull()
                val host = try { java.net.URL(v0?.str("baseUrl") ?: "").host } catch (_: Exception) { "?" }
                val backups = v0?.arr("backupUrl")?.size() ?: 0
                com.mmo306.mybbtv.AppLog.d("Api.play", "dash v=" + vs.map { it.int("id").toString() + "/" + it.int("codecid") } + " dur=" + dash.long("duration") + " host=$host backups=$backups")
            } else {
                com.mmo306.mybbtv.AppLog.d("Api.play", "durl=" + durl.size)
            }
        } catch (_: Exception) {
        }
        return PlayData(
            qn = actualQn,
            qualities = qs,
            dash = if (useDurl) null else dash,
            durl = durl,
            durationMs = dur
        )
    }

    // ---------------- actions (需要登录) ----------------

    fun csrf(): String = CookieStore.get("bili_jct") ?: ""

    private suspend fun postForm(host: String, path: String, params: Map<String, String>): JsonObject = withContext(Dispatchers.IO) {
        var lastErr: IOException? = null
        val attempts = Prefs.retryCount.coerceIn(0, 5) + 1
        for (a in 1..attempts) {
            try {
                val body = okhttp3.FormBody.Builder().apply {
                    params.forEach { (k, v) -> add(k, v) }
                }.build()
                val req = Request.Builder().url("$host$path").post(body).build()
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string() ?: ""
                    if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
                    try {
                        return@withContext JsonParser.parseString(text).asJsonObject
                    } catch (e: Exception) {
                        throw IOException("接口返回异常")
                    }
                }
            } catch (e: IOException) {
                lastErr = e
                if (a < attempts) {
                    try {
                        Thread.sleep((Prefs.retryIntervalMs.toLong()) * a)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        throw lastErr ?: IOException("网络异常")
    }

    suspend fun hasLike(aid: Long): Boolean {
        val r = api("https://api.bilibili.com", "/x/web-interface/archive/has/like", mapOf("aid" to aid.toString()))
        return r.int("code") == 0 && r.get("data")?.takeIf { it.isJsonPrimitive }?.asInt == 1
    }

    suspend fun coinCount(aid: Long): Int {
        val r = api("https://api.bilibili.com", "/x/web-interface/archive/coins", mapOf("aid" to aid.toString(), "type" to "1"))
        if (r.int("code") != 0) return 0
        return r.obj("data").int("multiply")
    }

    /** 默认收藏夹 id 与是否已收藏 */
    suspend fun favInfo(aid: Long): Pair<Long, Boolean> {
        val r = api(
            "https://api.bilibili.com", "/x/v3/fav/folder/created/list-all",
            mapOf("up_mid" to loginMid().toString(), "rid" to aid.toString(), "type" to "2")
        )
        if (r.int("code") != 0) return Pair(0L, false)
        val list = r.obj("data").arr("list").objects()
        if (list.isEmpty()) return Pair(0L, false)
        var folderId = list[0].long("id")
        var faved = false
        for (f in list) {
            if (f.int("fav_state") == 1) {
                faved = true
                folderId = f.long("id")
                break
            }
        }
        return Pair(folderId, faved)
    }

    suspend fun like(aid: Long, on: Boolean): Boolean {
        val r = postForm(
            "https://api.bilibili.com", "/x/web-interface/archive/like",
            mapOf("aid" to aid.toString(), "like" to (if (on) "1" else "2"), "csrf" to csrf())
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "点赞失败" })
        return true
    }

    /** 点踩（B站网页端不支持，走 APP 接口，失败由调用方忽略） */
    suspend fun dislike(aid: Long, on: Boolean): Boolean {
        val r = postForm(
            "https://app.bilibili.com", "/x/v2/view/dislike",
            mapOf("aid" to aid.toString(), "dislike" to (if (on) "1" else "0"), "csrf" to csrf())
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "点踩失败" })
        return true
    }

    /** App 接口 POST（appkey 签名 + Cookie 登录态，PiliPlus 同款；不需要 access_key） */
    private suspend fun postSignedApp(host: String, path: String, params: Map<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val p = sortedMapOf<String, String>()
        p.putAll(params)
        p["appkey"] = "dfca71928277209b"
        p["ts"] = (System.currentTimeMillis() / 1000).toString()
        val query = p.entries.joinToString("&") { (k, v) -> enc(k) + "=" + enc(v) }
        val sign = md5Hex(query + "b5475a8825547a4fc26c7d518eaaa02e")
        val fb = okhttp3.FormBody.Builder()
        for ((k, v) in p) fb.add(k, v)
        fb.add("sign", sign)
        val req = Request.Builder().url("$host$path").post(fb.build())
            .header("User-Agent", APP_UA)
            .header("Referer", "https://www.bilibili.com/")
            .build()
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

    suspend fun coin(aid: Long, multiply: Int = 1, bvid: String = ""): Boolean {
        val m = multiply.coerceIn(1, 2).toString()
        var lastMsg = ""
        // 1) App 接口优先（Web 接口投币会被风控判「非法访问」-401）
        try {
            val r = postSignedApp(
                "https://app.bilibili.com", "/x/v2/view/coin/add",
                mapOf("aid" to aid.toString(), "multiply" to m, "select_like" to "0")
            )
            com.mmo306.mybbtv.AppLog.d("Api.coin", "app aid=$aid bvid=$bvid m=$m code=" + r.int("code") + " msg=" + r.str("message"))
            if (r.int("code") == 0) return true
            lastMsg = r.str("message")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            lastMsg = e.message ?: ""
        }
        // 2) Web 兜底
        val params = linkedMapOf(
            "aid" to aid.toString(), "multiply" to m, "select_like" to "0", "csrf" to csrf()
        )
        if (bvid.isNotEmpty()) params["bvid"] = bvid
        val r2 = postForm("https://api.bilibili.com", "/x/web-interface/coin/add", params)
        com.mmo306.mybbtv.AppLog.d("Api.coin", "web aid=$aid bvid=$bvid m=$m code=" + r2.int("code") + " msg=" + r2.str("message"))
        if (r2.int("code") != 0) throw IOException(r2.str("message").ifEmpty { lastMsg.ifEmpty { "投币失败" } })
        return true
    }

    suspend fun fav(aid: Long, folderId: Long, on: Boolean): Boolean {
        val r = postForm(
            "https://api.bilibili.com", "/x/v3/fav/resource/batch-deal",
            mapOf(
                "resources" to "$aid:2",
                "add_media_ids" to (if (on) folderId.toString() else ""),
                "del_media_ids" to (if (on) "" else folderId.toString()),
                "csrf" to csrf()
            )
        )
        if (r.int("code") != 0) throw IOException(r.str("message").ifEmpty { "收藏失败" })
        return true
    }

    // ---------------- subtitles ----------------

    /** 取字幕地址（按语言优先级排序） */
    suspend fun subtitleUrls(bvid: String, cid: Long): List<String> {
        val r = api(
            "https://api.bilibili.com", "/x/player/wbi/v2",
            mapOf("bvid" to bvid, "cid" to cid.toString()),
            signed = true
        )
        if (r.int("code") != 0) return emptyList()
        val list = r.obj("data").obj("subtitle").arr("subtitles").objects()
        val urls = ArrayList<String>()
        for (j in list) {
            var u = j.str("subtitle_url")
            if (u.isEmpty()) continue
            if (u.startsWith("//")) u = "https:" + u
            if (!urls.contains(u)) urls.add(u)
        }
        return urls
    }

    /** 字幕内容：from/to 秒，content 文本 */
    suspend fun subtitleBody(url: String): List<Triple<Float, Float, String>> {
        val root = getJson(url)
        val body = root.arr("body").objects()
        val out = ArrayList<Triple<Float, Float, String>>()
        for (j in body) {
            val from = j.get("from")?.takeIf { it.isJsonPrimitive }?.asFloat ?: continue
            val to = j.get("to")?.takeIf { it.isJsonPrimitive }?.asFloat ?: continue
            val text = j.str("content").replace("\n", " ").trim()
            if (text.isNotEmpty()) out.add(Triple(from, to, text))
        }
        return out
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

    suspend fun danmakuAll(cid: Long, durationSec: Long): List<Danmaku> {
        val segs = ((durationSec + 359) / 360).toInt().coerceIn(1, 120)
        // 超长视频有几十段（每段 6 分钟）；小批量并行，失败段重试一次，段间稍作间隔避免被限流
        val out = ArrayList<Danmaku>()
        val batch = 3
        var start = 1
        while (start <= segs) {
            val end = (start + batch - 1).coerceAtMost(segs)
            val parts = coroutineScope {
                (start..end).map { i ->
                    async {
                        for (attempt in 0..1) {
                            try {
                                val bytes = danmakuSeg(cid, i)
                                if (bytes.isNotEmpty()) return@async DanmakuParser.parse(bytes)
                                break
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                if (attempt == 0) {
                                    try { delay(200) } catch (_: Exception) {}
                                }
                            }
                        }
                        emptyList<Danmaku>()
                    }
                }.awaitAll()
            }
            for (p in parts) out.addAll(p)
            start = end + 1
        }
        return out
    }
}
