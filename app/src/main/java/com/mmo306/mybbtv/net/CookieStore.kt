package com.mmo306.mybbtv.net

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

object CookieStore : CookieJar {

    data class Rec(
        val name: String = "",
        val value: String = "",
        val domain: String = "",
        val path: String = "/",
        val expiresAt: Long = -1L,
        val secure: Boolean = false,
        val httpOnly: Boolean = false,
        val hostOnly: Boolean = false
    )

    private lateinit var sp: SharedPreferences
    private val gson = Gson()
    private val map = LinkedHashMap<String, Cookie>()

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("cookies", Context.MODE_PRIVATE)
        val json = sp.getString("jar", null) ?: return
        try {
            val type = object : TypeToken<List<Rec>>() {}.type
            val list: List<Rec> = gson.fromJson(json, type) ?: emptyList()
            for (r in list) {
                val b = Cookie.Builder().name(r.name).value(r.value).path(r.path)
                if (r.hostOnly) b.hostOnlyDomain(r.domain) else b.domain(r.domain)
                if (r.secure) b.secure()
                if (r.httpOnly) b.httpOnly()
                b.expiresAt(if (r.expiresAt > 0) r.expiresAt else Long.MAX_VALUE / 2)
                val c = b.build()
                map[key(c)] = c
            }
        } catch (_: Exception) {
        }
    }

    private fun key(c: Cookie): String = c.name + "@" + c.domain

    private fun persist() {
        try {
            val list = map.values.map {
                Rec(
                    name = it.name,
                    value = it.value,
                    domain = it.domain,
                    path = it.path,
                    expiresAt = if (it.expiresAt > Long.MAX_VALUE / 2) -1L else it.expiresAt,
                    secure = it.secure,
                    httpOnly = it.httpOnly,
                    hostOnly = it.hostOnly
                )
            }
            sp.edit().putString("jar", gson.toJson(list)).apply()
        } catch (_: Exception) {
        }
    }

    fun get(name: String): String? = map.values.firstOrNull { it.name == name }?.value

    fun putRaw(name: String, value: String, domain: String = ".bilibili.com") {
        try {
            val c = Cookie.Builder()
                .name(name)
                .value(value)
                .domain(domain)
                .path("/")
                .expiresAt(System.currentTimeMillis() + 90L * 24 * 3600 * 1000)
                .build()
            map[key(c)] = c
            persist()
        } catch (_: Exception) {
        }
    }

    fun clear() {
        map.clear()
        if (::sp.isInitialized) sp.edit().remove("jar").apply()
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        for (c in cookies) map[key(c)] = c
        persist()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return map.values.filter { it.expiresAt > now && it.matches(url) }
    }
}
