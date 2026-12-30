package com.micloud.gallery.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.micloud.gallery.R
import kotlin.math.roundToInt

@Composable
fun ViewerMoreMenuOverlay(
    expanded: Boolean,
    active: Boolean,
    anchor: Rect?,
    backdrop: BackdropState,
    redraw: State<Int>,
    pdfEnabled: Boolean,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
    onAddToAlbum: () -> Unit,
    onRename: () -> Unit,
    onCast: () -> Unit,
    onPdf: () -> Unit,
) {
    val density = LocalDensity.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(expanded) {
        if (expanded) {
            progress.snapTo(0f)
            progress.animateTo(0.42f, tween(130, easing = FastOutSlowInEasing))
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.56f, stiffness = 205f, visibilityThreshold = 0.002f),
            )
        } else {
            if (progress.value > 0f) {
                progress.animateTo(0f, tween(190, easing = FastOutSlowInEasing))
            }
            onClosed()
        }
    }

    var motionBlur by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(active) {
        if (!active) {
            motionBlur = 0f
            return@LaunchedEffect
        }
        var prev = progress.value
        var prevNs = System.nanoTime()
        while (true) {
            androidx.compose.runtime.withFrameNanos { }
            val now = System.nanoTime()
            val dt = ((now - prevNs).coerceAtLeast(1_000_000L)) / 1_000_000_000f
            val cur = progress.value
            val vel = kotlin.math.abs(cur - prev) / dt
            motionBlur = (vel / 12f).coerceIn(0f, 1f)
            prev = cur
            prevNs = now
        }
    }

    if (!expanded && !active) return
    val p = progress.value
    fun dp(v: Float): Float = with(density) { v.dp.toPx() }
    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val anchorRect = anchor ?: run {
        val size = dp(44f)
        val left = screenWidthPx - dp(14f) - size
        val top = dp(70f)
        Rect(left, top, left + size, top + size)
    }
    val pressedCenter = Offset(anchorRect.center.x - dp(3f), anchorRect.center.y + dp(3f))
    val pressedSize = anchorRect.width * 0.9f
    val pressedRect = Rect(
        pressedCenter.x - pressedSize / 2f,
        pressedCenter.y - pressedSize / 2f,
        pressedCenter.x + pressedSize / 2f,
        pressedCenter.y + pressedSize / 2f,
    )
    val menuWidthPx = dp(208f)
    val rowHeightPx = dp(45f)
    val menuHeightPx = rowHeightPx * 4 + dp(12f)
    val expandedRect = Rect(
        anchorRect.right - menuWidthPx,
        anchorRect.bottom + dp(8f),
        anchorRect.right,
        anchorRect.bottom + dp(8f) + menuHeightPx,
    )
    fun lerpRect(a: Rect, b: Rect, f: Float): Rect = Rect(
        lerp(a.left, b.left, f),
        lerp(a.top, b.top, f),
        lerp(a.right, b.right, f),
        lerp(a.bottom, b.bottom, f),
    )
    val rect = if (p <= 0.5f) lerpRect(anchorRect, pressedRect, p / 0.5f)
    else lerpRect(pressedRect, expandedRect, (p - 0.5f) / 0.5f)
    val rawRadius = if (p <= 0.5f) rect.width / 2f else lerp(pressedSize / 2f, dp(20f), (p - 0.5f) / 0.5f)
    val radiusPx = rawRadius.coerceIn(0f, minOf(rect.width, rect.height) / 2f)
    val contentAlpha = ((p - 0.48f) / 0.36f).coerceIn(0f, 1f)
    val iconAlpha = (1f - ((p - 0.50f) / 0.18f)).coerceIn(0f, 1f)
    val scrimAlpha = p.coerceIn(0f, 1f) * 0.08f

    Box(Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        Box(
            modifier = Modifier
                .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                .size(
                    width = with(density) { rect.width.toDp() },
                    height = with(density) { rect.height.toDp() },
                )
                .blur((motionBlur * 2.2f).dp)
                .graphicsLayer {
                    val t = ((p - 0.5f) / 0.5f).coerceIn(0f, 1f)
                    val inv = 1f - t
                    if (p <= 0.5f) {
                        rotationX = 0f
                        rotationY = 0f
                    } else {
                        rotationX = 32f * inv
                        rotationY = -18f * inv
                        cameraDistance = 12f * density.density
                    }
                    transformOrigin = TransformOrigin(0.5f, 0.1f)
                },
        ) {
            val panelShape = RoundedCornerShape(with(density) { radiusPx.toDp() })
            GlassSurface(
                backdrop = backdrop,
                modifier = Modifier.fillMaxSize(),
                shape = panelShape,
                blurRadius = 16.dp,
                maskBrush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.88f), Color.White.copy(alpha = 0.68f))
                ),
                borderBrush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0.72f))
                ),
                shadowElevation = 6.dp,
                redraw = redraw,
            )
            Box(Modifier.fillMaxSize()) {
                if (iconAlpha > 0f) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lucide_ellipsis),
                            contentDescription = null,
                            tint = Ink,
                            modifier = Modifier.size(20.dp).graphicsLayer { alpha = iconAlpha },
                        )
                    }
                }
                if (contentAlpha > 0f) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 6.dp)
                            .graphicsLayer { alpha = contentAlpha },
                    ) {
                        MoreMenuRow(R.drawable.ic_lucide_plus, "添加到") { onAddToAlbum() }
                        MoreMenuRow(R.drawable.ic_lucide_pencil, "重命名") { onRename() }
                        MoreMenuRow(R.drawable.ic_lucide_cast, "投屏") { onCast() }
                        MoreMenuRow(
                            icon = R.drawable.ic_lucide_file_text,
                            label = "生成 PDF",
                            enabled = pdfEnabled,
                            onClick = onPdf,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreMenuRow(
    icon: Int,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val tint = if (enabled) Ink else InkTertiary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(45.dp)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(label, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = tint)
    }
}
