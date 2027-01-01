package com.mmo306.mybbtv.ui

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem as M3MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.DefaultDashChunkSource
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.ConcatenatingMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.model.PlayData
import com.mmo306.mybbtv.net.Api
import com.mmo306.mybbtv.player.ManifestDataSource
import com.mmo306.mybbtv.player.MpdBuilder
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

object PlayerSources {

    private var appCtx: Context? = null
    @Volatile private var mediaClient: OkHttpClient? = null
    @Volatile private var mediaKey: String = ""
    @Volatile private var cache: SimpleCache? = null
    @Volatile private var cacheKey: String = ""

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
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

    private fun getMediaClient(): OkHttpClient {
        val key = Prefs.http2.toString() + "|" + Prefs.proxy
        val c = mediaClient
        if (c != null && key == mediaKey) return c
        val b = OkHttpClient.Builder()
            .dns(com.mmo306.mybbtv.net.Net.ipv4Dns)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectionPool(okhttp3.ConnectionPool(6, 5, TimeUnit.MINUTES))
        if (!Prefs.http2) b.protocols(listOf(Protocol.HTTP_1_1))
        val px = parseProxy()
        if (px != null) b.proxy(px)
        val nc = b.build()
        mediaClient = nc
        mediaKey = key
        return nc
    }

    private fun getCache(): SimpleCache? {
        val ctx = appCtx ?: return null
        return try {
            val size = Prefs.cacheSizeMB.toLong() * 1024L * 1024L
            val cur = cache
            // 缓存实例在进程内只创建一次；改大小在下一次冷启动生效，避免释放正在被播放器使用的缓存导致崩溃
            if (cur != null) return cur
            val dir = File(ctx.cacheDir, "media_cache")
            val c = SimpleCache(dir, LeastRecentlyUsedCacheEvictor(size), StandaloneDatabaseProvider(ctx))
            cache = c
            cacheKey = size.toString()
            c
        } catch (_: Exception) {
            null
        }
    }

    /** 启动时清除视频缓存（在创建任何播放器/缓存实例之前调用） */
    fun clearCacheOnStartup() {
        val ctx = appCtx ?: return
        try {
            File(ctx.cacheDir, "media_cache").deleteRecursively()
        } catch (_: Exception) {
        }
        cache = null
        cacheKey = ""
    }

    /** 清除视频缓存（不释放缓存实例，避免播放中的播放器报 ERROR_CODE_FAILED_RUNTIME_CHECK） */
    fun clearCache() {
        val c = cache
        if (c != null) {
            try {
                for (k in c.keys.toList()) {
                    try {
                        c.removeResource(k)
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
            }
            return
        }
        val ctx = appCtx
        if (ctx != null) {
            try {
                File(ctx.cacheDir, "media_cache").deleteRecursively()
            } catch (_: Exception) {
            }
        }
    }

    private fun httpFactory(): DataSource.Factory {
        val upstream = OkHttpDataSource.Factory(getMediaClient())
            .setDefaultRequestProperties(
                mapOf(
                    "Referer" to "https://www.bilibili.com/",
                    "User-Agent" to Api.UA
                )
            )
        val c = getCache() ?: return upstream
        return CacheDataSource.Factory()
            .setCache(c)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun newPlayer(context: Context): ExoPlayer {
        val sec = Prefs.bufferSec.toLong() * 1000L
        val minBuf = (sec / 2).coerceIn(2_000L, 30_000L).toInt()
        val maxBuf = (sec * 2).coerceIn(10_000L, 120_000L).toInt().coerceAtLeast(minBuf + 5_000)
        val control = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minBuf, maxBuf, 400, 1_200)
            .build()
        val rf = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        if (!Prefs.hwDecode) {
            try {
                rf.setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnel ->
                    val infos = MediaCodecUtil.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnel)
                    if (MimeTypes.getTrackType(mimeType) == C.TRACK_TYPE_VIDEO) {
                        val sw = infos.filter { it.name.contains("google", true) || it.name.contains(".sw.", true) || it.name.contains("ffmpeg", true) }
                        if (sw.isNotEmpty()) sw else infos
                    } else {
                        infos
                    }
                }
            } catch (_: Exception) {
            }
        }
        return ExoPlayer.Builder(context, rf).setLoadControl(control).build()
    }

    private fun dashSource(mpd: String): MediaSource {
        val chunk = DefaultDashChunkSource.Factory(httpFactory())
        val manifest = DataSource.Factory { ManifestDataSource(mpd.toByteArray(Charsets.UTF_8)) }
        return DashMediaSource.Factory(chunk, manifest)
            .createMediaSource(M3MediaItem.fromUri("mybbtv://manifest.mpd"))
    }

    private fun progressiveSource(urls: List<String>): MediaSource {
        val factory = ProgressiveMediaSource.Factory(httpFactory())
        val sources = urls.map { factory.createMediaSource(M3MediaItem.fromUri(it)) }
        return if (sources.size == 1) sources[0] else ConcatenatingMediaSource(*sources.toTypedArray())
    }

    fun build(data: PlayData, preferBackup: Boolean = false): MediaSource {
        if (data.dash != null) {
            val mpd = MpdBuilder.build(data.dash, data.qn, data.durationMs / 1000, preferBackup, Prefs.preferCodec, Prefs.cdn)
            return dashSource(mpd)
        }
        if (data.durl.isEmpty()) throw IOException("无可用播放地址")
        return progressiveSource(data.durl)
    }
}
