package com.micloud.gallery.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader

object DemoArt {
    fun render(url: String, reqWidth: Int): Bitmap? {
        val index = url.substringAfterLast('/').substringBefore('?').toIntOrNull() ?: 1
        val w = reqWidth.coerceIn(160, 1080)
        val h = w
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val palettes = arrayOf(
            intArrayOf(0xFFFFB36B.toInt(), 0xFFFF7E8A.toInt(), 0xFF6B5BD2.toInt()),
            intArrayOf(0xFF8FD3FF.toInt(), 0xFF3D8FE6.toInt(), 0xFF1767C9.toInt()),
            intArrayOf(0xFFCDE7FF.toInt(), 0xFF9CC4F0.toInt(), 0xFF5B8ED6.toInt()),
            intArrayOf(0xFF1A2550.toInt(), 0xFF2C3E78.toInt(), 0xFF4B6AB8.toInt()),
            intArrayOf(0xFFA7E3B8.toInt(), 0xFF4FB57F.toInt(), 0xFF1E6B48.toInt()),
            intArrayOf(0xFFFFD0E2.toInt(), 0xFFE68AC0.toInt(), 0xFF9B55C7.toInt()),
            intArrayOf(0xFFFFD79A.toInt(), 0xFFF0A35E.toInt(), 0xFFB96A38.toInt()),
            intArrayOf(0xFF7F9CFF.toInt(), 0xFF5A6BE0.toInt(), 0xFF2B1F7A.toInt()),
            intArrayOf(0xFF8CE0E8.toInt(), 0xFF4CB1C8.toInt(), 0xFF155B78.toInt()),
            intArrayOf(0xFFFFE0A8.toInt(), 0xFFFFB36B.toInt(), 0xFFD95B43.toInt()),
            intArrayOf(0xFFB7F0D8.toInt(), 0xFF4EC2A8.toInt(), 0xFF1B7A70.toInt()),
            intArrayOf(0xFFC8B6FF.toInt(), 0xFF8F6FE8.toInt(), 0xFF432D9C.toInt()),
        )
        val pal = palettes[(index - 1).mod(palettes.size)]
        val bg = Paint().apply {
            shader = LinearGradient(0f, 0f, w * 0.6f, h.toFloat(), pal[0], pal[2], Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val mid = Paint().apply { color = pal[1]; alpha = 90 }
        c.drawCircle(w * 0.5f, h * 0.52f, w * 0.42f, mid)
        val sun = Paint().apply { color = 0xFFFFF4C8.toInt(); alpha = 235 }
        c.drawCircle(w * 0.72f, h * 0.26f, w * 0.095f, sun)
        val far = Paint().apply { color = darken(pal[2], 0.72f); alpha = 215 }
        val p1 = Path().apply {
            moveTo(0f, h * 0.78f)
            lineTo(w * 0.22f, h * 0.5f)
            lineTo(w * 0.4f, h * 0.68f)
            lineTo(w * 0.58f, h * 0.46f)
            lineTo(w * 0.82f, h * 0.73f)
            lineTo(w.toFloat(), h * 0.6f)
            lineTo(w.toFloat(), h.toFloat())
            lineTo(0f, h.toFloat())
            close()
        }
        c.drawPath(p1, far)
        val near = Paint().apply { color = darken(pal[2], 0.52f); alpha = 235 }
        val p2 = Path().apply {
            moveTo(0f, h * 0.9f)
            lineTo(w * 0.3f, h * 0.7f)
            lineTo(w * 0.52f, h * 0.86f)
            lineTo(w * 0.78f, h * 0.7f)
            lineTo(w.toFloat(), h * 0.84f)
            lineTo(w.toFloat(), h.toFloat())
            lineTo(0f, h.toFloat())
            close()
        }
        c.drawPath(p2, near)
        return bmp
    }

    private fun darken(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt().coerceIn(0, 255),
        (Color.green(color) * factor).toInt().coerceIn(0, 255),
        (Color.blue(color) * factor).toInt().coerceIn(0, 255),
    )
}
