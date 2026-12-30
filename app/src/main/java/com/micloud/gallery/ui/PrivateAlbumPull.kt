package com.micloud.gallery.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun PrivateAlbumPull(
    enabled: Boolean,
    atTop: Boolean,
    listIdle: Boolean,
    topInset: Dp,
    onOpen: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val threshold = with(density) { 145.dp.toPx() }
    val maxPull = threshold * 1.22f
    val resistance = 0.5f
    val baseTopPx = with(density) { (topInset + 112.dp).toPx() }
    val blockHeightPx = with(density) { 92.dp.toPx() }
    val gapPx = with(density) { 8.dp.toPx() }
    val fadeStartPx = with(density) { 18.dp.toPx() }
    val activationPx = with(density) { 22.dp.toPx() }
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val currentOnOpen by rememberUpdatedState(onOpen)
    val currentAtTop by rememberUpdatedState(atTop)
    val currentListIdle by rememberUpdatedState(listIdle)
    var pull by remember { mutableFloatStateOf(0f) }
    var rawPull by remember { mutableFloatStateOf(0f) }
    var opened by remember { mutableStateOf(false) }
    var wasPressed by remember { mutableStateOf(false) }
    var gestureAllowed by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    fun springPullTo(target: Float) {
        settleJob?.cancel()
        val start = pull
        if (start == target) return
        settleJob = scope.launch {
            animate(
                initialValue = start,
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 520f, visibilityThreshold = 0.5f),
            ) { value, _ ->
                if (!opened) pull = value
            }
        }
    }

    fun releasePull() {
        if (!enabled || opened) return
        if (gestureAllowed && pull >= threshold) {
            opened = true
            pull = 0f
            rawPull = 0f
            settleJob?.cancel()
            Haptics.perform(view, strong = true)
            currentOnOpen()
        } else if (pull > 0f) {
            springPullTo(0f)
        }
    }

    val connection = remember(enabled, threshold, maxPull, resistance) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!enabled || !gestureAllowed) return Offset.Zero
                if (available.y < 0f && rawPull > 0f) {
                    val screen = (-available.y).coerceAtMost(rawPull)
                    rawPull -= screen
                    pull = ((rawPull - activationPx).coerceAtLeast(0f) * resistance).coerceAtMost(maxPull)
                    return Offset(0f, -screen)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!enabled || opened || !gestureAllowed) return Offset.Zero
                if (available.y > 0f) {
                    val rawLimit = maxPull / resistance + activationPx
                    rawPull = (rawPull + available.y).coerceAtMost(rawLimit)
                    pull = ((rawPull - activationPx).coerceAtLeast(0f) * resistance).coerceAtMost(maxPull)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity = Velocity.Zero
        }
    }

    val armed = enabled && pull >= threshold
    LaunchedEffect(armed) {
        if (armed) Haptics.perform(view, strong = false)
    }
    LaunchedEffect(enabled, atTop) {
        if (!enabled || !atTop) {
            gestureAllowed = false
            rawPull = 0f
            if (pull > 0f) springPullTo(0f)
        }
    }
    val lockScale by animateFloatAsState(
        targetValue = if (armed) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 520f),
        label = "privateLockScale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(connection)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.any { it.pressed }
                        if (pressed && !wasPressed) {
                            settleJob?.cancel()
                            rawPull = 0f
                            pull = 0f
                            gestureAllowed = currentAtTop && currentListIdle
                        }
                        if (!pressed && wasPressed) {
                            val allowed = gestureAllowed
                            rawPull = 0f
                            if (allowed) releasePull()
                            gestureAllowed = false
                        }
                        wasPressed = pressed
                    }
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = pull },
        ) {
            content()
        }
        if (enabled && pull > 0f) {
            val progress = (pull / threshold).coerceIn(0f, 1f)
            val alpha = (pull / fadeStartPx).coerceIn(0f, 1f)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        translationY = baseTopPx + pull - blockHeightPx - gapPx
                        this.alpha = alpha
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.size(66.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val strokePx = 3.dp.toPx()
                        val inset = strokePx / 2f
                        val arcSize = Size(size.width - strokePx, size.height - strokePx)
                        val topLeft = Offset(inset, inset)
                        drawArc(
                            color = Ink.copy(alpha = 0.10f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                        if (progress > 0f) {
                            drawArc(
                                color = if (armed) Color(0xFF3F6DF2) else Ink.copy(alpha = 0.72f),
                                startAngle = -90f + progress * 180f,
                                sweepAngle = 360f * progress,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_lock),
                        contentDescription = null,
                        tint = if (armed) Color(0xFF3F6DF2) else Ink,
                        modifier = Modifier
                            .size(23.dp)
                            .graphicsLayer {
                                scaleX = lockScale
                                scaleY = lockScale
                            },
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    if (armed) "松开进入隐私相册" else "下拉进入隐私相册",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (armed) Ink else InkSecondary,
                )
            }
        }
    }
}
