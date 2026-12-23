package com.micloud.gallery.ui

import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

val Ink = Color(0xFF111114)
val InkSecondary = Color(0xFF8E8E93)
val InkTertiary = Color(0xFFB0B0B6)
val SurfaceGray = Color(0xFFF6F6F8)

/**
 * 背景层：内容绘制时录制到 GraphicsLayer，玻璃组件再从该层截取对应区域做模糊。
 */
class BackdropState internal constructor(
    internal val layer: GraphicsLayer,
    internal val origin: MutableState<Offset>,
    internal val sizePx: MutableState<IntSize>,
    internal val blurredBitmap: MutableState<ImageBitmap?>,
)

@Composable
fun rememberBackdropState(): BackdropState {
    val layer = rememberGraphicsLayer()
    val origin = remember { mutableStateOf(Offset.Zero) }
    val sizePx = remember { mutableStateOf(IntSize.Zero) }
    val blurred = remember { mutableStateOf<ImageBitmap?>(null) }
    return remember(layer) { BackdropState(layer, origin, sizePx, blurred) }
}

fun Modifier.backdropSource(state: BackdropState): Modifier = this
    .onGloballyPositioned {
        state.origin.value = it.positionInRoot()
        val size = it.size
        if (state.sizePx.value != size) state.sizePx.value = size
    }
    .drawWithContent {
        state.layer.record { this@drawWithContent.drawContent() }
        drawLayer(state.layer)
    }

private val GlassWhiteMask = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.86f), Color.White.copy(alpha = 0.64f))
)
private val GlassWhiteBorder = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
)

@Composable
fun GlassSurface(
    backdrop: BackdropState,
    modifier: Modifier = Modifier,
    shape: Shape,
    blurRadius: Dp = 20.dp,
    maskBrush: Brush = GlassWhiteMask,
    borderBrush: Brush? = GlassWhiteBorder,
    borderWidth: Dp = 1.dp,
    shadowElevation: Dp = 0.dp,
    redraw: State<Int>,
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val blurLayer = rememberGraphicsLayer()
    val boxPosition = remember { mutableStateOf(Offset.Zero) }

    var base = modifier
    if (shadowElevation > 0.dp) {
        base = base.shadow(
            elevation = shadowElevation,
            shape = shape,
            clip = false,
            ambientColor = Color(0x16000000),
            spotColor = Color(0x22000000),
        )
    }
    Box(
        modifier = base
            .drawBehind {
                if (redraw.value < 0) return@drawBehind
                val rel = boxPosition.value - backdrop.origin.value
                val supportsBlur = Build.VERSION.SDK_INT >= 31
                val radiusPx = blurRadius.toPx()
                val pad = radiusPx.coerceAtLeast(1f)
                if (supportsBlur) {
                    val recW = ceil(size.width + pad * 2f).toInt().coerceIn(1, 8192)
                    val recH = ceil(size.height + pad * 2f).toInt().coerceIn(1, 8192)
                    blurLayer.renderEffect = BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
                    blurLayer.record(IntSize(recW, recH)) {
                        translate(left = -(rel.x - pad), top = -(rel.y - pad)) {
                            drawLayer(backdrop.layer)
                        }
                    }
                }
                val snap = if (supportsBlur) null else backdrop.blurredBitmap.value
                val contentSize = backdrop.sizePx.value
                val outline = shape.createOutline(size, layoutDirection, this)
                val path = Path().apply { addOutline(outline) }
                clipPath(path) {
                    if (supportsBlur) {
                        translate(left = -pad, top = -pad) {
                            drawLayer(blurLayer)
                        }
                    } else if (snap != null && contentSize.width > 0 && contentSize.height > 0) {
                        val sc = snap.width.toFloat() / contentSize.width
                        if (sc.isFinite() && sc > 0f) {
                            val inv = 1f / sc
                            runCatching {
                                translate(left = -rel.x, top = -rel.y) {
                                    scale(inv, inv, Offset.Zero) {
                                        drawImage(snap)
                                    }
                                }
                            }
                        }
                    }
                    drawRect(brush = maskBrush)
                }
                if (borderBrush != null) {
                    val sw = borderWidth.toPx()
                    val innerW = (size.width - sw).coerceAtLeast(0f)
                    val innerH = (size.height - sw).coerceAtLeast(0f)
                    val borderOutline = shape.createOutline(Size(innerW, innerH), layoutDirection, this)
                    val borderPath = Path().apply { addOutline(borderOutline) }
                    translate(left = sw / 2f, top = sw / 2f) {
                        drawPath(
                            path = borderPath,
                            brush = borderBrush,
                            style = Stroke(width = sw),
                        )
                    }
                }
            }
            .clip(shape)
            .onGloballyPositioned { boxPosition.value = it.positionInRoot() }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = contentAlignment,
        content = content,
    )
}

