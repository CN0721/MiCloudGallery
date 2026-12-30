package com.micloud.gallery.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.platform.LocalView
import kotlin.math.pow
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.toArgb
import android.graphics.Shader
import android.graphics.LinearGradient
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableLongStateOf
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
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
import com.micloud.gallery.ui.theme.AppTheme
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

val Ink: Color get() = if (AppTheme.dark) Color(0xFFF2F3F7) else Color(0xFF111114)
val InkSecondary: Color get() = if (AppTheme.dark) Color(0xFF9A9EA9) else Color(0xFF8E8E93)
val InkTertiary: Color get() = if (AppTheme.dark) Color(0xFF6E727C) else Color(0xFFB0B0B6)
val SurfaceGray: Color get() = if (AppTheme.dark) Color(0xFF1B1D24) else Color.White
val PageBg: Color get() = if (AppTheme.dark) Color(0xFF0E1015) else Color(0xFFF1F2F5)
val DialogBg: Color get() = if (AppTheme.dark) Color(0xFF1A1C23) else Color.White
val TopGlassTint: Color get() = if (AppTheme.dark) Color(0xFF12141A) else Color(0xFFF8F9FB)
val DividerColor: Color get() = if (AppTheme.dark) Color(0xFF2A2D36) else Color(0xFFECECF0)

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

fun Modifier.backdropSource(state: BackdropState, redraw: State<Int>? = null): Modifier = this
    .onGloballyPositioned {
        state.origin.value = it.positionInRoot()
        val size = it.size
        if (state.sizePx.value != size) state.sizePx.value = size
    }
    .drawWithContent {
        if (redraw != null && redraw.value < 0) return@drawWithContent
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
                    if (AppTheme.dark) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                listOf(Color(0xFF2B2E38).copy(alpha = 0.90f), Color(0xFF1A1D25).copy(alpha = 0.78f))
                            )
                        )
                    } else {
                        drawRect(brush = maskBrush)
                    }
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
                            brush = if (AppTheme.dark) Brush.verticalGradient(
                                listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.05f))
                            ) else borderBrush,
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
    blurRadius: Dp = 14.dp,
    redraw: State<Int>,
) {
    val layers = listOf(
        rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer(),
        rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer(),
        rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer(),
        rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer(),
        rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer(),
        rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer(),
        rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer(),
        rememberGraphicsLayer(), rememberGraphicsLayer(), rememberGraphicsLayer(),
    )
    val position = remember { mutableStateOf(Offset.Zero) }
    val radiusFactors = remember(blurRadius) {
        List(layers.size) { i -> (1f - (i + 0.5f) / layers.size).pow(1.25f) }
    }
    Box(
        modifier = modifier
            .onGloballyPositioned { position.value = it.positionInRoot() }
            .drawBehind {
                if (redraw.value < 0) return@drawBehind
                val rel = position.value - backdrop.origin.value
                val supportsBlur = Build.VERSION.SDK_INT >= 31
                val radiusPx = blurRadius.toPx()
                val boxW = size.width
                val boxH = size.height
                clipRect(0f, 0f, boxW, boxH) {
                    if (supportsBlur) {
                        // 渐变模糊：每条横带用独立图层，模糊半径从顶部的 1.0 递减到 0，
                        // 底部直接画清晰原图，和下方照片网格无缝衔接
                        val bands = layers.size
                        for (i in 0 until bands) {
                            val f0 = i.toFloat() / bands
                            val f1 = (i + 1).toFloat() / bands
                            val y0 = boxH * f0
                            val y1 = boxH * f1
                            val r = radiusPx * radiusFactors[i]
                            if (r > 0.6f) {
                                val layer = layers[i]
                                val pad = r
                                val recW = ceil(boxW + pad * 2f).toInt().coerceIn(1, 8192)
                                val recH = ceil((y1 - y0) + pad * 2f).toInt().coerceIn(1, 8192)
                                layer.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                                layer.record(IntSize(recW, recH)) {
                                    translate(left = -(rel.x - pad), top = -(rel.y + y0 - pad)) {
                                        drawLayer(backdrop.layer)
                                    }
                                }
                                clipRect(0f, y0, boxW, y1) {
                                    translate(left = -pad, top = y0 - pad) {
                                        drawLayer(layer)
                                    }
                                }
                            } else {
                                clipRect(0f, y0, boxW, y1) {
                                    translate(left = -rel.x, top = -rel.y) {
                                        drawLayer(backdrop.layer)
                                    }
                                }
                            }
                        }
                    } else {
                        val snap = backdrop.blurredBitmap.value
                        val contentSize = backdrop.sizePx.value
                        if (snap != null && contentSize.width > 0 && contentSize.height > 0) {
                            val sc = snap.width.toFloat() / contentSize.width
                            if (sc.isFinite() && sc > 0f) {
                                runCatching {
                                    translate(left = -rel.x, top = -rel.y) {
                                        scale(1f / sc, 1f / sc, Offset.Zero) { drawImage(snap) }
                                    }
                                }
                            }
                        }
                    }
                    val tint = TopGlassTint
                    val a0 = if (AppTheme.dark) 0.72f else 0.68f
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to tint.copy(alpha = a0),
                            0.10f to tint.copy(alpha = a0 * 0.96f),
                            0.20f to tint.copy(alpha = a0 * 0.88f),
                            0.30f to tint.copy(alpha = a0 * 0.76f),
                            0.40f to tint.copy(alpha = a0 * 0.62f),
                            0.50f to tint.copy(alpha = a0 * 0.46f),
                            0.60f to tint.copy(alpha = a0 * 0.32f),
                            0.70f to tint.copy(alpha = a0 * 0.20f),
                            0.80f to tint.copy(alpha = a0 * 0.10f),
                            0.90f to tint.copy(alpha = a0 * 0.03f),
                            1f to tint.copy(alpha = 0f),
                        )
                    )
                }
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
    val transition = rememberInfiniteTransition(label = "skeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.38f,
        targetValue = 0.86f,
        animationSpec = infiniteRepeatable(tween(720), RepeatMode.Reverse),
        label = "skeletonPulse",
    )
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 22.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (AppTheme.dark) Color(0xFF23262F).copy(alpha = pulse) else Color(0xFFE4E6EC).copy(alpha = pulse)),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text,
            fontSize = 12.5.sp,
            color = InkSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp,
        )
    }
}

