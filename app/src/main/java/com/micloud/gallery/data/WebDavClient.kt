package com.micloud.gallery.data

import android.util.Base64
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * 轻量 WebDAV 客户端：PROPFIND 列表、MKCOL、PUT、GET，可选按证书 SHA-256 指纹信任自签 HTTPS。
 */
class WebDavClient(private val target: NasTarget) : NasClient {
    private val basePath: String = normalizePath(target.path)
    private val scheme = if (target.useHttps) "https" else "http"
    private val effectivePort = target.port.takeIf { it > 0 } ?: if (target.useHttps) 443 else 80
    private val pinnedFingerprint = normalizeFingerprint(target.trustFingerprint)
    private val pinnedFactory: SSLSocketFactory? = if (target.useHttps && pinnedFingerprint.isNotEmpty()) {
        runCatching { pinnedSocketFactory(pinnedFingerprint) }.getOrNull()
    } else null
    private val authHeader: String? = if (target.username.isNotBlank() || target.password.isNotBlank()) {
        "Basic " + Base64.encodeToString(
            "${target.username}:${target.password}".toByteArray(Charsets.UTF_8),
            Base64.NO_WRAP,
        )
    } else null

    private fun normalizePath(path: String): String {
        val p = path.trim().replace('\\', '/')
        if (p.isEmpty() || p == "/") return "/"
        return "/" + p.trim('/')
    }

