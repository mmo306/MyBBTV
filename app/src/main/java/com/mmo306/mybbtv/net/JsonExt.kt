package com.mmo306.mybbtv.net

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

fun JsonObject.str(k: String): String {
    val e = get(k) ?: return ""
    return if (e.isJsonPrimitive) e.asString else ""
}

fun JsonObject.long(k: String): Long {
    val e = get(k) ?: return 0L
    if (!e.isJsonPrimitive) return 0L
    return try { e.asLong } catch (_: Exception) { 0L }
}

fun JsonObject.int(k: String): Int = long(k).toInt()

fun JsonObject.bool(k: String): Boolean {
    val e = get(k) ?: return false
    if (!e.isJsonPrimitive) return false
    return try { e.asBoolean } catch (_: Exception) { false }
}

fun JsonObject.obj(k: String): JsonObject {
    val e = get(k)
    return if (e != null && e.isJsonObject) e.asJsonObject else JsonObject()
}

fun JsonObject.arr(k: String): JsonArray {
    val e = get(k)
    return if (e != null && e.isJsonArray) e.asJsonArray else JsonArray()
}

fun JsonArray.objects(): List<JsonObject> =
    filter { it.isJsonObject }.map { it.asJsonObject }

fun parseDurationValue(e: JsonElement?): Long {
    if (e == null || e.isJsonNull) return 0L
    if (e.isJsonPrimitive) {
        val p = e.asJsonPrimitive
        if (p.isNumber) return try { p.asLong } catch (_: Exception) { 0L }
        if (p.isString) {
            val parts = p.asString.split(":").mapNotNull { it.trim().toLongOrNull() }
            return when (parts.size) {
                1 -> parts[0]
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> 0L
            }
        }
    }
    return 0L
}
