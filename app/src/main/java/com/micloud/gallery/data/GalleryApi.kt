package com.micloud.gallery.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * 小米云相册（i.mi.com）只读接口。
 * 相册读接口有频率风控：所有相册 GET 串行并至少间隔 3 秒；收到 503 后本地冷却 5 分钟。
 */
class GalleryApi(private val store: CredentialStore) {
    @Volatile
    private var creds: Credentials? = null

    private val readLock = Any()
    private val ensureLock = Any()
    private val refreshLock = Any()

    @Volatile
    private var lastReadAt = 0L

    @Volatile
    private var blockedUntil = 0L

    @Volatile
    private var ensuredUserId: String? = null

    fun setCredentials(c: Credentials) {
        creds = c
        ensuredUserId = null
        blockedUntil = 0
        lastReadAt = 0
    }

    fun clear() {
        creds = null
        ensuredUserId = null
        blockedUntil = 0
        lastReadAt = 0
    }

    // ---------------------------------------------------------------- reads

    fun albums(): List<Album> {
        ensureReady()
        val out = ArrayList<Album>()
        var page = 0
        while (true) {
            val data = gated {
                request(
                    "GET", "/gallery/user/album/list",
                    mapOf(
                        "ts" to now(),
                        "pageNum" to page.toString(),
                        "pageSize" to "50",
                        "isShared" to "false",
                        "numOfThumbnails" to "1",
                    ),
                    null,
                )
            }
            val arr = data?.optJSONArray("albums")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { out.add(parseAlbum(it)) }
                }
            }
            val last = data?.optBoolean("isLastPage", false) ?: true
            if (last || arr == null || arr.length() == 0) break
            page++
        }
        return out
    }

    fun photos(albumId: String?, page: Int, pageSize: Int = 200): PhotoPage {
        ensureReady()
        val query = mutableMapOf(
            "ts" to now(),
            "pageNum" to page.toString(),
            "pageSize" to pageSize.toString(),
        )
        if (!albumId.isNullOrBlank()) query["albumId"] = albumId
        val data = gated {
            request("GET", "/gallery/user/galleries", query, null)
        }
        val arr = data?.optJSONArray("galleries")
        val items = ArrayList<Photo>(arr?.length() ?: 0)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { items.add(parsePhoto(it)) }
            }
        }
        val last = data?.optBoolean("isLastPage", false) ?: true
        return PhotoPage(items, last || items.isEmpty())
    }

    // ------------------------------------------------------------- download

    fun downloadOriginal(photo: Photo, sink: OutputStream, onProgress: (Long, Long) -> Unit) {
        ensureReady()
        val data = gated {
            request(
                "GET", "/gallery/storage",
                mapOf("ts" to now(), "id" to photo.id, "callBack" to "dl"),
                null,
            )
        }
        val lookupUrl = data?.text("url").orEmpty()
        if (lookupUrl.isBlank()) throw ApiException("未获取到下载地址")

        val lookupText = httpGetText(lookupUrl)
        val target = parseJsonp(lookupText)
        val fileUrl = target.text("url")
        val meta = target.text("meta")
        if (fileUrl.isBlank() || meta.isBlank()) throw ApiException("下载地址解析失败")

        val conn = Http.open(
            fileUrl,
            HttpOptions(
                method = "POST",
                headers = mapOf("User-Agent" to UA),
                form = "meta=" + enc(meta),
                connectTimeoutMs = 20_000,
                readTimeoutMs = 120_000,
            ),
        )
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw ApiException("下载失败（HTTP $code）", code)
            val contentType = conn.contentType.orEmpty()
            if (contentType.startsWith("application/json") || contentType.startsWith("text/")) {
                val msg = conn.errorStream?.use { Http.readAll(it).toString(Charsets.UTF_8) }
                    ?: conn.inputStream.use { Http.readAll(it).toString(Charsets.UTF_8) }
                throw ApiException("下载失败：${msg.take(200)}")
            }
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: photo.size
            val source = conn.inputStream
            val buf = ByteArray(64 * 1024)
            var done = 0L
            while (true) {
                val n = source.read(buf)
                if (n < 0) break
                sink.write(buf, 0, n)
                done += n
                onProgress(done, total)
            }
            sink.flush()
        } finally {
            conn.disconnect()
        }
    }

    // --------------------------------------------------------- account / quota

    fun storageQuota(): AccountStorage {
        val data = request("GET", "/status/alldetail", mapOf("ts" to now()), null)
            ?: throw ApiException("无法获取云空间信息")
        return AccountStorage(used = data.long("used"), total = data.long("totalQuota"))
    }

    fun accountProfile(): AccountProfileInfo {
        val data = try {
            request("GET", "/status/lite/profile", mapOf("ts" to now()), null)
        } catch (e: UnauthorizedException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return AccountProfileInfo(null, null)
        val root = data.optJSONObject("user") ?: data
        val nick = listOf("nickname", "nickName", "miliaoNick", "name", "userName")
            .firstNotNullOfOrNull { key -> root.text(key).takeIf { it.isNotBlank() } }
        val avatar = listOf("avatarUrl", "avatar", "miliaoIcon", "icon", "headImg")
            .firstNotNullOfOrNull { key -> root.text(key).takeIf { it.isNotBlank() } }
            ?.takeIf { it.startsWith("http") || it.startsWith("//") }
        return AccountProfileInfo(nick, avatar)
    }

    fun deletePhoto(id: String) {
        request("POST", "/gallery/info/delete", null, mapOf("id" to id))
    }

    fun renameAlbum(albumId: String, newName: String) {
        val ts = System.currentTimeMillis()
        val content = JSONObject()
            .put("fileName", newName)
            .put("id", albumId)
            .put("type", "group")
            .put("status", "custom")
            .put("dateModified", ts)
        request(
            "POST",
            "/gallery/album/put",
            null,
            mapOf("content" to content.toString(), "ckey" to ts.toString()),
        )
    }

    fun deleteAlbum(albumId: String) {
        request("POST", "/gallery/album/full/$albumId/delete", null, mapOf("tag" to "0"))
    }

    fun movePhoto(photoId: String, targetAlbumId: String): String {
        val data = request(
            "POST",
            "/gallery/image/$photoId/move",
            null,
            mapOf("tag" to "1", "albumId" to targetAlbumId),
        )
        return data?.optJSONObject("copyContent")?.text("id")?.takeIf { it.isNotBlank() } ?: photoId
    }

    fun copyPhoto(photoId: String, targetAlbumId: String): String {
        val data = request(
            "POST",
            "/gallery/full/$photoId/copy",
            null,
            mapOf("tag" to "1", "toAlbum" to targetAlbumId),
        )
        return data?.optJSONObject("content")?.text("id").orEmpty()
    }

    data class UploadSource(
        val file: File,
        val fileName: String,
        val mimeType: String,
        val dateModified: Long,
        val albumId: String,
        val durationSec: Long? = null,
    )

    /** 上传文件到指定相册（创建→分块上传→提交），返回云相册中的照片记录 ID。 */
    fun uploadFile(source: UploadSource, onProgress: (Float) -> Unit): String {
        ensureReady()
        val file = source.file
        val size = file.length()
        if (size <= 0L) throw ApiException("文件为空，无法上传")
        val blockSize = 4 * 1024 * 1024
        val blockCount = ((size + blockSize - 1) / blockSize).toInt()

        class Block(val offset: Long, val length: Int, val md5: String, val sha1: String)

        val blocks = ArrayList<Block>(blockCount)
        val whole = MessageDigest.getInstance("SHA-1")
        FileInputStream(file).use { input ->
            val buf = ByteArray(blockSize)
            var offset = 0L
            while (offset < size) {
                var filled = 0
                while (filled < blockSize) {
                    val n = input.read(buf, filled, blockSize - filled)
                    if (n < 0) break
                    filled += n
                }
                if (filled <= 0) break
                whole.update(buf, 0, filled)
                val md5 = hex(MessageDigest.getInstance("MD5").apply { update(buf, 0, filled) }.digest())
                val sha = hex(MessageDigest.getInstance("SHA-1").apply { update(buf, 0, filled) }.digest())
                blocks.add(Block(offset, filled, md5, sha))
                offset += filled
            }
        }
        if (blocks.isEmpty()) throw ApiException("文件为空，无法上传")
        val wholeSha1 = hex(whole.digest())

        val type = if (source.mimeType.startsWith("video/", ignoreCase = true)) "video" else "image"
        val title = source.fileName.substringBeforeLast('.', source.fileName)
        val content = JSONObject()
            .put("type", type)
            .put("groupId", source.albumId)
            .put("mimeType", source.mimeType)
            .put("fileName", source.fileName)
            .put("title", title)
            .put("sha1", wholeSha1)
            .put("size", size)
            .put("dateModified", source.dateModified)
        val duration = source.durationSec
        if (type == "video" && duration != null && duration > 0) {
            content.put("duration", duration)
        }
        val blockInfos = JSONArray()
        for (b in blocks) {
            blockInfos.put(
                JSONObject()
                    .put("blob", JSONObject())
                    .put("size", b.length)
                    .put("md5", b.md5)
                    .put("sha1", b.sha1)
            )
        }
        val createData = JSONObject().put("content", content).put("block_infos", blockInfos)
        val created = request(
            "POST",
            "/gallery/user/full",
            null,
            mapOf("data" to createData.toString(), "isClientUploadThumbnail" to "false"),
        ) ?: throw ApiException("上传创建失败")

        val photoId = created.optJSONObject("content")?.text("id").orEmpty()
        val kss = created.optJSONObject("kss")
        if (created.bool("fileExists") || kss == null) {
            if (photoId.isBlank()) throw ApiException("上传失败：未返回照片 ID")
            onProgress(1f)
            return photoId
        }
        if (photoId.isBlank()) throw ApiException("上传创建失败：未返回照片 ID")
        val fileMeta = kss.text("file_meta")
        val nodeUrls = kss.optJSONArray("node_urls")
        val nodeUrl = if (nodeUrls != null && nodeUrls.length() > 0) nodeUrls.optString(0) else ""
        if (fileMeta.isBlank() || nodeUrl.isBlank()) throw ApiException("上传创建失败：缺少存储节点信息")
        val metas = kss.optJSONArray("block_metas")
        val commitMetas = ArrayList<String>(blocks.size)
        var uploadedBytes = 0L
        RandomAccessFile(file, "r").use { raf ->
            for (i in blocks.indices) {
                val b = blocks[i]
                val blockMeta = metas?.optJSONObject(i)?.text("block_meta").orEmpty()
                if (blockMeta.isBlank()) throw ApiException("上传失败：缺少分块信息")
                val bytes = ByteArray(b.length)
                raf.seek(b.offset)
                raf.readFully(bytes)
                val url = nodeUrl.trimEnd('/') + "/upload_block_chunk?chunk_pos=$i&&file_meta=" +
                    enc(fileMeta) + "&block_meta=" + enc(blockMeta)
                val resp = Http.execute(
                    url,
                    HttpOptions(
                        method = "POST",
                        headers = mapOf(
                            "User-Agent" to UA,
                            "Content-Type" to "application/octet-stream",
                        ),
                        rawBody = bytes,
                        connectTimeoutMs = 20_000,
                        readTimeoutMs = 120_000,
                    ),
                )
                if (resp.code !in 200..299) throw ApiException("上传分块失败（HTTP ${resp.code}）", resp.code)
                val json = runCatching { JSONObject(resp.text().trim()) }
                    .getOrElse { throw ApiException("上传分块响应解析失败") }
                val stat = json.text("stat")
                if (stat != "BLOCK_COMPLETED") {
                    throw ApiException(
                        "上传分块失败：" + json.text("description").ifBlank { stat.ifBlank { "未知错误" } }
                    )
                }
                val commitMeta = json.text("commit_meta")
                if (commitMeta.isBlank()) throw ApiException("上传分块失败：缺少 commit_meta")
                commitMetas.add(commitMeta)
                uploadedBytes += b.length
                onProgress((uploadedBytes.toFloat() / size.toFloat()).coerceIn(0f, 1f))
            }
        }
        val commitKss = JSONObject().put("file_meta", fileMeta)
        val commitArr = JSONArray()
        for (cm in commitMetas) commitArr.put(JSONObject().put("commit_meta", cm))
        commitKss.put("commit_metas", commitArr)
        val commitBody = JSONObject().put("kss", commitKss)
        val committed = request(
            "POST",
            "/gallery/user/full/$photoId/storage",
            null,
            mapOf("data" to commitBody.toString()),
        )
        val finalId = committed?.optJSONObject("content")?.text("id").orEmpty().ifBlank { photoId }
        onProgress(1f)
        return finalId
    }

    private fun hex(bytes: ByteArray): String {
        val digits = "0123456789abcdef"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(digits[v ushr 4])
            sb.append(digits[v and 0x0F])
        }
        return sb.toString()
    }

    // ------------------------------------------------------------- internal

    private fun ensureReady() {
        val c = creds ?: throw UnauthorizedException()
        synchronized(ensureLock) {
            if (ensuredUserId == c.userId) return
            val info = gated {
                request(
                    "GET", "/mic/keybag/v1/getEncInfo",
                    mapOf("hsid" to "2", "appId" to "micloud", "ts" to now()),
                    null,
                )
            }
            val status = info?.text("e2eeStatus").orEmpty()
            if (status != "close") {
                throw ApiException(
                    if (status.isBlank()) "无法获取云相册加密状态，请稍后重试"
                    else "该账号开启了相册端到端加密，暂不支持查看",
                    600,
                )
            }
            request("POST", "/gallery/user/lite/index/prepare", null, emptyMap())
            ensuredUserId = c.userId
        }
    }

    private fun <T> gated(block: () -> T): T = synchronized(readLock) {
        val now = System.currentTimeMillis()
        val blocked = blockedUntil
        if (blocked > now) throw BlockedException((blocked - now) / 1000 + 1)
        val wait = lastReadAt + READ_INTERVAL_MS - now
        if (wait > 0) {
            try {
                Thread.sleep(wait)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw ApiException("已取消")
            }
        }
        lastReadAt = System.currentTimeMillis()
        try {
            block()
        } catch (e: ApiException) {
            if (e.code == CODE_BLOCKED) {
                blockedUntil = System.currentTimeMillis() + BLOCK_COOLDOWN_MS
                throw BlockedException(BLOCK_COOLDOWN_MS / 1000)
            }
            throw e
        }
    }

    private fun request(
        method: String,
        path: String,
        query: Map<String, String>?,
        form: Map<String, String>?,
    ): JSONObject? {
        val c = creds ?: throw UnauthorizedException()
        return try {
            doRequest(method, path, query, form, c)
        } catch (e: UnauthorizedException) {
            val fresh = refreshAfterUnauthorized(c.serviceToken)
            doRequest(method, path, query, form, fresh)
        }
    }

    private fun refreshAfterUnauthorized(failedToken: String): Credentials {
        synchronized(refreshLock) {
            val current = creds ?: throw UnauthorizedException()
            if (current.serviceToken != failedToken) return current
            val fresh = try {
                XiaomiAuth.refresh(current)
            } catch (e: XiaomiAuthException) {
                throw UnauthorizedException()
            } catch (e: java.io.IOException) {
                throw ApiException("网络错误，无法刷新登录状态", -1)
            }
            creds = fresh
            store.save(fresh)
            return fresh
        }
    }

    private fun doRequest(
        method: String,
        path: String,
        query: Map<String, String>?,
        form: Map<String, String>?,
        c: Credentials,
    ): JSONObject? {
        val url = buildString {
            append(HOST)
            append(path)
            if (!query.isNullOrEmpty()) {
                append("?")
                append(query.entries.joinToString("&") { "${it.key}=${enc(it.value)}" })
            }
        }
        val headers = mapOf(
            "User-Agent" to UA,
            "Cookie" to "serviceToken=${c.serviceToken}; userId=${c.userId}",
        )
        val resp = if (method == "POST") {
            val pairs = ArrayList<Pair<String, String>>()
            form?.forEach { (k, v) -> pairs.add(k to v) }
            pairs.add("serviceToken" to c.serviceToken)
            val body = pairs.joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }
            Http.execute(
                url,
                HttpOptions(method = "POST", headers = headers, form = body, readTimeoutMs = 90_000),
            )
        } else {
            Http.execute(url, HttpOptions(headers = headers, readTimeoutMs = 90_000))
        }

        val setCookies = resp.headerValues("Set-Cookie")
        if (resp.code == 401) throw UnauthorizedException()
        if (resp.code != 200) {
            throw ApiException("请求失败（HTTP ${resp.code}）", resp.code)
        }
        val json = parseEnvelope(resp.text())
        val legacyR = json.optInt("R", 0)
        if (legacyR == 401) throw UnauthorizedException()
        val code = json.optInt("code", 0)
        if (code == 0) {
            val newToken = cookieValue(setCookies, "serviceToken")
            val newUserId = cookieValue(setCookies, "userId")
            if (!newToken.isNullOrBlank() || !newUserId.isNullOrBlank()) {
                updateCredentials(c, newToken, newUserId)
            }
        } else {
            val reason = json.text("reason")
            val desc = json.text("description")
            val msg = desc.ifBlank { reason }.ifBlank { "请求失败（$code）" }
            throw ApiException(msg, code)
        }
        return json.optJSONObject("data")
    }

    @Synchronized
    private fun updateCredentials(used: Credentials, newToken: String?, newUserId: String?) {
        val current = creds ?: return
        val updated = current.copy(
            serviceToken = newToken?.takeIf { it.isNotBlank() } ?: used.serviceToken,
            userId = newUserId?.takeIf { it.isNotBlank() } ?: used.userId,
        )
        if (updated != current) {
            creds = updated
            store.save(updated)
        }
    }

    private fun httpGetText(url: String): String {
        val resp = Http.execute(url, HttpOptions(headers = mapOf("User-Agent" to UA)))
        if (resp.code != 200) throw ApiException("获取下载信息失败（HTTP ${resp.code}）", resp.code)
        return resp.text()
    }

    private fun parseEnvelope(text: String): JSONObject {
        val cleaned = text.substringAfter(JSON_PREFIX, text).trim()
        return try {
            JSONObject(cleaned)
        } catch (e: Exception) {
            throw ApiException("响应解析失败")
        }
    }

    private fun parseJsonp(text: String): JSONObject {
        val open = text.indexOf('(')
        val close = text.lastIndexOf(')')
        val body = if (open >= 0 && close > open) text.substring(open + 1, close) else text
        return try {
            JSONObject(body)
        } catch (e: Exception) {
            throw ApiException("下载信息解析失败")
        }
    }

    private fun parseAlbum(o: JSONObject): Album {
        val thumbs = o.optJSONArray("thumbnails")
        val cover = firstThumbUrl(thumbs)
        val id = o.text("albumId").ifBlank { o.text("id") }
        val name = o.text("name").ifBlank { o.text("fileName") }
        val updated = o.long("lastUpdateTime").let { if (it == 0L) o.long("dateModified") else it }
        return Album(
            id = id,
            name = name,
            mediaCount = o.int("mediaCount"),
            thumbnail = cover,
            updatedAt = updated,
        )
    }

    private fun firstThumbUrl(arr: JSONArray?): String? {
        if (arr == null) return null
        for (i in 0 until arr.length()) {
            val v = arr.opt(i)
            val url = when (v) {
                is JSONObject -> v.text("url")
                is String -> v
                else -> ""
            }
            if (url.isNotBlank()) return url
        }
        return null
    }

    private fun parsePhoto(o: JSONObject): Photo {
        val thumbInfo = o.optJSONObject("thumbnailInfo")
        val bigInfo = o.optJSONObject("bigThumbnailInfo")
        val exif = o.optJSONObject("exifInfo")
        return Photo(
            id = o.text("id"),
            albumId = o.text("groupId"),
            fileName = o.text("fileName"),
            title = o.text("title"),
            type = o.text("type").ifBlank { "image" },
            mimeType = o.text("mimeType"),
            size = o.long("size"),
            sha1 = o.text("sha1"),
            sortTime = o.long("sortTime"),
            dateTaken = o.long("dateTaken"),
            duration = o.long("duration"),
            width = exif?.int("imageWidth") ?: 0,
            height = exif?.int("imageLength") ?: 0,
            isLivePhoto = o.bool("isLivePhoto"),
            isFavorite = o.bool("isFavorite"),
            thumbnail = thumbInfo?.takeIf { it.bool("isUrl") }?.text("data")?.takeIf { it.isNotBlank() },
            bigThumbnail = bigInfo?.takeIf { it.bool("isUrl") }?.text("data")?.takeIf { it.isNotBlank() },
            dateModified = o.long("dateModified"),
            createTime = o.long("createTime"),
            make = exif?.text("make").orEmpty(),
            model = exif?.text("model").orEmpty(),
            videoCodec = exif?.text("codecName").orEmpty(),
            videoFrameRate = exif?.text("rFrameRate").orEmpty(),
            status = o.text("status"),
            descriptionText = o.text("description"),
            sourcePackage = o.text("sourcePackage"),
            isFrontCamera = o.bool("isFrontCamera"),
            geoInfo = parseGeo(o.opt("geoInfo")),
            videoTranscodingStatus = o.text("videoTranscodingStatus"),
            shareId = o.text("shareId"),
        )
    }

    private fun parseGeo(v: Any?): String = when (v) {
        null -> ""
        is JSONObject -> {
            val keys = listOf("address", "city", "province", "country", "district", "name", "location")
            val joined = keys.mapNotNull { k -> v.text(k).takeIf { it.isNotBlank() } }
                .distinct()
                .joinToString(" ")
            joined.ifBlank { v.toString().takeIf { it != "{}" && it != "null" } ?: "" }
        }
        is String -> v.takeIf { it.isNotBlank() && it != "null" } ?: ""
        else -> ""
    }

    private fun cookieValue(headers: List<String>, name: String): String? {
        for (h in headers) {
            val pair = h.substringBefore(';').trim()
            val eq = pair.indexOf('=')
            if (eq > 0 && pair.substring(0, eq).trim() == name) {
                val v = pair.substring(eq + 1).trim()
                if (v.isNotEmpty()) return v
            }
        }
        return null
    }

    private fun now(): String = System.currentTimeMillis().toString()

    private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

    companion object {
        private const val HOST = "https://i.mi.com"
        private const val UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36"
        private const val JSON_PREFIX = "&&&START&&&"
        private const val READ_INTERVAL_MS = 3000L
        private const val BLOCK_COOLDOWN_MS = 5 * 60 * 1000L
        private const val CODE_BLOCKED = 503
    }
}

data class AccountStorage(val used: Long, val total: Long)

data class AccountProfileInfo(val nickname: String?, val avatarUrl: String?)
