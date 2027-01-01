package com.mmo306.mybbtv

fun fixCover(url: String): String {
    var u = url
    if (u.startsWith("//")) u = "https:$u"
    if (u.startsWith("http://")) u = "https://" + u.removePrefix("http://")
    return u
}

fun coverUrl(url: String, suffix: String = "@480w_270h_1c"): String {
    val u = fixCover(url)
    if (u.isEmpty()) return u
    if (u.contains("hdslb.com") && !u.contains("@")) return u + suffix
    return u
}

fun formatDuration(sec: Long): String {
    val s = sec.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val ss = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, ss) else "%d:%02d".format(m, ss)
}

fun formatCount(n: Long): String {
    val raw = when {
        n >= 100_000_000L -> "%.1f亿".format(n / 100_000_000.0)
        n >= 10_000L -> "%.1f万".format(n / 10_000.0)
        else -> n.toString()
    }
    return raw.replace(".0万", "万").replace(".0亿", "亿")
}
