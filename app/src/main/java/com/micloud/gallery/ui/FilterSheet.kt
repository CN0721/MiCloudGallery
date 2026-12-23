package com.micloud.gallery.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.micloud.gallery.R
import com.micloud.gallery.data.SortBy
import com.micloud.gallery.vm.GalleryUiState
import kotlin.math.roundToInt

/**
 * 筛选按钮 → 圆角矩形菜单的变形弹出层：
 * 圆按钮先向左下轻移并缩小，再带弹簧回弹展开成菜单；关闭时反向收起。
 */
@Composable
fun FilterMorphOverlay(
    expanded: Boolean,
    active: Boolean,
    anchor: Rect?,
    rightExtension: Dp,
    backdrop: BackdropState,
    redraw: State<Int>,
    state: GalleryUiState,
    onDismiss: () -> Unit,
    onSortBy: (SortBy) -> Unit,
    onGrouped: (Boolean) -> Unit,
    onClosed: () -> Unit,
) {
    val density = LocalDensity.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(expanded) {
        if (expanded) {
            progress.snapTo(0f)
            progress.animateTo(0.5f, tween(90, easing = FastOutSlowInEasing))
            progress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.52f,
                    stiffness = 260f,
                    visibilityThreshold = 0.002f,
                ),
            )
        } else {
            if (progress.value > 0f) {
                progress.animateTo(0f, tween(190, easing = FastOutSlowInEasing))
            }
            onClosed()
        }
    }

    if (!expanded && !active) return
    val p = progress.value

    val screenWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val anchorRect = anchor ?: run {
        val left = screenWidthPx - with(density) { 104.dp.toPx() }
        val top = with(density) { 56.dp.toPx() }
        val size = with(density) { 42.dp.toPx() }
        Rect(left, top, left + size, top + size)
    }

    fun dp(v: Float): Float = with(density) { v.dp.toPx() }

    val pressedCenter = Offset(anchorRect.center.x - dp(5f), anchorRect.center.y + dp(5f))
    val pressedSize = anchorRect.width * 0.88f
    val pressedRadius = pressedSize / 2f
    val pressedRect = Rect(
        pressedCenter.x - pressedSize / 2f,
        pressedCenter.y - pressedSize / 2f,
        pressedCenter.x + pressedSize / 2f,
        pressedCenter.y + pressedSize / 2f,
    )
    val menuWidthPx = dp(248f)
    val menuHeightPx = dp(232f)
    val expandedRight = anchorRect.right + with(density) { rightExtension.toPx() }
    val expandedRect = Rect(
        expandedRight - menuWidthPx,
        anchorRect.bottom + dp(8f),
        expandedRight,
        anchorRect.bottom + dp(8f) + menuHeightPx,
    )

    fun lerpRect(a: Rect, b: Rect, f: Float): Rect = Rect(
        lerp(a.left, b.left, f),
        lerp(a.top, b.top, f),
        lerp(a.right, b.right, f),
        lerp(a.bottom, b.bottom, f),
    )

    val rect = if (p <= 0.5f) {
        lerpRect(anchorRect, pressedRect, p / 0.5f)
    } else {
        lerpRect(pressedRect, expandedRect, (p - 0.5f) / 0.5f)
    }
    val rawRadius = if (p <= 0.5f) {
        rect.width / 2f
    } else {
        lerp(pressedRadius, dp(24f), (p - 0.5f) / 0.5f)
    }
    val radiusPx = rawRadius.coerceIn(0f, minOf(rect.width, rect.height) / 2f)
    val contentAlpha = ((p - 0.50f) / 0.30f).coerceIn(0f, 1f)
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
                )
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
                .size(
                    width = with(density) { rect.width.toDp() },
                    height = with(density) { rect.height.toDp() },
                )
        ) {
            GlassSurface(
                backdrop = backdrop,
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(with(density) { radiusPx.toDp() }),
                blurRadius = 16.dp,
                maskBrush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.86f), Color.White.copy(alpha = 0.64f))
                ),
                borderBrush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
                ),
                shadowElevation = 6.dp,
                redraw = redraw,
            ) {
                Box(Modifier.fillMaxSize()) {
                    if (iconAlpha > 0f) {
                        Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_tabler_adjustments),
                                contentDescription = "筛选",
                                tint = Color(0xFF1A1A1E),
                                modifier = Modifier
                                    .size(19.dp)
                                    .graphicsLayer { alpha = iconAlpha },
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
                            Text(
                                "排序方式",
                                fontSize = 11.sp,
                                color = InkSecondary,
                                modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 2.dp),
                            )
                            MenuOption("按拍摄时间", selected = state.sortBy == SortBy.TAKEN) {
                                onSortBy(SortBy.TAKEN)
                            }
                            MenuOption("按添加日期", selected = state.sortBy == SortBy.ADDED) {
                                onSortBy(SortBy.ADDED)
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 5.dp)
                                    .height(1.dp)
                                    .background(Color(0xFFE7E7EC))
                            )
                            Text(
                                "视图",
                                fontSize = 11.sp,
                                color = InkSecondary,
                                modifier = Modifier.padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
                            )
                            MenuOption("按日期分开", selected = state.grouped) {
                                onGrouped(true)
                            }
                            MenuOption("连续平铺", selected = !state.grouped) {
                                onGrouped(false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            fontSize = 14.sp,
            color = Ink,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_lucide_check),
                contentDescription = "已选",
                tint = Ink,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
