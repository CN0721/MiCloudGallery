package com.micloud.gallery.data

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String,
    val sourceName: String,
    val latencyMs: Long,
)

data class ReleaseManifest(
    val versionCode: Long,
    val versionName: String,
    val notes: String,
    val sizeBytes: Long,
    val sha256: String,
    val githubApk: String,
    val siteApk: String,
)

object Updater {
    const val GITHUB_LATEST = "https://raw.githubusercontent.com/CN0721/MiCloudGallery/main/update/latest.json"
    const val SITE_LATEST = "https://micloud.727286.xyz/update/latest.json"
    const val GITHUB_BETA = "https://raw.githubusercontent.com/CN0721/MiCloudGallery/main/update/beta.json"
    const val SITE_BETA = "https://micloud.727286.xyz/update/beta.json"
    const val SITE_HOME = "https://micloud.727286.xyz/"
    const val GITHUB_REPO = "https://github.com/CN0721/MiCloudGallery"

    private data class FetchResult(
        val source: String,
        val body: String,
        val latencyMs: Long,
        val fromGithub: Boolean,
    )

    private fun fetchText(url: String): String {
        val startNs = System.nanoTime()
        val safeUrl = AppLogger.redactUrl(url)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 4000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "MiCloudGallery-Updater")
        }
        try {
            val code = conn.responseCode
            val text = if (code in 200..299) conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else ""
            val ms = (System.nanoTime() - startNs) / 1_000_000
            AppLogger.log("HTTP", "GET $safeUrl -> $code ${ms}ms ${text.length}B")
            if (code !in 200..299) throw RuntimeException("HTTP $code")
            return text
        } catch (t: Throwable) {
            if (t !is RuntimeException || !t.message.orEmpty().startsWith("HTTP ")) {
                AppLogger.log("HTTP", "GET $safeUrl -> ERROR ${t.javaClass.simpleName}: ${t.message.orEmpty()}")
            }
            throw t
        } finally {
            conn.disconnect()
        }
    }

    private fun parseManifest(body: String): ReleaseManifest {
        val obj = JSONObject(body)
        return ReleaseManifest(
            versionCode = obj.optLong("versionCode"),
            versionName = obj.optString("versionName"),
            notes = obj.optString("notes"),
            sizeBytes = obj.optLong("size"),
            sha256 = obj.optString("sha256"),
            githubApk = obj.optString("githubApk"),
            siteApk = obj.optString("siteApk"),
        )
    }

    /**
     * 并行请求 GitHub 与官网两个更新源，按耗时选择更快的可用源；
     * 最快源解析失败时自动回退另一个源。
     */
    fun check(channel: String = "stable"): UpdateInfo {
        val pool = Executors.newFixedThreadPool(2)
        try {
            val githubUrl = if (channel == "beta") GITHUB_BETA else GITHUB_LATEST
            val siteUrl = if (channel == "beta") SITE_BETA else SITE_LATEST
            val jobs = listOf(
                pool.submit<FetchResult?> {
                    runCatching {
                        val start = System.nanoTime()
                        val body = fetchText(githubUrl)
                        FetchResult("GitHub", body, (System.nanoTime() - start) / 1_000_000, true)
                    }.getOrNull()
                },
                pool.submit<FetchResult?> {
                    runCatching {
                        val start = System.nanoTime()
                        val body = fetchText(siteUrl)
                        FetchResult("官网", body, (System.nanoTime() - start) / 1_000_000, false)
                    }.getOrNull()
                },
            )
            val results = jobs.mapNotNull { runCatching { it.get(6, TimeUnit.SECONDS) }.getOrNull() }
            if (results.isEmpty()) {
                if (channel == "beta") return check("stable")
                throw RuntimeException("无法连接 GitHub 或官网更新源")
            }
            var lastError: Throwable? = null
            for (result in results.sortedBy { it.latencyMs }) {
                try {
                    val manifest = parseManifest(result.body)
                    val apk = if (result.fromGithub) {
                        manifest.githubApk.ifBlank { manifest.siteApk }
                    } else {
                        manifest.siteApk.ifBlank { manifest.githubApk }
                    }
                    if (manifest.versionCode <= 0 || apk.isBlank()) throw RuntimeException("更新信息不完整")
                    return UpdateInfo(
                        versionCode = manifest.versionCode,
                        versionName = manifest.versionName,
                        notes = manifest.notes,
                        apkUrl = apk,
                        sizeBytes = manifest.sizeBytes,
                        sha256 = manifest.sha256,
                        sourceName = result.source,
                        latencyMs = result.latencyMs,
                    )
                } catch (t: Throwable) {
                    lastError = t
                }
            }
            throw lastError ?: RuntimeException("更新源不可用")
        } finally {
            pool.shutdownNow()
        }
    }

    fun download(url: String, target: File, onProgress: (Float) -> Unit) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 15000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "MiCloudGallery-Updater")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw RuntimeException("HTTP $code")
            val total = conn.contentLengthLong
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".part")
            val digest = MessageDigest.getInstance("SHA-256")
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = ((done * 100) / total).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) throw RuntimeException("保存安装包失败")
            onProgress(1f)
        } finally {
            conn.disconnect()
        }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
