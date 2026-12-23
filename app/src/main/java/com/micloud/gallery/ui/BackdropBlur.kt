package com.micloud.gallery.ui

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.delay

/**
 * Android 12 以下没有 RenderEffect，改用 GraphicsLayer 截图 + 降采样盒式模糊做毛玻璃。
 * 截图与模糊在主线程协程里按固定间隔执行，滚动时约 10fps，静止时约 4fps。
 */
@Composable
fun LowApiBackdropUpdater(backdrop: BackdropState, scrolling: Boolean) {
    if (Build.VERSION.SDK_INT >= 31) return
    LaunchedEffect(backdrop, scrolling) {
        if (scrolling) {
            while (true) {
                backdrop.captureSnapshot()
                delay(100)
            }
        } else {
            while (true) {
                delay(240)
                backdrop.captureSnapshot()
            }
        }
    }
}

internal suspend fun BackdropState.captureSnapshot() {
    if (Build.VERSION.SDK_INT >= 31) return
    val contentSize = sizePx.value
    if (contentSize.width <= 0 || contentSize.height <= 0) return
    val full = runCatching { layer.toImageBitmap() }.getOrNull() ?: return
    if (full.width <= 0 || full.height <= 0) return
    val raw = runCatching { full.asAndroidBitmap() }.getOrNull() ?: return
    val src = if (raw.config == Bitmap.Config.HARDWARE) {
        runCatching { raw.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return
    } else {
        raw
    }
    val sw = (src.width / 8).coerceAtLeast(1)
    val sh = (src.height / 8).coerceAtLeast(1)
    val small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(small)
    canvas.drawBitmap(
        src,
        null,
        android.graphics.Rect(0, 0, sw, sh),
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
    )
    boxBlur(small, radius = 4, passes = 3)
    blurredBitmap.value = small.asImageBitmap()
}

private fun boxBlur(bitmap: Bitmap, radius: Int, passes: Int) {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0 || radius <= 0) return
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    val tmp = IntArray(w * h)
    repeat(passes) {
        blurHorizontal(pixels, tmp, w, h, radius)
        blurVertical(tmp, pixels, w, h, radius)
    }
    bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
}

private fun blurHorizontal(input: IntArray, output: IntArray, w: Int, h: Int, radius: Int) {
    val window = 2 * radius + 1
    for (y in 0 until h) {
        val base = y * w
        var a = 0
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val c = input[base + i.coerceIn(0, w - 1)]
            a += (c ushr 24) and 0xFF
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
        }
        for (x in 0 until w) {
            output[base + x] = ((a / window) shl 24) or
                ((r / window) shl 16) or
                ((g / window) shl 8) or
                (b / window)
            val co = input[base + (x - radius).coerceIn(0, w - 1)]
            val ci = input[base + (x + radius + 1).coerceIn(0, w - 1)]
            a += ((ci ushr 24) and 0xFF) - ((co ushr 24) and 0xFF)
            r += ((ci shr 16) and 0xFF) - ((co shr 16) and 0xFF)
            g += ((ci shr 8) and 0xFF) - ((co shr 8) and 0xFF)
            b += (ci and 0xFF) - (co and 0xFF)
        }
    }
}

private fun blurVertical(input: IntArray, output: IntArray, w: Int, h: Int, radius: Int) {
    val window = 2 * radius + 1
    for (x in 0 until w) {
        var a = 0
        var r = 0
        var g = 0
        var b = 0
        for (i in -radius..radius) {
            val c = input[i.coerceIn(0, h - 1) * w + x]
            a += (c ushr 24) and 0xFF
            r += (c shr 16) and 0xFF
            g += (c shr 8) and 0xFF
            b += c and 0xFF
        }
        for (y in 0 until h) {
            output[y * w + x] = ((a / window) shl 24) or
                ((r / window) shl 16) or
                ((g / window) shl 8) or
                (b / window)
            val co = input[(y - radius).coerceIn(0, h - 1) * w + x]
            val ci = input[(y + radius + 1).coerceIn(0, h - 1) * w + x]
            a += ((ci ushr 24) and 0xFF) - ((co ushr 24) and 0xFF)
            r += ((ci shr 16) and 0xFF) - ((co shr 16) and 0xFF)
            g += ((ci shr 8) and 0xFF) - ((co shr 8) and 0xFF)
            b += (ci and 0xFF) - (co and 0xFF)
        }
    }
}
