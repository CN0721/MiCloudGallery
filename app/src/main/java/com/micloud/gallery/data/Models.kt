package com.micloud.gallery.data

enum class SortBy { TAKEN, ADDED }

data class Credentials(
    val userId: String,
    val passToken: String,
    val serviceToken: String,
    val deviceId: String,
    val fingerprint: String,
)

data class Album(
    val id: String,
    val name: String,
    val mediaCount: Int,
    val thumbnail: String?,
    val updatedAt: Long,
)

data class Photo(
    val id: String,
    val albumId: String,
    val fileName: String,
    val title: String,
    val type: String,
    val mimeType: String,
    val size: Long,
    val sha1: String,
    val sortTime: Long,
    val dateTaken: Long,
    val duration: Long,
    val width: Int,
    val height: Int,
    val isLivePhoto: Boolean,
    val isFavorite: Boolean,
    val thumbnail: String?,
    val bigThumbnail: String?,
    val dateModified: Long = 0,
    val createTime: Long = 0,
    val make: String = "",
    val model: String = "",
    val videoCodec: String = "",
    val videoFrameRate: String = "",
    val status: String = "",
    val descriptionText: String = "",
    val sourcePackage: String = "",
    val isFrontCamera: Boolean = false,
    val geoInfo: String = "",
    val videoTranscodingStatus: String = "",
    val shareId: String = "",
) {
    val isVideo: Boolean get() = type.equals("video", ignoreCase = true)
    val displayName: String get() = fileName.ifBlank { title }.ifBlank { id }
    val looksLikeLivePhoto: Boolean
        get() = isLivePhoto || (!isVideo && displayName.startsWith("MVIMG_", ignoreCase = true))
}


data class TrashItem(
    val photo: Photo,
    val tag: String,
    val deleteTime: Long,
)

data class TrashPage(
    val items: List<TrashItem>,
    val isLastPage: Boolean,
    val nextCursor: String,
)

data class PhotoPage(
    val items: List<Photo>,
    val isLastPage: Boolean,
)

class ApiException(message: String, val code: Int = -1) : Exception(message)

class UnauthorizedException : Exception("登录已失效，请重新扫码登录")

class BlockedException(secondsLeft: Long) : Exception(
    "请求过于频繁，账号被暂时限制访问云相册，请约 ${((secondsLeft + 59) / 60).coerceAtLeast(1)} 分钟后再试"
)

fun errorText(t: Throwable): String = when (t) {
    is BlockedException -> t.message ?: "请求过于频繁，请稍后再试"
    is ApiException -> t.message ?: "请求失败"
    is UnauthorizedException -> t.message ?: "登录已失效，请重新扫码登录"
    is XiaomiAuthException -> t.message ?: "登录失败"
    is java.net.UnknownHostException -> "网络连接失败，请检查网络"
    is java.net.SocketTimeoutException -> "请求超时，请稍后重试"
    is java.io.IOException -> "网络错误：${t.message ?: "请稍后重试"}"
    else -> t.message ?: "未知错误"
}