@Composable
fun TopGlassFade(
    backdrop: BackdropState,
    modifier: Modifier = Modifier,
    blurRadius: Dp = 24.dp,
    redraw: State<Int>,
) {
    val blurLayer = rememberGraphicsLayer()
    val position = remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = modifier
            .onGloballyPositioned { position.value = it.positionInRoot() }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                if (redraw.value < 0) return@drawWithContent
                val rel = position.value - backdrop.origin.value
                val supportsBlur = Build.VERSION.SDK_INT >= 31
                val radiusPx = blurRadius.toPx()
                if (supportsBlur) {
                    // 与渐隐区域等大的图层，不做 pad 偏移，保证模糊与原位置逐像素对齐；边缘由 Clamp 处理
                    val recW = ceil(size.width).toInt().coerceIn(1, 8192)
                    val recH = ceil(size.height).toInt().coerceIn(1, 8192)
                    blurLayer.renderEffect = BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
                    blurLayer.record(IntSize(recW, recH)) {
                        translate(left = -rel.x, top = -rel.y) {
                            drawLayer(backdrop.layer)
                        }
                    }
                    clipRect(0f, 0f, size.width, size.height) {
                        drawLayer(blurLayer)
                    }
                } else {
                    val snap = backdrop.blurredBitmap.value
                    val contentSize = backdrop.sizePx.value
                    if (snap != null && contentSize.width > 0 && contentSize.height > 0) {
                        val sc = snap.width.toFloat() / contentSize.width
                        if (sc.isFinite() && sc > 0f) {
                            val inv = 1f / sc
                            clipRect(0f, 0f, size.width, size.height) {
                                runCatching {
                                    translate(left = -rel.x, top = -rel.y) {
                                        scale(inv, inv, Offset.Zero) {
                                            drawImage(snap)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // 自上而下渐隐：顶部保留模糊，越往下越透明
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color.Black,
                        0.6f to Color.Black.copy(alpha = 0.35f),
                        1f to Color.Black.copy(alpha = 0f),
                    ),
                    blendMode = BlendMode.DstIn,
                )
            }
    )
}

@Composable
fun GlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: BackdropState? = null,
    redraw: State<Int>? = null,
    size: Dp = 42.dp,
    content: @Composable () -> Unit,
) {
    val fallbackRedraw = remember { mutableStateOf(0) }
    if (backdrop != null) {
        GlassSurface(
            backdrop = backdrop,
            modifier = modifier.size(size),
            shape = CircleShape,
            blurRadius = 16.dp,
            maskBrush = GlassWhiteMask,
            borderBrush = GlassWhiteBorder,
            shadowElevation = 3.dp,
            redraw = redraw ?: fallbackRedraw,
            onClick = onClick,
        ) {
            content()
        }
    } else {
        Box(
            modifier = modifier
                .size(size)
                .shadow(
                    elevation = 6.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = Color(0x14000000),
                    spotColor = Color(0x1F000000),
                )
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f))
                .border(1.dp, Color(0xFFE9E9EE), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
fun GlassPill(
    backdrop: BackdropState?,
    redraw: State<Int>? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val fallbackRedraw = remember { mutableStateOf(0) }
    if (backdrop != null) {
        GlassSurface(
            backdrop = backdrop,
            modifier = modifier,
            shape = RoundedCornerShape(percent = 50),
            blurRadius = 16.dp,
            maskBrush = GlassWhiteMask,
            borderBrush = GlassWhiteBorder,
            shadowElevation = 4.dp,
            redraw = redraw ?: fallbackRedraw,
        ) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
                content()
            }
        }
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.White.copy(alpha = 0.88f))
                .border(1.dp, Color(0xFFEDEDF0), RoundedCornerShape(percent = 50))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
fun WhiteLoading(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(28.dp),
            strokeWidth = 2.5.dp,
            color = Ink,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text,
            fontSize = 13.sp,
            color = InkSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp,
        )
    }
}

@Composable
fun WhiteError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            message,
            fontSize = 14.sp,
            color = Color(0xFFE5484D),
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
            shape = RoundedCornerShape(percent = 50),
        ) {
            Text("重试", fontSize = 14.sp)
        }
    }
}

