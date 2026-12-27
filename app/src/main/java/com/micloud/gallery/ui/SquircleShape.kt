package com.micloud.gallery.ui

import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min

/** 超椭圆（连续曲率）圆角矩形：圆角过渡比圆弧更柔和，用于卡片与嵌套元素。 */
class SquircleShape(private val cornerRadius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { cornerRadius.toPx() }.coerceIn(0f, min(size.width, size.height) / 2f)
        if (r <= 0f) return Outline.Rectangle(size.toRect())
        val w = size.width
        val h = size.height
        val c = r * 0.42f
        val path = Path().apply {
            moveTo(r, 0f)
            lineTo(w - r, 0f)
            cubicTo(w - c, 0f, w, c, w, r)
            lineTo(w, h - r)
            cubicTo(w, h - c, w - c, h, w - r, h)
            lineTo(r, h)
            cubicTo(c, h, 0f, h - c, 0f, h - r)
            lineTo(0f, r)
            cubicTo(0f, c, c, 0f, r, 0f)
            close()
        }
        return Outline.Generic(path)
    }

    private fun Size.toRect() = androidx.compose.ui.geometry.Rect(0f, 0f, width, height)
}

fun squircle(radius: Dp): Shape = SquircleShape(radius)

/** 嵌套圆角：外圆角 R、内边距 d 时，内层圆角 r = R - d，避免视觉上外大内小失衡。 */
fun nestedRadius(outer: Dp, padding: Dp): Dp = (outer - padding).coerceAtLeast(0.dp)
