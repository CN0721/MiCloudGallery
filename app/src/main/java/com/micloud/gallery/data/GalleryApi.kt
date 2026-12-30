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

    fun downloadOriginal(
        photo: Photo,
        sink: OutputStream,
        isCancelled: () -> Boolean = { false },
        onProgress: (Long, Long) -> Unit,
    ) {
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
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("下载已取消")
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

    /**
     * 断点续传下载到临时文件，并在完成后校验大小与 SHA-1。
     * 服务器不支持 Range（返回 200）时会自动从头写入。
     */
    fun downloadToFile(
        photo: Photo,
        target: File,
        resume: Boolean = true,
        isCancelled: () -> Boolean = { false },
        onProgress: (Long, Long) -> Unit,
    ): File {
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
        val targetJson = parseJsonp(httpGetText(lookupUrl))
        val fileUrl = targetJson.text("url")
        val meta = targetJson.text("meta")
        if (fileUrl.isBlank() || meta.isBlank()) throw ApiException("下载地址解析失败")

        target.parentFile?.mkdirs()
        val existing = if (resume && target.isFile) target.length().coerceAtLeast(0L) else 0L
        val headers = mutableMapOf("User-Agent" to UA)
        if (existing > 0) headers["Range"] = "bytes=$existing-"
        val conn = Http.open(
            fileUrl,
            HttpOptions(
                method = "POST",
                headers = headers,
                form = "meta=" + enc(meta),
                connectTimeoutMs = 20_000,
                readTimeoutMs = 120_000,
            ),
        )
        try {
            val code = conn.responseCode
            if (code == 416 && existing > 0) {
                throw ApiException("断点位置无效，需要重新下载", 416)
            }
            if (code != 206 && code !in 200..299) throw ApiException("下载失败（HTTP $code）", code)
            val contentType = conn.contentType.orEmpty()
            if (contentType.startsWith("application/json") || contentType.startsWith("text/")) {
                val msg = conn.errorStream?.use { Http.readAll(it).toString(Charsets.UTF_8) }
                    ?: conn.inputStream.use { Http.readAll(it).toString(Charsets.UTF_8) }
                throw ApiException("下载失败：${msg.take(200)}")
            }
            val append = code == 206 && existing > 0
            val startOffset = if (append) existing else 0L
            var total = when {
                append -> parseContentRangeTotal(conn.getHeaderField("Content-Range"))
                    ?: conn.contentLengthLong.takeIf { it > 0 }?.plus(startOffset)
                    ?: photo.size
                else -> conn.contentLengthLong.takeIf { it > 0 } ?: photo.size
            }
            if (total <= 0L) total = photo.size
            RandomAccessFile(target, "rw").use { raf ->
                if (!append) raf.setLength(0)
                raf.seek(startOffset)
                var done = startOffset
                conn.inputStream.use { source ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) throw kotlinx.coroutines.CancellationException("下载已取消")
                        val n = source.read(buf)
                        if (n < 0) break
                        raf.write(buf, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (isCancelled()) throw kotlinx.coroutines.CancellationException("下载已取消")
        val len = target.length()
        val liveCandidate = photo.looksLikeLivePhoto
        if (photo.size > 0L && len != photo.size) {
            if (!liveCandidate || len < photo.size) {
                throw ApiException("下载不完整：已下载 $len 字节，应为 ${photo.size} 字节")
            }
        }
        if (photo.sha1.isNotBlank()) {
            val actual = sha1File(target)
            if (!actual.equals(photo.sha1, ignoreCase = true)) {
                // 部分实况照片云端 sha1/size 只对应静态图，完整文件包含内嵌 MP4，允许继续后续结构解析
                if (!liveCandidate) throw ApiException("下载校验失败：SHA-1 不一致")
            }
        }
        if (liveCandidate && !fileContainsBytes(target, "ftyp")) {
            // JSONP 下载接口对部分实况照片只返回静态图，尝试走 KSS 块下载路径取原文件
            val kssFile = File(target.parentFile, target.name + ".kss")
            runCatching {
                downloadKssToFile(photo, kssFile, isCancelled) { done, total -> onProgress(done, total) }
                if (fileContainsBytes(kssFile, "ftyp") || kssFile.length() > target.length()) {
                    target.delete()
                    if (!kssFile.renameTo(target)) {
                        kssFile.copyTo(target, overwrite = true)
                        kssFile.delete()
                    }
                } else {
                    kssFile.delete()
                }
            }.onFailure { kssFile.delete() }
        }
        return target
    }

    private fun downloadKssToFile(
        photo: Photo,
        target: File,
        isCancelled: () -> Boolean,
        onProgress: (Long, Long) -> Unit,
    ): File {
        val data = gated {
            request(
                "GET", "/gallery/image/storage",
                mapOf("ts" to now(), "id" to photo.id),
                null,
            )
        }
        val kss = data?.optJSONObject("kss") ?: throw ApiException("KSS 下载信息为空")
        val blocks = kss.optJSONArray("blocks") ?: throw ApiException("KSS 块列表为空")
        val keyHex = kss.text("secure_key")
        val key = hexBytes(keyHex)
        if (key.isEmpty()) throw ApiException("KSS 密钥无效")
        val total = (0 until blocks.length()).sumOf { blocks.optJSONObject(it)?.long("size") ?: 0L }
        var done = 0L
        target.parentFile?.mkdirs()
        target.outputStream().use { output ->
            for (i in 0 until blocks.length()) {
                if (isCancelled()) throw kotlinx.coroutines.CancellationException("下载已取消")
                val block = blocks.optJSONObject(i) ?: continue
                val urls = block.optJSONArray("urls")
                val url = if (urls != null && urls.length() > 0) urls.optString(0) else ""
                if (url.isBlank()) throw ApiException("KSS 块地址为空")
                val resp = Http.execute(
                    url,
                    HttpOptions(headers = mapOf("User-Agent" to UA), readTimeoutMs = 120_000),
                )
                if (resp.code != 200) throw ApiException("KSS 下载失败（HTTP ${resp.code}）", resp.code)
                val plain = rc4(key, resp.body)
                val expect = block.text("sha1")
                if (expect.isNotBlank() && !hex(java.security.MessageDigest.getInstance("SHA-1").digest(plain)).equals(expect, ignoreCase = true)) {
                    throw ApiException("KSS 块校验失败")
                }
                output.write(plain)
                done += plain.size
                onProgress(done, total.coerceAtLeast(done))
            }
        }
        return target
    }

    private fun rc4(key: ByteArray, data: ByteArray): ByteArray {
        val s = IntArray(256) { it }
        var j = 0
        for (i in 0..255) {
            j = (j + s[i] + (key[i % key.size].toInt() and 0xff)) and 0xff
            val t = s[i]; s[i] = s[j]; s[j] = t
        }
        var i = 0
        j = 0
        val out = ByteArray(data.size)
        for (k in data.indices) {
            i = (i + 1) and 0xff
            j = (j + s[i]) and 0xff
            val t = s[i]; s[i] = s[j]; s[j] = t
            out[k] = (data[k].toInt() xor s[(s[i] + s[j]) and 0xff]).toByte()
        }
        return out
    }

    private fun hexBytes(text: String): ByteArray {
        if (text.isBlank() || text.length % 2 != 0) return ByteArray(0)
        return ByteArray(text.length / 2) { i ->
            text.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte() ?: return ByteArray(0)
        }
    }

    private fun fileContainsBytes(file: File, needle: String): Boolean {
        if (!file.isFile) return false
        val pattern = needle.toByteArray(Charsets.ISO_8859_1)
        return try {
            file.inputStream().use { input ->
                val buf = ByteArray(512 * 1024)
                var carry = ByteArray(0)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    val chunk = carry + buf.copyOf(n)
                    outer@ for (i in 0..(chunk.size - pattern.size)) {
                        for (k in pattern.indices) {
                            if (chunk[i + k] != pattern[k]) continue@outer
                        }
                        return true
                    }
                    carry = if (chunk.size >= pattern.size) chunk.copyOfRange(chunk.size - pattern.size, chunk.size) else chunk
                }
            }
            false
        } catch (t: Throwable) {
            false
        }
    }

    private fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.lastIndexOf('/')
        if (slash < 0) return null
        return header.substring(slash + 1).trim().toLongOrNull()
    }

    private fun sha1File(file: File): String {
        val md = java.security.MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return hex(md.digest())
    }

    // ------------------------------------------------------------- trash

    fun trash(maxTag: String = "0", limit: Int = 50): TrashPage {
        ensureReady()
        var cursor = maxTag
        var lastPage = false
        val collected = ArrayList<TrashItem>()
        var pageCount = 0
        while (pageCount < 20) {
            pageCount++
            val previousCursor = cursor
            val data = request(
                "GET", "/gallery/deleted_v2",
                mapOf("_dc" to now().toString(), "maxTag" to cursor, "limit" to limit.toString()),
                null,
            ) ?: throw ApiException("无法获取回收站")
            val arr = data.optJSONArray("content")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val photo = parsePhoto(o)
                    if (photo.id.isBlank()) continue
                    collected.add(
                        TrashItem(
                            photo = photo,
                            tag = o.text("tag"),
                            deleteTime = o.long("deleteTime"),
                        )
                    )
                }
            }
            lastPage = data.optBoolean("lastPage", true)
            val next = data.text("syncTag").ifBlank { cursor }
            cursor = next
            if (lastPage || next == previousCursor) break
            // 与官方回收站前端一致：首次打开(maxTag=0)一路跟 syncTag 拉完全部页；
            // “加载更多”只拉一页，避免一次请求过深。
            if (maxTag != "0" && collected.isNotEmpty()) break
        }
        return TrashPage(
            items = collected.distinctBy { it.photo.id },
            isLastPage = lastPage,
            nextCursor = cursor,
        )
    }

    fun restoreTrashPhoto(id: String, tag: String, userId: String?): Photo? {
        val form = mutableMapOf("id" to id, "tag" to tag)
        if (!userId.isNullOrBlank()) form["uuid"] = userId
        val data = request("POST", "/gallery/info/recovery", null, form)
        return data?.optJSONObject("content")?.let { parsePhoto(it) }
    }

    fun purgeTrashPhoto(id: String, ckey: String, userId: String?): Boolean {
        val form = mutableMapOf("id" to id, "ckey" to ckey)
        if (!userId.isNullOrBlank()) form["uuid"] = userId
        request("POST", "/gallery/info/purge", null, form)
        return true
    }

    // --------------------------------------------------------- account / quota

    fun storageQuota(): AccountStorage {
        val data = request("GET", "/status/alldetail", mapOf("ts" to now()), null)
            ?: throw ApiException("无法获取云空间信息")
        return AccountStorage(
            used = data.long("used"),
            total = data.long("totalQuota"),
            usedDetail = parseStorageDetail(data.opt("usedDetail")),
            totalDetail = parseStorageDetail(data.opt("totalDetail")),
            level = parseAccountLevel(data.opt("level")),
        )
    }

    private fun parseStorageDetail(raw: Any?): List<AccountStorageDetail> {
        val out = ArrayList<AccountStorageDetail>()
        fun add(text: String, size: Long) {
            if (size > 0L && text.isNotBlank()) out.add(AccountStorageDetail(text = text, size = size))
        }
        when (raw) {
            is JSONObject -> {
                val keys = raw.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    when (val v = raw.opt(key)) {
                        is JSONObject -> {
                            val text = listOf("text", "name", "title").firstNotNullOfOrNull { k ->
                                v.text(k).takeIf { it.isNotBlank() }
                            } ?: key
                            val size = v.long("size").let { if (it > 0L) it else v.long("used") }
                            add(text, size)
                        }
                        is Number -> add(key, v.toLong())
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until raw.length()) {
                    val o = raw.optJSONObject(i) ?: continue
                    val text = listOf("text", "name", "title", "type", "key")
                        .firstNotNullOfOrNull { k -> o.text(k).takeIf { it.isNotBlank() } }
                        ?: continue
                    val size = o.long("size").let { if (it > 0L) it else o.long("used") }
                    add(text, size)
                }
            }
        }
        return out.distinctBy { it.text }.sortedByDescending { it.size }
    }

    private fun parseAccountLevel(raw: Any?): String? {
        if (raw == null || raw == JSONObject.NULL) return null
        return when (raw) {
            is Number -> raw.toLong().toString().takeIf { raw.toLong() > 0L }
            is String -> raw.trim().takeIf { it.isNotEmpty() && it != "null" }
            is JSONObject -> listOf("name", "text", "title", "level", "desc", "description")
                .firstNotNullOfOrNull { k -> raw.text(k).takeIf { it.isNotBlank() } }
            else -> null
        }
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
        fun pick(vararg keys: String): String? =
            keys.firstNotNullOfOrNull { key -> root.text(key).takeIf { it.isNotBlank() } }
        return AccountProfileInfo(
            nickname = nick,
            avatarUrl = avatar,
            email = pick("email", "mail", "emailAddress"),
            phone = pick("phone", "mobile", "phoneNumber", "miliaoPhone"),
            region = pick("region", "location", "area", "city"),
            birthday = pick("birthday", "birthDay"),
            gender = pick("sex", "gender"),
            registerTime = pick("registerTime", "ctime", "createTime", "regTime"),
            introduce = pick("introduce", "signature", "description", "bio"),
        )
    }

    fun deletePhoto(id: String) {
        request("POST", "/gallery/info/delete", null, mapOf("id" to id))
    }

    fun renamePhoto(photo: Photo, newFileName: String): Boolean {
        ensureReady()
        val ts = System.currentTimeMillis()
        val title = newFileName.substringBeforeLast('.', newFileName)
        val content = JSONObject()
            .put("id", photo.id)
            .put("fileName", newFileName)
            .put("title", title)
            .put("type", photo.type)
            .put("mimeType", photo.mimeType)
            .put("groupId", photo.albumId)
            .put("sha1", photo.sha1)
            .put("size", photo.size)
            .put("dateModified", ts)
            .put("status", "custom")
        val payload = JSONObject().put("content", content)
        return try {
            requestJson("POST", "/gallery/user/full/${photo.id}", payload)
            true
        } catch (e: UnauthorizedException) {
            throw e
        } catch (t: Throwable) {
            request(
                "POST",
                "/gallery/user/full/${photo.id}",
                null,
                mapOf("content" to content.toString(), "ckey" to ts.toString()),
            )
            true
        }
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
        if (type == "image" && looksLikeMotionPhotoFile(file)) {
            content.put("isLivePhoto", true)
        }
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

    private fun looksLikeMotionPhotoFile(file: File): Boolean {
        return try {
            val max = minOf(file.length(), 2L * 1024 * 1024).toInt()
            val head = ByteArray(max)
            FileInputStream(file).use { it.read(head) }
            val text = head.toString(Charsets.ISO_8859_1)
            text.contains("MicroVideo") || text.contains("MotionPhoto") || text.contains("GCamera:MotionPhoto")
        } catch (t: Throwable) {
            false
        }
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

    private fun requestJson(
        method: String,
        path: String,
        body: JSONObject,
    ): JSONObject? {
        val c = creds ?: throw UnauthorizedException()
        return try {
            doJsonRequest(method, path, body, c)
        } catch (e: UnauthorizedException) {
            val fresh = refreshAfterUnauthorized(c.serviceToken)
            doJsonRequest(method, path, body, fresh)
        }
    }

    private fun doJsonRequest(
        method: String,
        path: String,
        body: JSONObject,
        c: Credentials,
    ): JSONObject? {
        val url = HOST + path
        val headers = mapOf(
            "User-Agent" to UA,
            "Cookie" to "serviceToken=${c.serviceToken}; userId=${c.userId}",
            "Content-Type" to "application/json; charset=UTF-8",
        )
        val resp = Http.execute(
            url,
            HttpOptions(
                method = method,
                headers = headers,
                rawBody = body.toString().toByteArray(Charsets.UTF_8),
                readTimeoutMs = 90_000,
            ),
        )
        val setCookies = resp.headerValues("Set-Cookie")
        if (resp.code == 401) throw UnauthorizedException()
        if (resp.code != 200) throw ApiException("请求失败（HTTP ${resp.code}）", resp.code)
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
            AppLogger.log("API", "$method $path code=$code msg=${msg.take(200)}")
            throw ApiException(msg, code)
        }
        return json.optJSONObject("data")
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
            AppLogger.log("API", "$method $path code=$code msg=${msg.take(200)}")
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

data class AccountStorageDetail(
    val text: String,
    val size: Long,
)

data class AccountStorage(
    val used: Long,
    val total: Long,
    val usedDetail: List<AccountStorageDetail> = emptyList(),
    val totalDetail: List<AccountStorageDetail> = emptyList(),
    val level: String? = null,
)

data class AccountProfileInfo(
    val nickname: String?,
    val avatarUrl: String?,
    val email: String? = null,
    val phone: String? = null,
    val region: String? = null,
    val birthday: String? = null,
    val gender: String? = null,
    val registerTime: String? = null,
    val introduce: String? = null,
)
