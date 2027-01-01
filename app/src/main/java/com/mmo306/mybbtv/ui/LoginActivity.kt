package com.mmo306.mybbtv.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.widget.ImageView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.mmo306.mybbtv.R
import com.mmo306.mybbtv.net.Api
import com.mmo306.mybbtv.net.CookieStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LoginActivity : Activity() {

    private var attachedScale = 100

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(ScreenScaler.wrap(newBase))
        attachedScale = com.mmo306.mybbtv.Prefs.appScale
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var qrView: ImageView
    private lateinit var tvStatus: TextView
    private var key: String = ""
    private var running = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)
        fitSystemBars()
        qrView = findViewById(R.id.qr)
        tvStatus = findViewById(R.id.tvStatus)
        start()
    }

    private fun start() {
        scope.launch {
            try {
                val (url, k) = Api.qrGenerate()
                key = k
                qrView.setImageBitmap(makeQr(url))
                tvStatus.text = "请使用 B站 手机客户端扫码"
                pollLoop()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tvStatus.text = "获取二维码失败：${e.message ?: ""}"
            }
        }
    }

    private suspend fun pollLoop() {
        while (running) {
            delay(2000)
            val pair = try {
                Api.qrPoll(key)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            val code = pair.first
            val url = pair.second
            when (code) {
                0 -> {
                    onLoginSuccess(url)
                    return
                }
                86090 -> tvStatus.text = "已扫码，请在手机上确认登录"
                86101 -> tvStatus.text = "请使用 B站 手机客户端扫码"
                86038 -> {
                    tvStatus.text = "二维码已过期，正在刷新…"
                    delay(600)
                    start()
                    return
                }
            }
        }
    }

    private fun onLoginSuccess(url: String) {
        try {
            val names = setOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid")
            val query = url.substringAfter("?", "")
            for (pair in query.split("&")) {
                val idx = pair.indexOf("=")
                if (idx <= 0) continue
                val n = pair.substring(0, idx)
                val v = pair.substring(idx + 1)
                if (n in names && !v.isEmpty() && CookieStore.get(n) == null) {
                    CookieStore.putRaw(n, v, ".bilibili.com")
                }
            }
        } catch (_: Exception) {
        }
        tvStatus.text = "登录成功"
        scope.launch {
            try {
                Api.refreshNav()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            setResult(RESULT_OK)
            finish()
        }
    }

    private fun makeQr(text: String): Bitmap {
        val size = 600
        val hints = HashMap<EncodeHintType, Any>()
        hints[EncodeHintType.MARGIN] = 1
        hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val off = y * size
            for (x in 0 until size) {
                pixels[off + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        return bmp
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (attachedScale != 0 && com.mmo306.mybbtv.Prefs.appScale != attachedScale) recreate()
    }
}
