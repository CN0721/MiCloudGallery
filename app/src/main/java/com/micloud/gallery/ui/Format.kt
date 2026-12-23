package com.micloud.gallery.ui

import com.micloud.gallery.data.Album
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun albumDisplayName(album: Album): String {
    if (album.name.isNotBlank()) return album.name
    return when (album.id) {
        "1" -> "相机"
        "2" -> "截屏"
        "1000" -> "私密相册"
        else -> "未命名相册"
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = 1024.0
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var i = 0
    while (value >= kb && i < units.lastIndex) {
        value /= kb
        i++
    }
    return if (i == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", value, units[i])
}

fun formatDuration(seconds: Long): String {
    if (seconds <= 0) return ""
    val s = seconds % 60
    val m = (seconds / 60) % 60
    val h = seconds / 3600
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

fun formatDate(millis: Long): String {
    if (millis <= 0) return ""
    return SimpleDateFormat("yyyy年M月d日 HH:mm", Locale.CHINA).format(Date(millis))
}

fun dayKey(millis: Long): String =
    SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date(millis))

fun dayTitle(millis: Long): String {
    val nowYear = Calendar.getInstance().get(Calendar.YEAR)
    val cal = Calendar.getInstance().apply { timeInMillis = millis }
    val pattern = if (cal.get(Calendar.YEAR) == nowYear) "M月d日" else "yyyy年M月d日"
    return SimpleDateFormat(pattern, Locale.CHINA).format(Date(millis))
}

fun formatTimeOnly(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(millis))

fun formatVideoTime(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val s = total % 60
    val m = (total / 60) % 60
    val h = total / 3600
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}

fun maskUserId(id: String?): String {
    if (id.isNullOrBlank()) return "未登录"
    return if (id.length <= 6) {
        "ID " + "*".repeat(id.length)
    } else {
        "ID ${id.take(3)}${"*".repeat(4)}${id.takeLast(4)}"
    }
}
