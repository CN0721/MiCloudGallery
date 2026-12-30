package com.micloud.gallery.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AppLogger {
    private const val MAX_LINES = 1500
    private const val MAX_FILE_BYTES = 400 * 1024
    private const val LOG_NAME = "app.log"

    private val lock = Any()
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private var appContext: Context? = null
    private val memory = ArrayDeque<String>()

    private val sensitiveKeys = setOf(
        "servicetoken", "passtoken", "password", "pwd", "token", "sig", "sign",
        "data", "query", "userid", "_cachekey", "ckey", "cookie", "session", "service_token",
    )

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun logFile(): File? {
        val ctx = appContext ?: return null
        val dir = File(ctx.filesDir, "logs").apply { mkdirs() }
        return File(dir, LOG_NAME)
    }

    fun redactUrl(url: String): String {
        val q = url.indexOf('?')
        if (q < 0) return url.take(600)
        val base = url.substring(0, q)
        val query = url.substring(q + 1).substringBefore('#')
        val parts = query.split('&').map { part ->
            val eq = part.indexOf('=')
            if (eq < 0) part
            else {
                val key = part.substring(0, eq)
                val lower = key.lowercase()
                if (lower in sensitiveKeys || sensitiveKeys.any { lower.contains(it) }) "$key=***" else part
            }
        }
        return (base + "?" + parts.joinToString("&")).take(600)
    }

    fun log(tag: String, message: String) {
        val line = "${fmt.format(Date())} [$tag] ${message.take(500)}"
        synchronized(lock) {
            memory.addLast(line)
            while (memory.size > MAX_LINES) memory.removeFirst()
            val file = logFile() ?: return
            runCatching {
                file.appendText(line + "\n")
                if (file.length() > MAX_FILE_BYTES) {
                    val lines = file.readLines()
                    val keep = lines.takeLast(800)
                    file.writeText(keep.joinToString("\n") + "\n")
                }
            }
        }
    }

    fun inject(text: String) {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(500)
        if (clean.isBlank()) return
        log("INJECT", clean)
    }

    fun snapshot(): String = synchronized(lock) {
        val file = logFile()
        val text = if (file != null && file.isFile) {
            runCatching { file.readText() }.getOrNull()
        } else null
        when {
            !text.isNullOrBlank() -> text.trimEnd()
            memory.isNotEmpty() -> memory.joinToString("\n")
            else -> ""
        }
    }

    fun clear() = synchronized(lock) {
        memory.clear()
        runCatching { logFile()?.delete() }
    }
}
