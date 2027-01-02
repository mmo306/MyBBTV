package com.mmo306.mybbtv.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mmo306.mybbtv.Prefs
import com.mmo306.mybbtv.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** 应用内更新：检查 GitHub 最新 Release、展示更新日志、下载并安装 */
object Updater {

    data class Release(val tag: String, val body: String, val assets: List<Pair<String, String>>)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(com.mmo306.mybbtv.net.Net.ipv4Dns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun toast(a: Activity, msg: String) {
        try {
            Toast.makeText(a, msg, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
        }
    }

    private fun parseVer(v: String): List<Int> =
        v.trim().removePrefix("v").substringBefore("-").split(".").mapNotNull { it.toIntOrNull() }

    private fun cmp(a: String, b: String): Int {
        val x = parseVer(a)
        val y = parseVer(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val l = x.getOrElse(i) { 0 }
            val r = y.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    private suspend fun fetchLatest(): Release? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("https://api.github.com/repos/mmo306/MyBBTV/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "MyBBTV-Updater")
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val text = resp.body?.string() ?: return@withContext null
                val root: JsonObject = try {
                    JsonParser.parseString(text).asJsonObject
                } catch (_: Exception) {
                    return@withContext null
                }
                val tag = root.get("tag_name")?.takeIf { it.isJsonPrimitive }?.asString ?: return@withContext null
                val body = root.get("body")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                val assets = ArrayList<Pair<String, String>>()
                val arr = root.getAsJsonArray("assets")
                if (arr != null) {
                    for (e in arr) {
                        if (!e.isJsonObject) continue
                        val o = e.asJsonObject
                        val n = o.get("name")?.takeIf { it.isJsonPrimitive }?.asString ?: continue
                        val u = o.get("browser_download_url")?.takeIf { it.isJsonPrimitive }?.asString ?: continue
                        assets.add(Pair(n, u))
                    }
                }
                Release(tag, body, assets)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun currentVersion(a: Activity): String = try {
        @Suppress("DEPRECATION")
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: "0"
    } catch (_: Exception) {
        "0"
    }

    private fun pickAsset(rel: Release): Pair<String, String>? {
        val abis = Build.SUPPORTED_ABIS ?: emptyArray()
        val want = when {
            abis.any { it.contains("arm64") } -> "arm64-v8a"
            abis.any { it.contains("armeabi-v7a") } -> "armeabi-v7a"
            else -> "universal"
        }
        return rel.assets.firstOrNull { it.first.contains(want) }
            ?: rel.assets.firstOrNull { it.first.contains("universal") }
            ?: rel.assets.firstOrNull { it.first.endsWith(".apk") }
    }

    /** 检查更新；silent=true 时仅在有新版本且未被忽略时弹窗 */
    suspend fun check(activity: Activity, silent: Boolean) {
        if (activity.isFinishing) return
        val rel = fetchLatest()
        if (rel == null) {
            if (!silent) activity.runOnUiThread { toast(activity, "检查更新失败，请检查网络") }
            return
        }
        val cur = currentVersion(activity)
        if (cmp(rel.tag, cur) <= 0) {
            if (!silent) activity.runOnUiThread { toast(activity, "已是最新版本 $cur") }
            return
        }
        if (silent && Prefs.ignoreUpdate == rel.tag) return
        if (activity.isFinishing) return
        activity.runOnUiThread { showUpdateDialog(activity, rel, cur) }
    }

    private fun showUpdateDialog(activity: Activity, rel: Release, cur: String) {
        if (activity.isFinishing) return
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_update, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvUpdateTitle)
        val tvVer = view.findViewById<TextView>(R.id.tvUpdateVersion)
        val tvLog = view.findViewById<TextView>(R.id.tvUpdateLog)
        tvTitle.text = "发现新版本 " + rel.tag
        tvVer.text = "当前版本：$cur"
        tvLog.text = rel.body.ifBlank { "暂无更新日志" }
        val dlg = AlertDialog.Builder(activity, R.style.AppDialog).setView(view).create()
        view.findViewById<TextView>(R.id.btnIgnore).setOnClickListener {
            Prefs.ignoreUpdate = rel.tag
            dlg.dismiss()
            toast(activity, "已忽略该版本")
        }
        view.findViewById<TextView>(R.id.btnCancel).setOnClickListener { dlg.dismiss() }
        view.findViewById<TextView>(R.id.btnUpdate).setOnClickListener {
            dlg.dismiss()
            val asset = pickAsset(rel)
            if (asset == null) {
                toast(activity, "未找到可用的安装包")
                return@setOnClickListener
            }
            downloadAndInstall(activity, asset)
        }
        dlg.show()
        view.findViewById<TextView>(R.id.btnUpdate).requestFocus()
    }

    private fun downloadAndInstall(activity: Activity, asset: Pair<String, String>) {
        val handler = Handler(Looper.getMainLooper())
        val view = LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(48, 40, 48, 20)
        }
        val tv = TextView(activity).apply {
            text = "正在下载更新 0%"
            setTextColor(androidx.core.content.ContextCompat.getColor(activity, R.color.text))
            textSize = 16f
        }
        val pb = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(activity, R.color.pink))
        }
        view.addView(tv)
        view.addView(pb, android.widget.LinearLayout.LayoutParams(
            android.widget.LinearLayout.LayoutParams.MATCH_PARENT, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = 24 })
        val dlg = AlertDialog.Builder(activity, R.style.AppDialog)
            .setTitle("应用更新")
            .setView(view)
            .setCancelable(false)
            .create()
        dlg.show()

        Thread {
            try {
                val dir = File(activity.filesDir, "update").apply { mkdirs() }
                val out = File(dir, "update.apk")
                val req = Request.Builder().url(asset.second).header("User-Agent", "MyBBTV-Updater").build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw Exception("HTTP ${resp.code}")
                    val total = resp.body?.contentLength() ?: -1L
                    val input = resp.body?.byteStream() ?: throw Exception("空响应")
                    out.outputStream().use { os ->
                        val buf = ByteArray(16384)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            os.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = ((done * 100) / total).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    handler.post {
                                        pb.progress = pct
                                        tv.text = "正在下载更新 $pct%"
                                    }
                                }
                            }
                        }
                    }
                }
                handler.post {
                    dlg.dismiss()
                    install(activity, out)
                }
            } catch (e: Exception) {
                handler.post {
                    dlg.dismiss()
                    toast(activity, "下载失败：${e.message ?: "网络异常"}")
                }
            }
        }.start()
    }

    private fun install(activity: Activity, apk: File) {
        try {
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".fileprovider", apk)
            val i = Intent(Intent.ACTION_VIEW)
            i.setDataAndType(uri, "application/vnd.android.package-archive")
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(i)
        } catch (e: Exception) {
            toast(activity, "无法启动安装：${e.message ?: ""}")
        }
    }
}
