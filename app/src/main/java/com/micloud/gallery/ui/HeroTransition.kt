package com.micloud.gallery.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

data class HeroCell(
    val bitmap: ImageBitmap?,
    val rect: Rect,
)

data class HeroMotion(
    val key: Long,
    val bitmap: ImageBitmap,
    val anchor: Rect,
    val entering: Boolean,
)

object HeroTransition {
    val cells = mutableStateMapOf<String, HeroCell>()
    var motion by mutableStateOf<HeroMotion?>(null)
    private var seq = 0L

    fun rememberCell(id: String, bitmap: ImageBitmap?, rect: Rect) {
        if (rect.width <= 0f || rect.height <= 0f) return
        val prev = cells[id]
        if (prev == null || prev.bitmap !== bitmap || prev.rect != rect) {
            cells[id] = HeroCell(bitmap, rect)
        }
    }

    fun startEnter(id: String, bitmap: ImageBitmap?, from: Rect) {
        if (bitmap == null || from.width <= 0f || from.height <= 0f) return
        motion = HeroMotion(++seq, bitmap, from, entering = true)
    }

    fun startExit(id: String, bitmapOverride: ImageBitmap? = null) {
        val cell = cells[id] ?: return
        val bitmap = bitmapOverride ?: cell.bitmap ?: return
        motion = HeroMotion(++seq, bitmap, cell.rect, entering = false)
    }

    fun clearMotion() {
        motion = null
    }
}

@Composable
fun HeroZoomOverlay() {
    val current = HeroTransition.motion ?: return
    var container by remember { mutableStateOf(IntSize.Zero) }
    val progress = remember(current.key) { Animatable(0f) }
    val density = LocalDensity.current
    LaunchedEffect(current.key) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(340, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
        )
        withFrameNanos { }
        withFrameNanos { }
        if (HeroTransition.motion?.key == current.key) HeroTransition.clearMotion()
    }
    Box(Modifier.fillMaxSize().onSizeChanged { container = it }) {
        if (container.width > 0 && container.height > 0) {
            val p = progress.value
            val w = container.width.toFloat()
            val h = container.height.toFloat()
            val bw = current.bitmap.width.toFloat().coerceAtLeast(1f)
            val bh = current.bitmap.height.toFloat().coerceAtLeast(1f)
            val fit = minOf(w / bw, h / bh)
            val tw = bw * fit
            val th = bh * fit
            val fitRect = Rect((w - tw) / 2f, (h - th) / 2f, (w + tw) / 2f, (h + th) / 2f)
            val from = if (current.entering) current.anchor else fitRect
            val to = if (current.entering) fitRect else current.anchor
            val left = from.left + (to.left - from.left) * p
            val top = from.top + (to.top - from.top) * p
            val right = from.right + (to.right - from.right) * p
            val bottom = from.bottom + (to.bottom - from.bottom) * p
            val cw = (right - left).coerceAtLeast(1f)
            val ch = (bottom - top).coerceAtLeast(1f)
            val radius = (1f - p) * 10f
            Box(
                modifier = Modifier
                    .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                    .size(
                        with(density) { cw.toDp() },
                        with(density) { ch.toDp() },
                    )
                    .shadow(((1f - p) * 18f).dp, RoundedCornerShape(radius.dp), clip = false)
                    .clip(RoundedCornerShape(radius.dp))
                    .background(Color(0xFF1A1C22))
            ) {
                Image(
                    bitmap = current.bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