@Composable
fun WhiteEmpty(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 14.sp, color = InkSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (enabled) Ink else Color(0xFFC9C9CF))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun CollapsingHeader(
    backdrop: BackdropState,
    title: String,
    fraction: Float,
    topInset: Dp,
    redraw: State<Int>,
    showFilter: Boolean = true,
    onFilterBounds: (androidx.compose.ui.geometry.Rect) -> Unit = {},
    onFilter: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = fraction.coerceIn(0f, 1f)
    val titleSp = 32f + (19f - 32f) * t
    // 收起态：顶栏胶囊与右侧 42dp 圆按钮同高（42dp）且顶部对齐
    val boxTop = topInset + 50.dp + (8.dp - 50.dp) * t
    val boxHeight = 62.dp + (42.dp - 62.dp) * t
    val boxStart = 2.dp + 12.dp * t
    val capAlpha = ((t - 0.40f) / 0.60f).coerceIn(0f, 1f)

    Box(modifier = modifier.fillMaxWidth()) {
        // 顶部毛玻璃渐隐
        TopGlassFade(
            backdrop = backdrop,
            modifier = Modifier.fillMaxWidth().height(topInset + 88.dp),
            blurRadius = 26.dp,
            redraw = redraw,
        )

        // 大标题：上滑时缩小上移，并出现只包裹标题的玻璃胶囊
        Box(
            modifier = Modifier
                .padding(start = boxStart, top = boxTop)
                .height(boxHeight),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (capAlpha > 0f) {
                GlassSurface(
                    backdrop = backdrop,
                    modifier = Modifier.matchParentSize().graphicsLayer { alpha = capAlpha },
                    shape = RoundedCornerShape(percent = 50),
                    blurRadius = 16.dp,
                    maskBrush = GlassWhiteMask,
                    borderBrush = GlassWhiteBorder,
                    shadowElevation = 4.dp,
                    redraw = redraw,
                )
            }
            Crossfade(targetState = title, animationSpec = tween(200), label = "headerTitle") { label ->
                Text(
                    text = label,
                    style = TextStyle(
                        fontSize = titleSp.sp,
                        lineHeight = (titleSp * 1.2f).sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        // 右上角两个独立小圆圈按钮（Lucide 图标）
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = topInset + 8.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showFilter) {
                Box(Modifier.onGloballyPositioned { onFilterBounds(it.boundsInRoot()) }) {
                    GlassCircleButton(
                        onClick = onFilter,
                        backdrop = backdrop,
                        redraw = redraw,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tabler_adjustments),
                            contentDescription = "筛选",
                            tint = Color(0xFF1A1A1E),
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            } else {
                Spacer(Modifier.size(42.dp))
            }
            GlassCircleButton(
                onClick = onSettings,
                backdrop = backdrop,
                redraw = redraw,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_settings),
                    contentDescription = "设置",
                    tint = Color(0xFF1A1A1E),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun FloatingNav(
    backdrop: BackdropState,
    selected: Int,
    onSelect: (Int) -> Unit,
    redraw: State<Int>,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val itemWidth = 94.dp
    val itemHeight = 48.dp
    val pad = 4.dp
    val itemWidthPx = with(density) { itemWidth.toPx() }

    var sliderX by remember { mutableFloatStateOf(selected * itemWidthPx) }
    var dragging by remember { mutableStateOf(false) }
    var settleTick by remember { mutableIntStateOf(0) }
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)

    LaunchedEffect(dragging, selected, settleTick, itemWidthPx) {
        if (!dragging) {
            animate(
                initialValue = sliderX,
                targetValue = selected * itemWidthPx,
                animationSpec = spring(
                    dampingRatio = 0.70f,
                    stiffness = 1500f,
                    visibilityThreshold = 0.5f,
                ),
            ) { value, _ ->
                sliderX = value
            }
        }
    }

    // 拖动时压扁；点击切换时用一次即时的弹跳脉冲，不再等位移动画尾段结束才还原
    val dragScaleX by animateFloatAsState(
        targetValue = if (dragging) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.30f, stiffness = 1500f),
        label = "navDragScaleX",
    )
    val dragScaleY by animateFloatAsState(
        targetValue = if (dragging) 1.04f else 1f,
        animationSpec = spring(dampingRatio = 0.30f, stiffness = 1500f),
        label = "navDragScaleY",
    )
    val pulse = remember { Animatable(1f) }
    val pulseInit = remember { booleanArrayOf(false) }
    LaunchedEffect(selected) {
        if (!pulseInit[0]) {
            pulseInit[0] = true
        } else if (!dragging) {
            pulse.snapTo(0.90f)
            pulse.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.42f,
                    stiffness = 900f,
                    visibilityThreshold = 0.001f,
                ),
            )
        }
    }

    val tapModifier = Modifier.pointerInput(itemWidthPx) {
        detectTapGestures { pos ->
            val idx = if (pos.x >= itemWidthPx + pad.toPx()) 1 else 0
            if (idx != currentSelected) currentOnSelect(idx)
        }
    }
    val dragModifier = Modifier.pointerInput(itemWidthPx) {
        detectHorizontalDragGestures(
            onDragStart = {
                dragging = true
            },
            onDragEnd = {
                val idx = (sliderX / itemWidthPx).roundToInt().coerceIn(0, 1)
                dragging = false
                if (idx != currentSelected) currentOnSelect(idx)
                settleTick++
            },
            onDragCancel = {
                dragging = false
                settleTick++
            },
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                sliderX = (sliderX + dragAmount).coerceIn(0f, itemWidthPx)
            },
        )
    }

    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .size(itemWidth * 2 + pad * 2, itemHeight + pad * 2)
            .then(tapModifier)
            .then(dragModifier),
    ) {
        // 背景玻璃层独立：滑块移动时不会触发此层重绘或重新录制模糊
        GlassSurface(
            backdrop = backdrop,
            modifier = Modifier.matchParentSize(),
            shape = shape,
            blurRadius = 22.dp,
            maskBrush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.88f), Color.White.copy(alpha = 0.72f))
            ),
            borderBrush = GlassWhiteBorder,
            shadowElevation = 10.dp,
            redraw = redraw,
        )
        Box(Modifier.matchParentSize().padding(pad)) {
            // 选中滑块位于已模糊的玻璃上方，只叠灰色半透明遮罩并用 translationX 移动（不触发布局/重组）
            Box(
                modifier = Modifier
                    .width(itemWidth)
                    .height(itemHeight)
                    .graphicsLayer {
                        translationX = sliderX
                        scaleX = dragScaleX * pulse.value
                        scaleY = dragScaleY * pulse.value
                    }
                    .shadow(
                        elevation = 2.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = Color(0x12000000),
                        spotColor = Color(0x1F000000),
                    )
                    .clip(shape)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF8E8E96).copy(alpha = 0.26f),
                                Color(0xFF7E7E86).copy(alpha = 0.20f),
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.14f))
                        ),
                        shape = shape,
                    ),
            )
            Row(Modifier.width(itemWidth * 2).height(itemHeight)) {
                NavTab(
                    label = "照片",
                    isPhoto = true,
                    selected = selected == 0,
                    modifier = Modifier.width(itemWidth).height(itemHeight),
                )
                NavTab(
                    label = "相册",
                    isPhoto = false,
                    selected = selected == 1,
                    modifier = Modifier.width(itemWidth).height(itemHeight),
                )
            }
        }
    }
}

