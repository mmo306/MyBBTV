package com.mmo306.mybbtv.net

import java.net.URLEncoder
import java.security.MessageDigest

object Wbi {
    private val MIXIN_TAB = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    )

    @Volatile private var imgKey: String = ""
    @Volatile private var subKey: String = ""
    @Volatile var fetchedAt: Long = 0L

    fun ready(): Boolean = imgKey.isNotEmpty() && subKey.isNotEmpty()

    fun setKeys(img: String, sub: String) {
        imgKey = img
        subKey = sub
        fetchedAt = System.currentTimeMillis()
    }

    private fun mixinKey(): String {
        val raw = imgKey + subKey
        val sb = StringBuilder()
        for (i in 0 until 64) sb.append(raw[MIXIN_TAB[i]])
        return sb.toString()
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun md5(s: String): String {
        val d = MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }

    fun sign(params: Map<String, String>): String {
        val mixin = mixinKey()
        val all = LinkedHashMap<String, String>()
        all.putAll(params)
        all["wts"] = (System.currentTimeMillis() / 1000).toString()
        val sorted = all.toSortedMap()
        val ws = sorted.entries.joinToString("&") { (k, v) ->
            enc(k) + "=" + enc(v.replace(Regex("[!'()*]"), ""))
        }
        val wRid = md5(ws + mixin)
        return "$ws&w_rid=$wRid"
    }
}
