package com.mmo306.mybbtv

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 轻量文件日志：写到应用外部私有目录 files/log/mybbtv.log，便于 adb 排查 */
object AppLog {
    private var dir: File? = null
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.CHINA)
    @Volatile private var lastSizeCheck = 0L

    fun init(ctx: Context) {
        try {
            dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "log").apply { mkdirs() }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun d(tag: String, msg: String) {
        val d = dir ?: return
        try {
            val f = File(d, "mybbtv.log")
            if (f.length() > 512 * 1024) {
                val bak = File(d, "mybbtv.old.log")
                if (bak.exists()) bak.delete()
                f.renameTo(bak)
            }
            f.appendText(fmt.format(Date()) + " [" + tag + "] " + msg + "\n")
        } catch (_: Exception) {
        }
    }

    fun e(tag: String, msg: String, t: Throwable? = null) {
        d(tag, "E " + msg + (if (t != null) " :: " + t.javaClass.simpleName + ": " + t.message + "\n" + t.stackTraceToString().take(1500) else ""))
    }
}
