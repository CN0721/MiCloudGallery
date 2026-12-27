package com.micloud.gallery.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.micloud.gallery.data.Http
import com.micloud.gallery.data.HttpOptions
import com.micloud.gallery.data.UiPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

object RemoteImage {
    private const val UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36"

    private val volatileParams = setOf("ts", "sig", "_cachekey", "r", "type")

    private val maxBytes = (Runtime.getRuntime().maxMemory() / 8)
        .coerceIn(16L * 1024 * 1024, 48L * 1024 * 1024)
        .toInt()

    private val cache = object : LruCache<String, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private val writes = AtomicInteger(0)

    var generation by mutableIntStateOf(0)
        private set

    fun notifySettingChanged() {
        generation++
    }

    private fun stableUrl(url: String): String {
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) return url
        val q = url.indexOf('?')
        if (q < 0) return url
        val base = url.substring(0, q)
        val params = url.substring(q + 1)
            .split('&')
            .filter { it.isNotEmpty() && it.substringBefore('=').lowercase() !in volatileParams }
        return if (params.isEmpty()) base else base + "?" + params.joinToString("&")
    }

    private fun memKey(url: String): String = stableUrl(url)

    private fun thumbDir(context: Context): File =
        File(context.applicationContext.filesDir, "thumbs").apply { mkdirs() }

    private fun thumbFile(context: Context, url: String, reqWidth: Int, cacheKey: String?): File {
        val key = cacheKey?.takeIf { it.isNotBlank() }?.let { "k:$it" } ?: stableUrl(url)
        return File(thumbDir(context), hash("${key}_$reqWidth"))
    }

    fun cached(url: String): ImageBitmap? = cache.get(memKey(url))

    fun thumbBytes(context: Context): Long =
        thumbDir(context).listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L

    fun clearThumbs(context: Context): Long {
        val dir = thumbDir(context)
        var total = 0L
        dir.listFiles()?.forEach { f ->
            if (f.isFile) {
                total += f.length()
                f.delete()
            }
        }
        cache.evictAll()
        return total
    }

    fun hasLocalThumb(context: Context, url: String, reqWidth: Int, cacheKey: String? = null): Boolean {
        val file = thumbFile(context, url, reqWidth, cacheKey)
        return file.isFile && file.length() > 0L
    }

    suspend fun loadLocal(context: Context, url: String, reqWidth: Int, cacheKey: String? = null): ImageBitmap? =
        withContext(Dispatchers.IO) {
            cache.get(memKey(url))?.let { return@withContext it }
            if (url.startsWith("demo://")) {
                val bmp = DemoArt.render(url, reqWidth) ?: return@withContext null
                val image = bmp.asImageBitmap()
                cache.put(memKey(url), image)
                return@withContext image
            }
            val prefs = UiPrefs(context)
            if (!prefs.cacheThumbnails()) return@withContext null
            val file = thumbFile(context, url, reqWidth, cacheKey)
            if (!file.isFile || file.length() <= 0) return@withContext null
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@withContext null
            decode(bytes, reqWidth)?.also { cache.put(memKey(url), it) }
        }

    suspend fun loadRemote(context: Context, url: String, reqWidth: Int, cacheKey: String? = null): ImageBitmap? =
        withContext(Dispatchers.IO) {
            if (url.startsWith("demo://")) return@withContext null
            val prefs = UiPrefs(context)
            val file = thumbFile(context, url, reqWidth, cacheKey)
            if (prefs.cacheThumbnails() && file.isFile && file.length() > 0L) {
                val bytes = runCatching { file.readBytes() }.getOrNull()
                val existing = bytes?.let { decode(it, reqWidth) }
                if (existing != null) {
                    cache.put(memKey(url), existing)
                    return@withContext existing
                }
                runCatching { file.delete() }
            }
            val bytes = readBytes(context.applicationContext, url) ?: return@withContext null
            val image = decode(bytes, reqWidth) ?: return@withContext null
            cache.put(memKey(url), image)
            if (prefs.cacheThumbnails() && (!file.isFile || file.length() <= 0L)) {
                runCatching {
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeBytes(bytes)
                    if (file.exists()) file.delete()
                    tmp.renameTo(file)
                }
            }
            image
        }

    suspend fun load(context: Context, url: String, reqWidth: Int, cacheKey: String? = null): ImageBitmap? {
        val local = loadLocal(context, url, reqWidth, cacheKey)
        val remote = loadRemote(context, url, reqWidth, cacheKey)
        return remote ?: local
    }

    private fun decode(bytes: ByteArray, reqWidth: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > reqWidth * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull() ?: return null
        return bmp.asImageBitmap()
    }

    private fun readBytes(context: Context, url: String): ByteArray? {
        val dir = File(context.cacheDir, "image_cache").apply { mkdirs() }
        val file = File(dir, hash(memKey(url)))
        return try {
            val resp = Http.execute(
                url,
                HttpOptions(
                    headers = mapOf("User-Agent" to UA),
                    connectTimeoutMs = 15_000,
                    readTimeoutMs = 30_000,
                ),
            )
            if (resp.code != 200) throw RuntimeException("HTTP ${resp.code}")
            val bytes = resp.body
            runCatching {
                file.writeBytes(bytes)
                if (writes.incrementAndGet() % 50 == 0) trim(dir)
            }
            bytes
        } catch (e: Exception) {
            if (file.isFile && file.length() > 0) runCatching { file.readBytes() }.getOrNull() else null
        }
    }

    private fun trim(dir: File) {
        val files = dir.listFiles() ?: return
        if (files.size <= 1200) return
        val sorted = files.sortedBy { it.lastModified() }
        sorted.take(files.size - 800).forEach { runCatching { it.delete() } }
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest(s.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

@Composable
fun rememberRemoteImage(url: String?, reqWidth: Int = 320, cacheKey: String? = null): ImageBitmap? {
    val context = LocalContext.current
    val gen = RemoteImage.generation
    val state = produceState<ImageBitmap?>(
        initialValue = url?.let { RemoteImage.cached(it) },
        url,
        reqWidth,
        cacheKey,
        gen,
    ) {
        if (url == null) {
            value = null
            return@produceState
        }
        val local = RemoteImage.loadLocal(context, url, reqWidth, cacheKey)
        if (local != null) value = local
        val needsRemote = local == null ||
            (UiPrefs(context).cacheThumbnails() && !RemoteImage.hasLocalThumb(context, url, reqWidth, cacheKey))
        if (!needsRemote) return@produceState
        val fresh = RemoteImage.loadRemote(context, url, reqWidth, cacheKey)
        if (fresh != null) value = fresh
    }
    return state.value
}