    private fun encodePath(path: String): String {
        val clean = path.replace('\\', '/').trim('/')
        if (clean.isEmpty()) return ""
        return clean.split('/').joinToString("/") { seg ->
            URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
    }

    private fun childPath(parent: String, name: String): String {
        val p = normalizePath(parent)
        return if (p == "/") "/$name" else "$p/$name"
    }

    private fun urlFor(path: String): URL {
        val encoded = encodePath(path)
        val baseEncoded = encodePath(basePath)
        val fullPath = when {
            encoded.isEmpty() && baseEncoded.isEmpty() -> "/"
            encoded.isEmpty() -> "/$baseEncoded"
            baseEncoded.isEmpty() -> "/$encoded"
            else -> "/$baseEncoded/$encoded"
        }
        val portPart = if ((target.useHttps && effectivePort == 443) || (!target.useHttps && effectivePort == 80)) "" else ":$effectivePort"
        return URL("$scheme://${target.host}$portPart$fullPath")
    }

    private fun open(method: String, url: URL, depth: String? = null, contentType: String? = null): HttpURLConnection {
        val c = url.openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 10_000
        c.readTimeout = 60_000
        c.instanceFollowRedirects = true
        c.useCaches = false
        c.setRequestProperty("User-Agent", "MiCloudGallery/1.7")
        authHeader?.let { c.setRequestProperty("Authorization", it) }
        if (depth != null) c.setRequestProperty("Depth", depth)
        if (contentType != null) c.setRequestProperty("Content-Type", contentType)
        if (c is HttpsURLConnection && pinnedFactory != null) {
            c.sslSocketFactory = pinnedFactory
            // 证书链已在 TrustManager 内按 SHA-256 指纹校验，允许自签时主机名不匹配
            c.hostnameVerifier = HostnameVerifier { _, _ -> true }
        }
        return c
    }

    private fun bodyText(c: HttpURLConnection, code: Int): String {
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        return runCatching { stream?.use { String(it.readBytes(), Charsets.UTF_8).take(300) } }.getOrNull().orEmpty()
    }

    private fun propfind(path: String, body: String, depth: String): Pair<Int, String> {
        val conn = open("PROPFIND", urlFor(path), depth, "application/xml; charset=utf-8")
        try {
            conn.doOutput = true
            val bytes = body.toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val code = conn.responseCode
            val text = runCatching {
                val s = if (code in 200..299) conn.inputStream else conn.errorStream
                s?.use { String(it.readBytes(), Charsets.UTF_8) }.orEmpty()
            }.getOrDefault("")
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    private fun describe(t: Throwable): String = when (t) {
        is UnknownHostException -> "DNS 解析失败：找不到主机 ${target.host}"
        is ConnectException -> "无法连接 ${target.host}:$effectivePort（地址不可达或端口未开放）"
        is NoRouteToHostException -> "网络不可达：${t.message ?: target.host}"
        is SocketTimeoutException -> "连接超时：${target.host}:$effectivePort"
        is SSLException -> "TLS 证书校验失败：${t.message ?: "证书不受信任"}（可获取并信任自签证书指纹）"
        else -> unknownHostMessage(t) ?: (t.message ?: "未知网络错误")
    }

    private fun unknownHostMessage(t: Throwable): String? {
        val m = t.message ?: return null
        return when {
            m.contains("Failed to connect", true) || m.contains("ECONNREFUSED", true) -> "无法连接 ${target.host}:$effectivePort（连接被拒绝）"
            m.contains("timeout", true) -> "连接超时：${target.host}:$effectivePort"
            else -> null
        }
    }

    override fun test(onProgress: (String) -> Unit): String {
        onProgress("正在解析域名…")
        try {
            InetAddress.getByName(target.host)
        } catch (t: Throwable) {
            throw NasException(describe(t))
        }
        if (!target.useHttps) {
            onProgress("正在连接 WebDAV（HTTP 明文）…")
        } else {
            onProgress("正在连接 WebDAV（HTTPS）…")
        }
        val (code, _) = try {
            propfind("/", PROPFIND_BASE, "0")
        } catch (t: Throwable) {
            throw NasException(describe(t))
        }
        when (code) {
            200, 207 -> Unit
            401, 403 -> throw NasException("认证失败（HTTP $code），请检查用户名或密码")
            404 -> throw NasException("WebDAV 路径不存在（HTTP 404）：$basePath")
            405 -> throw NasException("服务器不支持 WebDAV PROPFIND（HTTP 405），请检查地址或端口")
            else -> throw NasException("连接失败（HTTP $code）")
        }
        onProgress("正在检查剩余空间…")
        val quotaText = runCatching { readQuota() }.getOrNull()
        onProgress("正在执行写入预检…")
        val probeName = ".micloud_probe_${System.currentTimeMillis()}.txt"
        val probePath = childPath("/", probeName)
        putBytes(probePath, "micloud-gallery-write-probe".toByteArray())
        runCatching { delete(probePath) }
        return buildString {
            append("连接成功：WebDAV 可访问，写入预检通过")
            if (quotaText != null) append("；$quotaText")
            if (!target.useHttps) append("（注意：当前使用 HTTP 明文传输）")
        }
    }

    private fun readQuota(): String? {
        val (code, text) = propfind("/", PROPFIND_QUOTA, "0")
        if (code != 207 && code != 200) return null
        val avail = Regex("<[^>]*quota-available-bytes[^>]*>\\s*([0-9]+)").find(text)?.groupValues?.getOrNull(1)?.toLongOrNull()
            ?: Regex("quota-available-bytes[^>]*>\\s*([0-9]+)").find(text)?.groupValues?.getOrNull(1)?.toLongOrNull()
        val used = Regex("quota-used-bytes[^>]*>\\s*([0-9]+)").find(text)?.groupValues?.getOrNull(1)?.toLongOrNull()
        if (avail == null && used == null) return null
        return buildString {
            append("剩余空间 ")
            append(if (avail != null) "${avail / 1024 / 1024} MB" else "未知")
            if (used != null) append("，已用 ${used / 1024 / 1024} MB")
        }
    }

    private fun putBytes(path: String, data: ByteArray) {
        val conn = open("PUT", urlFor(path), contentType = "application/octet-stream")
        try {
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(data.size)
            conn.outputStream.use { it.write(data) }
            val code = conn.responseCode
            if (code !in 200..299) throw NasException(httpError("写入预检失败", code, bodyText(conn, code)))
            conn.inputStream?.close()
        } finally {
            conn.disconnect()
        }
    }

    private fun delete(path: String) {
        val conn = open("DELETE", urlFor(path))
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw NasException(httpError("删除失败", code, bodyText(conn, code)))
            conn.inputStream?.close()
        } finally {
            conn.disconnect()
        }
    }

    private fun httpError(prefix: String, code: Int, body: String): String {
        val detail = when (code) {
            401, 403 -> "认证失败或无权限"
            404 -> "路径不存在"
            405 -> "方法不允许"
            507 -> "服务器空间不足"
            409 -> "父目录不存在"
            501 -> "服务器不支持 WebDAV"
            else -> "HTTP $code"
        }
        val extra = body.trim().takeIf { it.isNotEmpty() }?.let { "：$it" }.orEmpty()
        return "$prefix（$detail，HTTP $code）$extra"
    }

    override fun list(path: String): List<NasEntry> {
        val (code, text) = try {
            propfind(path, PROPFIND_LIST, "1")
        } catch (t: Throwable) {
            throw NasException(describe(t))
        }
        if (code !in 200..299) throw NasException(httpError("读取目录失败", code, ""))
        return parseMultiStatus(text, path)
    }

    private fun parseMultiStatus(xml: String, requestPath: String): List<NasEntry> {
        val out = ArrayList<NasEntry>()
        val seen = HashSet<String>()
        val parser = XmlPullParserFactory.newInstance().newPullParser()
        parser.setInput(xml.reader())
        var inResponse = false
        var href = ""
        var isDir = false
        var size = 0L
        var lastModified = 0L
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val name = parser.name?.substringAfter(':')?.lowercase(Locale.US).orEmpty()
            when (event) {
                XmlPullParser.START_TAG -> when (name) {
                    "response" -> {
                        inResponse = true
                        href = ""
                        isDir = false
                        size = 0L
                        lastModified = 0L
                    }
                    "collection" -> if (inResponse) isDir = true
                    "href" -> if (inResponse) href = parser.nextText().trim()
                    "getcontentlength" -> if (inResponse) size = parser.nextText().trim().toLongOrNull() ?: 0L
                    "getlastmodified" -> if (inResponse) lastModified = parseHttpDate(parser.nextText().trim())
                }
                XmlPullParser.END_TAG -> if (name == "response" && inResponse) {
                    inResponse = false
                    val decodedPath = decodeHrefPath(href)
                    val baseNorm = normalizePath(basePath).trimEnd('/').ifEmpty { "/" }
                    val reqNorm = normalizePath(requestPath).trimEnd('/')
                    val expectedFull = when {
                        reqNorm.isEmpty() || reqNorm == "/" -> baseNorm
                        baseNorm == "/" -> reqNorm
                        else -> "$baseNorm$reqNorm"
                    }.ifEmpty { "/" }
                    val normalizedHref = decodedPath.trimEnd('/').ifEmpty { "/" }
                    val nameText = decodedPath.trimEnd('/').substringAfterLast('/', "")
                    if (nameText.isNotEmpty() && nameText != "." && nameText != ".." &&
                        normalizedHref != expectedFull &&
                        seen.add(nameText)
                    ) {
                        out.add(NasEntry(nameText, isDir, size, lastModified))
                    }
                }
            }
            event = parser.next()
        }
        return out.sortedWith(compareByDescending<NasEntry> { it.isDir }.thenBy { it.name.lowercase(Locale.US) })
    }

    private fun decodeHrefPath(href: String): String {
        val path = runCatching { URL(href).path }.getOrNull()
            ?: href.substringBefore('?').substringBefore('#')
        return decodePath(path)
    }

    private fun decodePath(path: String): String {
        return path.split('/').joinToString("/") { seg ->
            runCatching { URLDecoder.decode(seg.replace("+", "%2B"), "UTF-8") }.getOrDefault(seg)
        }
    }

    private fun parseHttpDate(text: String): Long {
        if (text.isBlank()) return 0L
        val patterns = arrayOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
        )
        for (p in patterns) {
            val v = runCatching {
                val fmt = java.text.SimpleDateFormat(p, Locale.US)
                fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
                fmt.parse(text)?.time ?: 0L
            }.getOrDefault(0L)
            if (v > 0L) return v
        }
        return 0L
    }