@Composable
fun WhiteError(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val throttled = message.contains("频繁") || message.contains("503")
    Column(
        modifier = modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (AppTheme.dark) Color(0xFF2A2D36) else Color(0xFFF0F1F4)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_lucide_info),
                contentDescription = null,
                tint = if (throttled) Color(0xFFD08A2E) else Color(0xFFE5484D),
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text("加载失败", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            fontSize = 13.sp,
            color = InkSecondary,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp,
        )
        if (throttled) {
            Spacer(Modifier.height(8.dp))
            Text(
                "接口触发频率限制，请等待约 5 分钟后再试。",
                fontSize = 12.sp,
                color = Color(0xFFD08A2E),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = onRetry,
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = if (AppTheme.dark) Color(0xFF14151A) else Color.White),
            shape = RoundedCornerShape(percent = 50),
        ) {
            Text("重试", fontSize = 14.sp)
        }
    }
}

@Composable
fun WhiteEmpty(text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(if (AppTheme.dark) Color(0xFF2A2D36) else Color(0xFFF0F1F4)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_lucide_info),
                contentDescription = null,
                tint = InkTertiary,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(text, fontSize = 14.sp, color = InkSecondary, textAlign = TextAlign.Center, lineHeight = 20.sp)
    }
}

@Composable
fun PillButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(if (enabled) Ink else Color(0xFFC9C9CF))
            .clickable(enabled = enabled) {
                Haptics.perform(view, strong = false)
                onClick()
            }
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
    val buttonBgAlpha = ((t - 0.22f) / 0.45f).coerceIn(0f, 1f)

    Box(modifier = modifier.fillMaxWidth()) {
        // 顶部毛玻璃渐隐
        TopGlassFade(
            backdrop = backdrop,
            modifier = Modifier.fillMaxWidth().height(130.dp + topInset).offset(y = -topInset),
            blurRadius = 14.dp,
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
                    blurRadius = 14.dp,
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
                    HeaderIconButton(onClick = onFilter, backgroundAlpha = buttonBgAlpha, backdrop = backdrop, redraw = redraw) {
                        Icon(
                            painter = painterResource(R.drawable.ic_tabler_adjustments),
                            contentDescription = "筛选",
                            tint = Ink,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            } else {
                Spacer(Modifier.size(42.dp))
            }
            HeaderIconButton(onClick = onSettings, backgroundAlpha = buttonBgAlpha, backdrop = backdrop, redraw = redraw) {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_settings),
                    contentDescription = "设置",
                    tint = Ink,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
fun HeaderIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundAlpha: Float = 0f,
    backdrop: BackdropState? = null,
    redraw: State<Int>? = null,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    Box(modifier = modifier.size(42.dp), contentAlignment = Alignment.Center) {
        if (backgroundAlpha > 0.01f && backdrop != null && redraw != null) {
            GlassSurface(
                backdrop = backdrop,
                modifier = Modifier.matchParentSize().graphicsLayer { alpha = backgroundAlpha.coerceIn(0f, 1f) },
                shape = CircleShape,
                blurRadius = 14.dp,
                maskBrush = GlassWhiteMask,
                borderBrush = GlassWhiteBorder,
                shadowElevation = 3.dp,
                redraw = redraw,
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CircleShape)
                .clickable {
                    Haptics.perform(view, strong = false)
                    onClick()
                },
            contentAlignment = Alignment.Center,
            content = { content() },
        )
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
    val view = LocalView.current
    val itemWidth = 94.dp
    val itemHeight = 46.dp
    val pad = 5.dp
    val itemWidthPx = with(density) { itemWidth.toPx() }
    val scope = rememberCoroutineScope()
    val currentSelected by rememberUpdatedState(selected)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val sliderAnim = remember { Animatable(selected.toFloat()) }
    var sliderTarget by remember { mutableFloatStateOf(selected.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    var sliderX by remember { mutableFloatStateOf(selected * itemWidthPx) }
    var dragSpeed by remember { mutableFloatStateOf(0f) }
    var lastDragNs by remember { mutableLongStateOf(0L) }
    val snapSpec = remember {
        spring(
            dampingRatio = 0.72f,
            stiffness = 430f,
            visibilityThreshold = 0.001f,
        )
    }

    LaunchedEffect(selected) {
        if (!dragging) sliderTarget = selected.toFloat()
    }
    LaunchedEffect(sliderTarget) {
        if (!dragging && draggingFraction == null) {
            sliderAnim.animateTo(sliderTarget, snapSpec)
        }
    }
    LaunchedEffect(dragging) {
        while (dragging) {
            delay(40)
            val idleMs = (System.nanoTime() - lastDragNs) / 1_000_000L
            if (idleMs > 70L) dragSpeed *= 0.65f
        }
    }

    val speedFactor = (dragSpeed / 1500f).coerceIn(0f, 1f)
    val sliderDragScaleX by animateFloatAsState(
        targetValue = if (dragging) 0.97f - 0.09f * speedFactor else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 600f),
        label = "navSliderScaleX",
    )
    val sliderDragScaleY by animateFloatAsState(
        targetValue = if (dragging) 1.0f + 0.13f * speedFactor else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 600f),
        label = "navSliderScaleY",
    )
    val liveSelected = if (dragging) {
        (sliderX / itemWidthPx).coerceIn(0f, 1f).roundToInt().coerceIn(0, 1)
    } else selected

    val pulse = remember { Animatable(1f) }
    val pulseInit = remember { booleanArrayOf(false) }
    LaunchedEffect(selected) {
        if (!pulseInit[0]) {
            pulseInit[0] = true
        } else if (!dragging) {
            pulse.snapTo(0.94f)
            pulse.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.64f,
                    stiffness = 750f,
                    visibilityThreshold = 0.001f,
                ),
            )
        }
    }

    val tapModifier = Modifier.pointerInput(itemWidthPx) {
        detectTapGestures { pos ->
            val idx = if (pos.x >= itemWidthPx + pad.toPx()) 1 else 0
            if (idx != currentSelected) {
                Haptics.perform(view, strong = false)
                currentOnSelect(idx)
            }
        }
    }
    val dragModifier = Modifier.pointerInput(itemWidthPx) {
        detectHorizontalDragGestures(
            onDragStart = {
                Haptics.perform(view, strong = false)
                val start = sliderAnim.value.coerceIn(0f, 1f)
                sliderX = start * itemWidthPx
                draggingFraction = start
                dragging = true
                dragSpeed = 0f
                lastDragNs = System.nanoTime()
            },
            onDragEnd = {
                val start = (sliderX / itemWidthPx).coerceIn(0f, 1f)
                val idx = start.roundToInt().coerceIn(0, 1)
                dragging = false
                dragSpeed = 0f
                draggingFraction = start
                scope.launch {
                    sliderAnim.snapTo(start)
                    draggingFraction = null
                    if (idx != currentSelected) currentOnSelect(idx)
                    val target = idx.toFloat()
                    if (sliderTarget == target) {
                        sliderAnim.animateTo(target, snapSpec)
                    } else {
                        sliderTarget = target
                    }
                }
            },
            onDragCancel = {
                val start = (sliderX / itemWidthPx).coerceIn(0f, 1f)
                dragging = false
                dragSpeed = 0f
                draggingFraction = start
                scope.launch {
                    sliderAnim.snapTo(start)
                    draggingFraction = null
                    val target = currentSelected.toFloat()
                    if (sliderTarget == target) {
                        sliderAnim.animateTo(target, snapSpec)
                    } else {
                        sliderTarget = target
                    }
                }
            },
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                val now = System.nanoTime()
                val dt = ((now - lastDragNs).coerceAtLeast(1_000_000L)) / 1_000_000_000f
                lastDragNs = now
                val instant = kotlin.math.abs(dragAmount) / dt
                dragSpeed = (dragSpeed * 0.35f + instant * 0.65f).coerceIn(0f, 8000f)
                sliderX = (sliderX + dragAmount).coerceIn(0f, itemWidthPx)
                draggingFraction = (sliderX / itemWidthPx).coerceIn(0f, 1f)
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
        GlassSurface(
            backdrop = backdrop,
            modifier = Modifier.matchParentSize(),
            shape = shape,
            blurRadius = 16.dp,
            maskBrush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.88f), Color.White.copy(alpha = 0.72f))
            ),
            borderBrush = GlassWhiteBorder,
            shadowElevation = 10.dp,
            redraw = redraw,
        )
        Box(Modifier.matchParentSize().padding(pad)) {
            Box(
                modifier = Modifier
                    .width(itemWidth)
                    .height(itemHeight)
                    .graphicsLayer {
                        val fraction = if (dragging) {
                            (sliderX / itemWidthPx).coerceIn(0f, 1f)
                        } else {
                            draggingFraction ?: sliderAnim.value
                        }
                        translationX = fraction.coerceIn(0f, 1f) * itemWidthPx
                        scaleX = pulse.value * sliderDragScaleX
                        scaleY = pulse.value * sliderDragScaleY
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f)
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
                    selected = liveSelected == 0,
                    modifier = Modifier.width(itemWidth).height(itemHeight),
                )
                NavTab(
                    label = "相册",
                    isPhoto = false,
                    selected = liveSelected == 1,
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
        targetValue = if (selected) Ink else InkSecondary.copy(alpha = 0.75f),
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
