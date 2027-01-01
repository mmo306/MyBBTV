package com.mmo306.mybbtv.player

data class Danmaku(val timeMs: Long, val mode: Int, val color: Int, val text: String)

object DanmakuParser {

    private class Reader(val b: ByteArray, var pos: Int, val end: Int) {
        fun hasMore(): Boolean = pos < end

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (pos < end) {
                val x = b[pos++].toInt() and 0xFF
                result = result or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) break
                shift += 7
                if (shift > 63) break
            }
            return result
        }

        fun readString(): String {
            val len = readVarint().toInt()
            val avail = (end - pos).coerceAtLeast(0)
            val n = len.coerceAtMost(avail).coerceAtLeast(0)
            val s = String(b, pos, n, Charsets.UTF_8)
            pos += len
            if (pos > end) pos = end
            return s
        }

        fun skip(wire: Int) {
            when (wire) {
                0 -> readVarint()
                1 -> pos += 8
                2 -> {
                    val l = readVarint().toInt()
                    pos += l
                }
                5 -> pos += 4
                else -> pos = end
            }
            if (pos > end) pos = end
        }
    }

    fun parse(bytes: ByteArray): List<Danmaku> {
        val out = ArrayList<Danmaku>()
        val r = Reader(bytes, 0, bytes.size)
        while (r.hasMore()) {
            val tag = r.readVarint().toInt()
            val field = tag ushr 3
            val wire = tag and 7
            if (field == 1 && wire == 2) {
                val len = r.readVarint().toInt()
                val start = r.pos
                val end = (start + len).coerceAtMost(bytes.size)
                r.pos = end
                if (len <= 0) continue
                val sub = Reader(bytes, start, end)
                var time = 0L
                var mode = 1
                var color = 0xFFFFFF
                var text = ""
                while (sub.hasMore()) {
                    val t2 = sub.readVarint().toInt()
                    val f2 = t2 ushr 3
                    val w2 = t2 and 7
                    when {
                        f2 == 2 && w2 == 0 -> time = sub.readVarint()
                        f2 == 3 && w2 == 0 -> mode = sub.readVarint().toInt()
                        f2 == 5 && w2 == 0 -> color = sub.readVarint().toInt()
                        f2 == 7 && w2 == 2 -> text = sub.readString()
                        else -> sub.skip(w2)
                    }
                }
                if (text.isNotEmpty()) out.add(Danmaku(time, mode, color, text))
            } else {
                r.skip(wire)
            }
        }
        return out
    }
}
