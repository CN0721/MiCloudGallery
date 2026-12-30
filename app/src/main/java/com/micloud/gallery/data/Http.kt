package com.micloud.gallery.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

internal class HttpResponse(
    val code: Int,
    private val headers: Map<String, List<String>>,
    val body: ByteArray,
) {
    fun text(): String = body.toString(Charsets.UTF_8)

    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    fun headerValues(name: String): List<String> =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value ?: emptyList()
}

internal data class HttpOptions(
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val form: String? = null,
    val rawBody: ByteArray? = null,
    val followRedirects: Boolean = true,
    val connectTimeoutMs: Int = 15_000,
    val readTimeoutMs: Int = 25_000,
)

internal object Http {
    fun open(url: String, options: HttpOptions): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = options.connectTimeoutMs
        conn.readTimeout = options.readTimeoutMs
        conn.instanceFollowRedirects = options.followRedirects
        conn.useCaches = false
        options.headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        if (options.method == "POST") {
            conn.requestMethod = "POST"
            conn.doOutput = true
            val raw = options.rawBody
            if (raw != null) {
                if (conn.getRequestProperty("Content-Type") == null) {
                    conn.setRequestProperty("Content-Type", "application/octet-stream")
                }
                conn.setFixedLengthStreamingMode(raw.size)
                conn.outputStream.use { it.write(raw) }
            } else {
                if (conn.getRequestProperty("Content-Type") == null) {
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                }
                conn.outputStream.use { it.write((options.form ?: "").toByteArray(Charsets.UTF_8)) }
            }
        } else {
            conn.requestMethod = "GET"
        }
        return conn
    }

    fun execute(url: String, options: HttpOptions): HttpResponse {
        val startNs = System.nanoTime()
        val safeUrl = AppLogger.redactUrl(url)
        val method = options.method
        var conn: HttpURLConnection? = null
        try {
            conn = open(url, options)
            val code = conn.responseCode
            val headers = HashMap<String, List<String>>()
            conn.headerFields.forEach { (k, v) ->
                if (k != null && v != null) headers[k] = v.toList()
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { readAll(it) } ?: ByteArray(0)
            val ms = (System.nanoTime() - startNs) / 1_000_000
            AppLogger.log("HTTP", "$method $safeUrl -> $code ${ms}ms ${body.size}B")
            return HttpResponse(code, headers, body)
        } catch (t: Throwable) {
            val ms = (System.nanoTime() - startNs) / 1_000_000
            AppLogger.log("HTTP", "$method $safeUrl -> ERROR ${t.javaClass.simpleName}: ${t.message.orEmpty()} ${ms}ms")
            throw t
        } finally {
            conn?.disconnect()
        }
    }

    fun readAll(stream: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