    private fun mkdirs(remoteDir: String) {
        val clean = remoteDir.replace('\\', '/').trim('/')
        if (clean.isEmpty()) return
        var current = ""
        for (seg in clean.split('/').filter { it.isNotEmpty() }) {
            current = if (current.isEmpty()) "/$seg" else "$current/$seg"
            val conn = open("MKCOL", urlFor(current))
            try {
                val code = conn.responseCode
                if (code !in 200..299 && code != 405) {
                    val msg = httpError("创建目录失败", code, bodyText(conn, code))
                    throw NasException("$msg（$current）")
                }
                conn.inputStream?.close()
            } finally {
                conn.disconnect()
            }
        }
    }

    override fun upload(remotePath: String, input: InputStream, size: Long, onProgress: (Float) -> Unit) {
        try {
            val normalized = if (remotePath.startsWith("/")) remotePath else "/$remotePath"
            val parent = normalized.substringBeforeLast('/', "")
            if (parent.isNotEmpty() && parent != "/") mkdirs(parent)
            val conn = open("PUT", urlFor(normalized), contentType = "application/octet-stream")
            try {
                conn.doOutput = true
                if (size >= 0) {
                    conn.setFixedLengthStreamingMode(size)
                } else {
                    conn.setChunkedStreamingMode(64 * 1024)
                }
                val buf = ByteArray(64 * 1024)
                var done = 0L
                onProgress(0f)
                conn.outputStream.use { out ->
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (n == 0) continue
                        out.write(buf, 0, n)
                        done += n
                        if (size > 0) onProgress((done.toFloat() / size.toFloat()).coerceIn(0f, 1f))
                    }
                    out.flush()
                }
                val code = conn.responseCode
                if (code !in 200..299) throw NasException(httpError("上传失败", code, bodyText(conn, code)))
                conn.inputStream?.close()
                onProgress(1f)
            } finally {
                conn.disconnect()
            }
        } catch (t: Throwable) {
            if (t is NasException) throw t
            throw NasException("上传失败：${describe(t)}")
        }
    }

    override fun download(remotePath: String, output: OutputStream, onProgress: (Float) -> Unit) {
        try {
            val conn = open("GET", urlFor(remotePath))
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw NasException(httpError("下载失败", code, bodyText(conn, code)))
                val total = conn.contentLengthLong
                val buf = ByteArray(64 * 1024)
                var done = 0L
                onProgress(0f)
                conn.inputStream.use { inp ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n < 0) break
                        if (n == 0) continue
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                    output.flush()
                }
                onProgress(1f)
            } finally {
                conn.disconnect()
            }
        } catch (t: Throwable) {
            if (t is NasException) throw t
            throw NasException("下载失败：${describe(t)}")
        }
    }

    override fun close() {}

    companion object {
        private const val PROPFIND_BASE = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>"""

        private const val PROPFIND_LIST = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:displayname/><d:resourcetype/><d:getcontentlength/><d:getlastmodified/></d:prop></d:propfind>"""

        private const val PROPFIND_QUOTA = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:quota-available-bytes/><d:quota-used-bytes/></d:prop></d:propfind>"""

        fun normalizeFingerprint(fp: String): String =
            fp.replace(":", "").replace(" ", "").trim().lowercase(Locale.US)

        fun sha256Hex(bytes: ByteArray): String {
            val md = MessageDigest.getInstance("SHA-256")
            return md.digest(bytes).joinToString("") { "%02x".format(it) }
        }

        private fun pinnedSocketFactory(fingerprint: String): SSLSocketFactory {
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    val leaf = chain?.firstOrNull() ?: throw CertificateException("服务器未提供证书")
                    val actual = sha256Hex(leaf.encoded)
                    if (!actual.equals(fingerprint, ignoreCase = true)) {
                        throw CertificateException("证书指纹不匹配，实际为 $actual")
                    }
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf(tm), SecureRandom())
            return ctx.socketFactory
        }

        /** 仅用于读取自签证书指纹供用户确认，不用于传输账号密码。 */
        fun fetchCertificateFingerprint(target: NasTarget): String {
            if (!target.useHttps) throw NasException("当前连接未启用 HTTPS，无需证书指纹")
            val scheme = "https"
            val port = target.port.takeIf { it > 0 } ?: if (target.useHttps) 443 else 80
            val portPart = if ((target.useHttps && port == 443) || (!target.useHttps && port == 80)) "" else ":$port"
            val url = URL("$scheme://${target.host}$portPart/")
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf(trustAll), SecureRandom())
            val conn = url.openConnection() as HttpsURLConnection
            conn.sslSocketFactory = ctx.socketFactory
            conn.hostnameVerifier = HostnameVerifier { _, _ -> true }
            conn.connectTimeout = 8_000
            conn.readTimeout = 8_000
            conn.requestMethod = "HEAD"
            try {
                conn.connect()
                runCatching { conn.responseCode }
                val cert = conn.serverCertificates?.firstOrNull() as? X509Certificate
                    ?: throw NasException("服务器未返回证书")
                return sha256Hex(cert.encoded).chunked(2).joinToString(":")
            } catch (t: Throwable) {
                if (t is NasException) throw t
                throw NasException("获取证书失败：${t.message ?: "网络错误"}")
            } finally {
                conn.disconnect()
            }
        }

        private fun normalizePathStatic(path: String): String {
            val p = path.trim().replace('\\', '/')
            if (p.isEmpty() || p == "/") return "/"
            return "/" + p.trim('/')
        }
    }
}
