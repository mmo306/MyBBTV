package com.mmo306.mybbtv.ui

import androidx.media3.common.MediaItem as M3MediaItem
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.DefaultDashChunkSource
import androidx.media3.exoplayer.source.ConcatenatingMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.model.PlayData
import com.mmo306.mybbtv.net.Api
import com.mmo306.mybbtv.player.ManifestDataSource
import com.mmo306.mybbtv.player.MpdBuilder
import java.io.IOException

object PlayerSources {

    fun httpFactory(): DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent(Api.UA)
        .setDefaultRequestProperties(mapOf("Referer" to "https://www.bilibili.com/"))
        .setConnectTimeoutMs(15000)
        .setReadTimeoutMs(15000)
        .setAllowCrossProtocolRedirects(true)

    private fun dashSource(mpd: String): MediaSource {
        val chunk = DefaultDashChunkSource.Factory(httpFactory())
        val manifest = DataSource.Factory { ManifestDataSource(mpd.toByteArray(Charsets.UTF_8)) }
        return DashMediaSource.Factory(chunk, manifest)
            .createMediaSource(M3MediaItem.fromUri("mybbtv://manifest.mpd"))
    }

    private fun progressiveSource(urls: List<String>, startPosMs: Long): MediaSource {
        val factory = ProgressiveMediaSource.Factory(httpFactory())
        val sources = urls.map { factory.createMediaSource(M3MediaItem.fromUri(it)) }
        return if (sources.size == 1) sources[0] else ConcatenatingMediaSource(*sources.toTypedArray())
    }

    fun newPlayer(context: android.content.Context): ExoPlayer {
        val (minBuf, maxBuf, playBuf, rebuf) = when (Prefs.bufferLevel) {
            0 -> listOf(10_000, 20_000, 500, 1_000)
            2 -> listOf(60_000, 120_000, 5_000, 10_000)
            else -> listOf(30_000, 50_000, 2_000, 4_000)
        }
        val control = DefaultLoadControl.Builder()
            .setBufferDurationsMs(minBuf, maxBuf, playBuf, rebuf)
            .build()
        return ExoPlayer.Builder(context).setLoadControl(control).build()
    }

    fun build(data: PlayData, preferBackup: Boolean = false): MediaSource {
        if (data.dash != null) {
            val mpd = MpdBuilder.build(data.dash, data.qn, data.durationMs / 1000, preferBackup, Prefs.preferCodec)
            return dashSource(mpd)
        }
        if (data.durl.isEmpty()) throw IOException("无可用播放地址")
        return progressiveSource(data.durl, 0)
    }
}
