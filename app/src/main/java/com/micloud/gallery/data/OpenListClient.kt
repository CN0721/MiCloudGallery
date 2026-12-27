package com.micloud.gallery.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

private const val CONNECT_TIMEOUT_MS = 8_000
private const val READ_TIMEOUT_MS = 30_000
private const val TRANSFER_READ_TIMEOUT_MS = 60_000
private const val BUFFER_SIZE = 64 * 1024

data class OpenListEntry(
    val name: String,
    val isDir: Boolean,
    val size: Long,
)

class OpenListException(message: String) : Exception(message)

class OpenListClient(
    private val baseUrl: String,
    private val username: String,
    private val password: String,
) {
    private val root: String = baseUrl.trim().trimEnd('/')

    @Volatile
    private var token: String? = null

    suspend fun test(): String = withContext(Dispatchers.IO) {
        try {
            token = null
            login()
            val entries = fetchList("/")
            "连接成功，根目录可访问（共 ${entries.size} 项）"
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpenListException) {
            throw e
        } catch (e: Exception) {
            throw OpenListException("连接测试失败：${describe(e)}")
        }
    }

    suspend fun list(path: String): List<OpenListEntry> = withContext(Dispatchers.IO) {
        try {
            fetchList(normalizePath(path))
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpenListException) {
            throw e
        } catch (e: Exception) {
            throw OpenListException("读取目录失败：${describe(e)}")
        }
    }

    suspend fun upload(
        remotePath: String,
        input: InputStream,
        size: Long,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.IO) {
        try {
            val auth = ensureToken()
            val filePath = encodeFilePath(remotePath)
            val conn = openConnection(apiUrl("/api/fs/put"), "PUT", TRANSFER_READ_TIMEOUT_MS)
            try {
                conn.setRequestProperty("Authorization", auth)
                conn.setRequestProperty("File-Path", filePath)
                conn.setRequestProperty("Content-Type", "application/octet-stream")
                conn.doOutput = true
                if (size >= 0) {
                    conn.setRequestProperty("Content-Length", size.toString())
                    conn.setFixedLengthStreamingMode(size)
                } else {
                    conn.setChunkedStreamingMode(BUFFER_SIZE)
                }
                val buffer = ByteArray(BUFFER_SIZE)
                var written = 0L
                onProgress(0f)
                conn.outputStream.use { out ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        out.write(buffer, 0, n)
                        written += n
                        if (size > 0) {
                            onProgress((written.toFloat() / size.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    out.flush()
                }
                val http = conn.responseCode
                val text = readBody(conn, http)
                if (http != 200) {
                    throw OpenListException("上传失败：${errorMessageFromText(text, http)}")
                }
                val json = parseJson(text, "上传")
                val code = responseCode(json)
                if (code != 200) {
                    if (code == 401) token = null
                    throw OpenListException("上传失败：${responseMessage(json) ?: "服务端返回错误码 $code"}")
                }
                onProgress(1f)
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpenListException) {
            throw e
        } catch (e: Exception) {
            throw OpenListException("上传失败：${describe(e)}")
        }
    }

    suspend fun download(
        remotePath: String,
        output: OutputStream,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.IO) {
        try {
            val target = normalizePath(remotePath)
            val json = postJson(
                "/api/fs/get",
                JSONObject()
                    .put("path", target)
                    .put("password", ""),
                "获取下载地址",
            )
            val data = json.optJSONObject("data")
                ?: throw OpenListException("获取下载地址失败：响应缺少 data")
            val raw = stringValue(data, "raw_url") ?: stringValue(data, "url")
                ?: throw OpenListException("获取下载地址失败：响应未提供下载链接")
            val url = if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
                raw
            } else {
                if (root.isBlank()) throw OpenListException("服务器地址不能为空")
                "$root/${raw.trimStart('/')}"
            }
            val conn = openConnection(url, "GET", TRANSFER_READ_TIMEOUT_MS)
            try {
                if (url.startsWith("$root/")) {
                    token?.let { conn.setRequestProperty("Authorization", it) }
                }
                val http = conn.responseCode
                if (http != 200) {
                    val text = readBody(conn, http)
                    throw OpenListException("下载失败：${errorMessageFromText(text, http)}")
                }
                val total = conn.contentLengthLong
                val buffer = ByteArray(BUFFER_SIZE)
                var done = 0L
                onProgress(0f)
                conn.inputStream.use { input ->
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        output.write(buffer, 0, n)
                        done += n
                        if (total > 0) {
                            onProgress((done.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                output.flush()
                onProgress(1f)
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpenListException) {
            throw e
        } catch (e: Exception) {
            throw OpenListException("下载失败：${describe(e)}")
        }
    }

    private fun fetchList(path: String): List<OpenListEntry> {
        val json = postJson(
            "/api/fs/list",
            JSONObject()
                .put("path", path)
                .put("password", "")
                .put("page", 1)
                .put("per_page", 200)
                .put("refresh", false),
            "读取目录",
        )
        val data = json.optJSONObject("data")
        val content: JSONArray? = data?.optJSONArray("content")
        val entries = ArrayList<OpenListEntry>()
        if (content != null) {
            for (i in 0 until content.length()) {
                val item = content.optJSONObject(i) ?: continue
                val name = stringValue(item, "name")?.takeIf { it.isNotBlank() } ?: continue
                val isDir = booleanValue(item, "is_dir", "isDir")
                val size = longValue(item, "size")
                entries.add(OpenListEntry(name, isDir, size))
            }
        }
        entries.sortWith(
            compareBy<OpenListEntry> { !it.isDir }
                .thenBy { it.name.lowercase(Locale.ROOT) }
                .thenBy { it.name }
        )
        return entries
    }

    private fun login(): String {
        try {
            val payload = JSONObject()
                .put("username", username)
                .put("password", password)
                .toString()
                .toByteArray(Charsets.UTF_8)
            val conn = openConnection(apiUrl("/api/auth/login"), "POST", READ_TIMEOUT_MS)
            try {
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setRequestProperty("Accept", "application/json")
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(payload.size)
                conn.outputStream.use { it.write(payload) }
                val http = conn.responseCode
                val text = readBody(conn, http)
                if (http !in 200..299) {
                    throw OpenListException("登录失败：${errorMessageFromText(text, http)}")
                }
                val json = parseJson(text, "登录")
                val code = responseCode(json)
                if (code != 200) {
                    throw OpenListException("登录失败：${responseMessage(json) ?: "服务端返回错误码 $code"}")
                }
                val newToken = stringValue(json.optJSONObject("data") ?: JSONObject(), "token")
                    ?: throw OpenListException("登录失败：未获取到访问令牌，请检查用户名和密码")
                token = newToken
                return newToken
            } finally {
                conn.disconnect()
            }
        } catch (e: OpenListException) {
            throw e
        } catch (e: Exception) {
            throw OpenListException("登录失败：${describe(e)}")
        }
    }

    private fun ensureToken(): String = token ?: login()

    private fun postJson(path: String, payload: JSONObject, action: String): JSONObject {
        val auth = ensureToken()
        val bytes = payload.toString().toByteArray(Charsets.UTF_8)
        val conn = openConnection(apiUrl(path), "POST", READ_TIMEOUT_MS)
        try {
            conn.setRequestProperty("Authorization", auth)
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "application/json")
            conn.doOutput = true
            conn.setFixedLengthStreamingMode(bytes.size)
            conn.outputStream.use { it.write(bytes) }
            val http = conn.responseCode
            val text = readBody(conn, http)
            if (http !in 200..299) {
                if (http == 401) token = null
                throw OpenListException("${action}失败：${errorMessageFromText(text, http)}")
            }
            val json = parseJson(text, action)
            val code = responseCode(json)
            if (code != 200) {
                if (code == 401) token = null
                throw OpenListException("${action}失败：${responseMessage(json) ?: "服务端返回错误码 $code"}")
            }
            return json
        } finally {
            conn.disconnect()
        }
    }

    private fun apiUrl(path: String): String {
        if (root.isBlank()) throw OpenListException("服务器地址不能为空")
        if (!root.startsWith("http://", ignoreCase = true) && !root.startsWith("https://", ignoreCase = true)) {
            throw OpenListException("服务器地址需以 http:// 或 https:// 开头")
        }
        return root + path
    }

    private fun openConnection(url: String, method: String, readTimeoutMs: Int): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = readTimeoutMs
        conn.instanceFollowRedirects = true
        conn.useCaches = false
        return conn
    }

    private fun normalizePath(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return "/"
        return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    private fun encodeFilePath(remotePath: String): String {
        val segments = remotePath.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return "/"
        return segments.joinToString(separator = "/", prefix = "/") { segment ->
            URLEncoder.encode(segment, "UTF-8")
        }
    }

    private fun readBody(conn: HttpURLConnection, http: Int): String {
        val stream = try {
            if (http in 200..299) conn.inputStream else conn.errorStream
        } catch (e: Exception) {
            null
        } ?: return ""
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
            }
            out.toByteArray().toString(Charsets.UTF_8)
        }
    }

    private fun parseJson(text: String, action: String): JSONObject {
        try {
            return JSONObject(text)
        } catch (e: Exception) {
            val preview = text.trim().lineSequence().joinToString(" ").take(120)
            val detail = if (preview.isEmpty()) {
                "服务器返回了空响应"
            } else {
                "服务器返回了无法解析的数据：$preview"
            }
            throw OpenListException("${action}失败：$detail")
        }
    }

    private fun responseCode(json: JSONObject): Int {
        if (!json.has("code") || json.isNull("code")) return -1
        return when (val value = json.opt("code")) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull() ?: -1
            else -> -1
        }
    }

    private fun responseMessage(json: JSONObject): String? {
        for (key in arrayOf("message", "msg", "error")) {
            val message = stringValue(json, key)?.trim()
            if (!message.isNullOrEmpty()) return message
        }
        return null
    }

    private fun errorMessageFromText(text: String, http: Int): String {
        val parsed = runCatching { JSONObject(text) }.getOrNull()
        val message = parsed?.let { responseMessage(it) }
        if (!message.isNullOrEmpty()) return message
        val plain = text.trim()
        if (plain.isNotEmpty() && !plain.startsWith("<")) return plain.take(160)
        return "服务器返回 HTTP $http"
    }

    private fun stringValue(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.opt(key) ?: return null
        val text = if (value is String) value else value.toString()
        return text.takeIf { it.isNotEmpty() }
    }

    private fun booleanValue(obj: JSONObject, vararg keys: String): Boolean {
        for (key in keys) {
            if (!obj.has(key) || obj.isNull(key)) continue
            return when (val value = obj.opt(key)) {
                is Boolean -> value
                is Number -> value.toInt() != 0
                is String -> value.equals("true", ignoreCase = true) || value == "1"
                else -> false
            }
        }
        return false
    }

    private fun longValue(obj: JSONObject, key: String): Long {
        if (!obj.has(key) || obj.isNull(key)) return 0L
        return when (val value = obj.opt(key)) {
            is Number -> value.toLong()
            is String -> value.trim().toLongOrNull() ?: 0L
            else -> 0L
        }
    }

    private fun describe(e: Throwable): String = when (e) {
        is UnknownHostException -> "无法解析服务器地址，请检查地址与网络"
        is ConnectException -> "无法连接服务器，请检查地址与端口"
        is SocketTimeoutException -> "连接或读取超时，请稍后重试"
        is NoRouteToHostException -> "网络不可达，请检查网络连接"
        is MalformedURLException -> "服务器地址格式错误"
        is SSLException -> "HTTPS 安全连接失败"
        is java.io.IOException -> "网络错误：${e.message ?: "请稍后重试"}"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "未知错误"
    }
}
