package com.mmo306.mybbtv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.mmo306.mybbtv.net.Api
import com.mmo306.mybbtv.ui.PlayerSources

class App : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        Api.init(this)
        Prefs.init(this)
        AppLog.init(this)
        LocalCache.init(this)
        PlayerSources.init(this)
        // 每次启动自动清除视频缓存
        PlayerSources.clearCacheOnStartup()
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient { Api.client }
            .crossfade(true)
            .build()
}
