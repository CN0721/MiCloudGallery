package com.micloud.gallery.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.micloud.gallery.data.Http
import com.micloud.gallery.data.HttpOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

object RemoteImage {
    private const val UA =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36"

    private val maxBytes = (Runtime.getRuntime().maxMemory() / 8)
        .coerceIn(16L * 1024 * 1024, 48L * 1024 * 1024)
        .toInt()

    private val cache = object : LruCache<String, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private val writes = AtomicInteger(0)

    fun cached(url: String): ImageBitmap? = cache.get(url)

    suspend fun load(context: Context, url: String, reqWidth: Int): ImageBitmap? =
        withContext(Dispatchers.IO) {
            cache.get(url)?.let { return@withContext it }
            val bytes = readBytes(context.applicationContext, url) ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > reqWidth * 2) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = runCatching {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }.getOrNull() ?: return@withContext null
            val image = bmp.asImageBitmap()
            cache.put(url, image)
            image
        }

    private fun readBytes(context: Context, url: String): ByteArray? {
        val dir = File(context.cacheDir, "image_cache").apply { mkdirs() }
        val file = File(dir, hash(url))
        if (file.isFile && file.length() > 0) {
            runCatching { file.readBytes() }.getOrNull()?.let { return it }
        }
        return try {
            val resp = Http.execute(
                url,
                HttpOptions(
                    headers = mapOf("User-Agent" to UA),
                    connectTimeoutMs = 15_000,
                    readTimeoutMs = 30_000,
                ),
            )
            if (resp.code != 200) return null
            val bytes = resp.body
            runCatching {
                file.writeBytes(bytes)
                if (writes.incrementAndGet() % 50 == 0) trim(dir)
            }
            bytes
        } catch (e: Exception) {
            null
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
fun rememberRemoteImage(url: String?, reqWidth: Int = 320): ImageBitmap? {
    val context = LocalContext.current
    val state = produceState<ImageBitmap?>(
        initialValue = url?.let { RemoteImage.cached(it) },
        url,
        reqWidth,
    ) {
        value = url?.let { RemoteImage.load(context, it, reqWidth) }
    }
    return state.value
}