@Composable
private fun NavTab(
    label: String,
    isPhoto: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val fg by animateColorAsState(
        targetValue = if (selected) Ink else Color(0xFF85858B),
        animationSpec = androidx.compose.animation.core.tween(220),
        label = "navTabColor",
    )
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Canvas(modifier = Modifier.size(18.dp)) { drawNavGlyph(fg, isPhoto) }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = fg,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

private fun DrawScope.drawNavGlyph(color: Color, isPhoto: Boolean) {
    val s = size.minDimension
    val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    if (isPhoto) {
        drawRoundRect(
            color = color,
            topLeft = Offset(s * 0.10f, s * 0.14f),
            size = Size(s * 0.80f, s * 0.72f),
            cornerRadius = CornerRadius(s * 0.14f),
            style = stroke,
        )
        drawCircle(color = color, radius = s * 0.075f, center = Offset(s * 0.33f, s * 0.37f))
        val path = Path().apply {
            moveTo(s * 0.14f, s * 0.74f)
            lineTo(s * 0.38f, s * 0.53f)
            lineTo(s * 0.55f, s * 0.68f)
            lineTo(s * 0.68f, s * 0.57f)
            lineTo(s * 0.87f, s * 0.73f)
        }
        drawPath(path, color, style = stroke)
    } else {
        drawRoundRect(
            color = color.copy(alpha = 0.45f),
            topLeft = Offset(s * 0.30f, s * 0.08f),
            size = Size(s * 0.62f, s * 0.62f),
            cornerRadius = CornerRadius(s * 0.15f),
            style = stroke,
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(s * 0.08f, s * 0.26f),
            size = Size(s * 0.62f, s * 0.62f),
            cornerRadius = CornerRadius(s * 0.15f),
            style = stroke,
        )
    }
}

@Composable
fun ChoicePill(label: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) Ink else Color(0xFFF2F2F5)
    val fg = if (selected) Color.White else Color(0xFF4C4C52)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            label,
            color = fg,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

fun collapseFraction(firstVisibleIndex: Int, firstVisibleOffset: Int, distancePx: Float): Float {
    if (distancePx <= 0f) return 1f
    if (firstVisibleIndex > 0) return 1f
    return (firstVisibleOffset / distancePx).coerceIn(0f, 1f)
}
