package com.micloud.gallery.data

import org.json.JSONObject

internal fun JSONObject.long(key: String): Long = when (val v = opt(key)) {
    is Number -> v.toLong()
    is String -> v.trim().toLongOrNull() ?: 0L
    else -> 0L
}

internal fun JSONObject.int(key: String): Int = long(key).toInt()

internal fun JSONObject.bool(key: String): Boolean = when (val v = opt(key)) {
    is Boolean -> v
    is String -> v.equals("true", ignoreCase = true) || v == "1"
    is Number -> v.toInt() != 0
    else -> false
}
