package com.mmo306.mybbtv.player

import com.google.gson.JsonObject
import com.mmo306.mybbtv.net.arr
import com.mmo306.mybbtv.net.int
import com.mmo306.mybbtv.net.long
import com.mmo306.mybbtv.net.obj
import com.mmo306.mybbtv.net.objects
import com.mmo306.mybbtv.net.str
import java.io.IOException

/** 把 B站 DASH 流数据拼成一份本地 MPD，交给 ExoPlayer 播放 */
object MpdBuilder {

    private val NORMAL_AUDIO_IDS = setOf(30216, 30232, 30280)

    fun build(dash: JsonObject, desiredQn: Int, fallbackDurationSec: Long, preferBackup: Boolean = false, preferCodec: Int = 0, cdnPref: Int = 0): String {
        val videos = dash.arr("video").objects()
        val audios = dash.arr("audio").objects()
        if (videos.isEmpty()) throw IOException("无视频流")

        val pool = videos.filter { it.int("id") == desiredQn }.ifEmpty { videos }
        val bestId = pool.maxOf { it.int("id") }
        val same = pool.filter { it.int("id") == bestId }
        val v = when (preferCodec) {
            1 -> same.firstOrNull { it.int("codecid") == 7 } ?: same.first()
            2 -> same.firstOrNull { it.int("codecid") == 12 } ?: same.firstOrNull { it.int("codecid") == 7 } ?: same.first()
            3 -> same.firstOrNull { it.int("codecid") == 13 } ?: same.firstOrNull { it.int("codecid") == 7 } ?: same.first()
            else -> same.firstOrNull { it.int("codecid") == 7 } ?: same.firstOrNull { it.int("codecid") == 12 } ?: same.first()
        }

        val audioPool1 = audios.filter { it.int("id") in NORMAL_AUDIO_IDS }
        val audioPool2 = if (audioPool1.isEmpty()) audios.filter { it.int("id") < 30250 } else audioPool1
        val a = (if (audioPool2.isEmpty()) audios else audioPool2)
            .maxByOrNull { it.long("bandwidth") } ?: throw IOException("无音频流")

        val dur = dash.long("duration").let { if (it > 0) it else fallbackDurationSec }

        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        sb.append("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\"")
            .append(" profiles=\"urn:mpeg:dash:profile:isoff-on-demand:2011\"")
            .append(" type=\"static\"")
            .append(" mediaPresentationDuration=\"PT").append(dur).append("S\"")
            .append(" minBufferTime=\"PT1.5S\">\n")
        sb.append("  <Period id=\"0\" start=\"PT0S\">\n")

        // video
        sb.append("    <AdaptationSet id=\"0\" contentType=\"video\" mimeType=\"video/mp4\"")
            .append(" segmentAlignment=\"true\" startWithSAP=\"1\">\n")
        sb.append("      <Representation id=\"v\"")
            .append(" bandwidth=\"").append(v.long("bandwidth")).append("\"")
            .append(" width=\"").append(v.int("width")).append("\"")
            .append(" height=\"").append(v.int("height")).append("\"")
            .append(" codecs=\"").append(esc(v.str("codecs"))).append("\"")
        val fr = v.str("frameRate").ifEmpty { v.str("frame_rate") }
        if (fr.isNotBlank()) sb.append(" frameRate=\"").append(esc(fr)).append("\"")
        sb.append(">\n")
        appendBaseUrls(sb, v, preferBackup, cdnPref)
        appendSegmentBase(sb, v)
        sb.append("      </Representation>\n")
        sb.append("    </AdaptationSet>\n")

        // audio
        sb.append("    <AdaptationSet id=\"1\" contentType=\"audio\" mimeType=\"audio/mp4\"")
            .append(" segmentAlignment=\"true\" startWithSAP=\"1\">\n")
        sb.append("      <Representation id=\"a\"")
            .append(" bandwidth=\"").append(a.long("bandwidth")).append("\"")
            .append(" codecs=\"").append(esc(a.str("codecs").ifEmpty { "mp4a.40.2" })).append("\"")
            .append(">\n")
        appendBaseUrls(sb, a, preferBackup, cdnPref)
        appendSegmentBase(sb, a)
        sb.append("      </Representation>\n")
        sb.append("    </AdaptationSet>\n")

        sb.append("  </Period>\n</MPD>\n")
        return sb.toString()
    }

    private fun appendBaseUrls(sb: StringBuilder, stream: JsonObject, preferBackup: Boolean, cdnPref: Int) {
        val primary = stream.str("baseUrl").ifEmpty { stream.str("base_url") }
        val backups = ArrayList<String>()
        val arr = if (stream.has("backupUrl")) stream.arr("backupUrl") else stream.arr("backup_url")
        for (e in arr) {
            if (e.isJsonPrimitive) {
                val u = e.asString
                if (u.isNotEmpty() && u != primary && !backups.contains(u)) backups.add(u)
            }
        }
        val urls = ArrayList<String>()
        if (preferBackup) {
            urls.addAll(backups)
            if (primary.isNotEmpty()) urls.add(primary)
        } else {
            if (primary.isNotEmpty()) urls.add(primary)
            urls.addAll(backups)
        }
        // 排序：按 CDN 偏好 → 排除 mcdn/PCDN 慢节点（放最后）
        val wantOg = when (cdnPref) {
            1 -> "ali"
            2 -> "hw"
            3 -> "cos"
            else -> ""
        }
        fun score(u: String): Int {
            if (u.contains("mcdn") || u.contains(":8082") || u.contains("pcdn") || u.contains("mountaintoys")) return 10
            val host = try {
                java.net.URL(u).host.lowercase()
            } catch (_: Exception) {
                ""
            }
            val official = host.endsWith("bilivideo.com") || host.endsWith("bilivideo.cn") ||
                host.endsWith("hdslb.com") || host.endsWith("akamaized.net") || host.endsWith("biliapi.net")
            var sc = if (official) 0 else 5
            if (wantOg.isNotEmpty() && !(u.contains("og=" + wantOg) || u.contains("/" + wantOg + "/"))) sc += 2
            return sc
        }
        val sorted = urls.sortedBy { score(it) }
        for (u in sorted.take(3)) {
            sb.append("        <BaseURL>").append(esc(u)).append("</BaseURL>\n")
        }
    }

    private fun appendSegmentBase(sb: StringBuilder, stream: JsonObject) {
        var init = ""
        var index = ""
        val sbObj = if (stream.has("SegmentBase")) stream.obj("SegmentBase") else stream.obj("segment_base")
        if (sbObj.size() > 0) {
            init = sbObj.str("Initialization").ifEmpty { sbObj.str("initialization") }
            index = sbObj.str("indexRange").ifEmpty { sbObj.str("index_range") }
        }
        sb.append("        <SegmentBase")
        if (index.isNotEmpty()) sb.append(" indexRange=\"").append(esc(index)).append("\"")
        sb.append(">\n")
        if (init.isNotEmpty()) {
            sb.append("          <Initialization range=\"").append(esc(init)).append("\"/>\n")
        }
        sb.append("        </SegmentBase>\n")
    }

    private fun esc(s: String): String {
        val out = StringBuilder(s.length + 16)
        for (c in s) {
            when (c) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> out.append(c)
            }
        }
        return out.toString()
    }
}
