package com.micloud.gallery.ui

import androidx.compose.ui.draw.shadow
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.border
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.input.pointer.PointerEventPass
import java.util.concurrent.Executors
import androidx.compose.ui.graphics.asImageBitmap
import android.os.Looper
import android.os.Handler
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import androidx.compose.animation.core.VectorConverter
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import com.micloud.gallery.ui.theme.AppTheme
import android.app.Activity
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.micloud.gallery.R
import com.micloud.gallery.data.Photo
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import com.micloud.gallery.vm.VideoPhase
import com.micloud.gallery.vm.VideoUi
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun ViewerScreen(state: GalleryUiState, vm: GalleryViewModel, screen: Screen.Viewer) {
    val photos = screen.photos
    if (photos.isEmpty()) return

    val initial = screen.index.coerceIn(0, photos.lastIndex)
    val pager = rememberPagerState(initialPage = initial, pageCount = { photos.size })
    val current = photos.getOrNull(pager.currentPage) ?: photos[initial]
    val density = LocalDensity.current
    val topInset = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val backdrop = rememberBackdropState()
    LowApiBackdropUpdater(backdrop, scrolling = false)
    val redraw = remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(300)
            redraw.value++
        }
    }

    var detailsOpen by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var moreActive by remember { mutableStateOf(false) }
    var moreAnchor by remember { mutableStateOf<Rect?>(null) }
    var showAddAlbum by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var imageZoomed by remember(current.id) { mutableStateOf(false) }
    var livePlaying by remember(current.id) { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    val controllers = remember { mutableMapOf<String, VideoPlaybackController>() }
    DisposableEffect(Unit) {
        onDispose { controllers.values.forEach { it.release() } }
    }

    LaunchedEffect(pager.currentPage, photos) {
        val p = photos.getOrNull(pager.currentPage)
        if (p != null) {
            vm.onViewerPageChanged(p)
            vm.checkDownloaded(p)
        }
        detailsOpen = false
        moreOpen = false
        showAddAlbum = false
        renameOpen = false
        imageZoomed = false
        livePlaying = false
        if (scrubbing) scrubbing = false
        controlsVisible = true
    }

    LaunchedEffect(state.livePhoto.photoId, state.livePhoto.error) {
        if (state.livePhoto.photoId == current.id && state.livePhoto.error != null) livePlaying = false
    }
    val favorite = current.id in state.favoriteIds
    val downloaded = state.downloadedPhotoId == current.id && state.downloaded
    val controllerForCurrent = if (current.isVideo) {
        controllers.getOrPut(current.id) { VideoPlaybackController() }
    } else null
    val controlsShown = controlsVisible

    val closeWithHero: () -> Unit = {
        val p = current
        val cached = (p.bigThumbnail ?: p.thumbnail)?.let { RemoteImage.cached(it) }
        HeroTransition.startExit(p.id, cached)
        vm.closeViewer()
    }
    BackHandler { if (detailsOpen) detailsOpen = false else closeWithHero() }

    val view = LocalView.current
    val activity = view.context as? Activity
    DisposableEffect(controlsShown) {
        val window = activity?.window
        if (window != null) {
            val c = WindowCompat.getInsetsController(window, view)
            val lightIcons = controlsShown && !AppTheme.dark
            c.isAppearanceLightStatusBars = lightIcons
            c.isAppearanceLightNavigationBars = lightIcons
        }
        onDispose {
            if (window != null) {
                val c = WindowCompat.getInsetsController(window, view)
                c.isAppearanceLightStatusBars = true
                c.isAppearanceLightNavigationBars = true
            }
        }
    }

    val bg by animateColorAsState(
        targetValue = if (controlsShown && !AppTheme.dark) Color.White else Color.Black,
        animationSpec = tween(220),
        label = "viewerBg",
    )

    // 底部操作区固定总宽 278dp：操作栏 216→278 连续展开，下载按钮同步缩放淡出，视频胶囊同宽避免跳变
    val downloadExpand by animateFloatAsState(
        targetValue = if (downloaded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "downloadBarExpand",
    )
    val barWidth = 216.dp + (278.dp - 216.dp) * downloadExpand

    Box(Modifier.fillMaxSize().background(bg)) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .backdropSource(backdrop, redraw)
                        .background(bg)
                ) {
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.fillMaxSize(),
                        userScrollEnabled = !detailsOpen && !scrubbing && !imageZoomed && !livePlaying,
                    ) { page ->
                        val photo = photos[page]
                        if (photo.isVideo) {
                            val controller = controllers.getOrPut(photo.id) { VideoPlaybackController() }
                            VideoPage(
                                photo = photo,
                                video = state.video,
                                vm = vm,
                                controller = controller,
                                rotationDeg = 0,
                                onTap = {
                                    if (!detailsOpen && !scrubbing) controlsVisible = !controlsVisible
                                },
                            )
                        } else {
                            PhotoPage(
                                photo = photo,
                                isActive = photo.id == current.id,
                                livePlayable = photo.looksLikeLivePhoto && photo.id == current.id,
                                onTap = {
                                    if (!detailsOpen && !scrubbing) controlsVisible = !controlsVisible
                                },
                                onLivePressStart = {
                                    if (photo.id == current.id && !detailsOpen && !imageZoomed) {
                                        Haptics.perform(view, strong = false)
                                        livePlaying = true
                                        vm.prepareLivePhoto(photo)
                                    }
                                },
                                onLivePressEnd = {
                                    if (photo.id == current.id) livePlaying = false
                                },
                                onZoomChanged = { zoomed ->
                                    if (photo.id == current.id) imageZoomed = zoomed
                                },
                            )
                        }
                    }
                }

                // 顶部栏：返回 / 日期时间胶囊（与按钮等高 44dp） / 更多
                OverlayVisibility(
                    visible = controlsShown,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                    enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 3 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 3 },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = topInset + 8.dp, start = 14.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassCircleButton(
                            onClick = { if (detailsOpen) detailsOpen = false else closeWithHero() },
                            backdrop = backdrop,
                            redraw = redraw,
                            size = 44.dp,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_arrow_left),
                                contentDescription = "返回",
                                tint = Ink,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            DateCapsule(photo = current, backdrop = backdrop, redraw = redraw)
                        }
                        GlassCircleButton(
                            onClick = {
                                Haptics.perform(view, strong = false)
                                moreActive = true
                                moreOpen = !moreOpen
                            },
                            modifier = Modifier.onGloballyPositioned { moreAnchor = it.boundsInRoot() },
                            backdrop = backdrop,
                            redraw = redraw,
                            size = 44.dp,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_ellipsis),
                                contentDescription = "更多",
                                tint = Ink,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                ViewerMoreMenuOverlay(
                    expanded = moreOpen,
                    active = moreActive,
                    anchor = moreAnchor,
                    backdrop = backdrop,
                    redraw = redraw,
                    pdfEnabled = !current.isVideo,
                    onDismiss = { moreOpen = false },
                    onClosed = { moreActive = false },
                    onAddToAlbum = {
                        moreOpen = false
                        vm.loadAlbumsForPicker()
                        showAddAlbum = true
                    },
                    onRename = {
                        moreOpen = false
                        renameText = current.displayName
                        renameOpen = true
                    },
                    onCast = {
                        moreOpen = false
                        vm.openCastDialog(current)
                    },
                    onPdf = {
                        moreOpen = false
                        vm.generatePdf(current)
                    },
                )

                // 视频播放悬浮胶囊（与底部操作栏同宽、同款磨砂白，拖动时变为两行：时间+整行进度条）
                if (controllerForCurrent != null &&
                    state.video.photoId == current.id &&
                    state.video.phase == VideoPhase.Ready
                ) {
                    VideoControlsOverlay(
                        controller = controllerForCurrent,
                        backdrop = backdrop,
                        redraw = redraw,
                        navBottom = navBottom,
                        capsuleWidth = 278.dp,
                        visible = controlsShown && !detailsOpen,
                        onScrubbingChange = { scrubbing = it },
                        modifier = Modifier.matchParentSize(),
                    )
                }

                // 实况照片入口
                if (current.looksLikeLivePhoto && !current.isVideo && controlsShown && !detailsOpen && !scrubbing && !livePlaying) {
                    val live = state.livePhoto
                    val preparingLive = live.photoId == current.id && live.preparing
                    val pulse = rememberInfiniteTransition(label = "livePulse")
                    val dotAlpha by pulse.animateFloat(
                        initialValue = 0.35f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(900, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "liveDot",
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = navBottom + 84.dp)
                            .shadow(8.dp, RoundedCornerShape(percent = 50), clip = false, ambientColor = Color(0x22000000), spotColor = Color(0x33000000))
                            .clip(RoundedCornerShape(percent = 50))
                            .background(Color.White.copy(alpha = 0.86f))
                            .border(1.dp, Color.White.copy(alpha = 0.95f), RoundedCornerShape(percent = 50))
                            .clickable {
                                Haptics.perform(view, strong = false)
                                livePlaying = true
                                vm.prepareLivePhoto(current)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .graphicsLayer { alpha = dotAlpha }
                                .background(Color(0xFF3F6DF2), RoundedCornerShape(percent = 50)),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (preparingLive) "实况加载中…" else "实况",
                            color = Ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            painter = painterResource(R.drawable.ic_lucide_play),
                            contentDescription = "播放实况照片",
                            tint = Ink.copy(alpha = 0.72f),
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }

                // 底部悬浮操作栏 + 独立下载按钮（同高 52dp）
                OverlayVisibility(
                    visible = controlsShown && !detailsOpen && !scrubbing && !livePlaying,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = navBottom + 18.dp)
                        .fillMaxWidth(),
                    enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 5 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 5 },
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.width(278.dp).fillMaxHeight()) {
                            ActionBar(
                                backdrop = backdrop,
                                redraw = redraw,
                                width = barWidth,
                                isFavorite = favorite,
                                deleteEnabled = state.deleteBusyId == null,
                                onShare = { vm.sharePhoto(current) },
                                onFavorite = { vm.toggleFavorite(current) },
                                onDelete = { deleteConfirm = true },
                                onDetails = { detailsOpen = true },
                            )
                            val circleAlpha = (1f - downloadExpand).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .graphicsLayer {
                                        alpha = circleAlpha
                                        scaleX = 0.7f + 0.3f * circleAlpha
                                        scaleY = 0.7f + 0.3f * circleAlpha
                                    },
                            ) {
                                DownloadCircle(
                                    backdrop = backdrop,
                                    redraw = redraw,
                                    saving = state.download.photoId == current.id,
                                    progress = state.download.progress,
                                    enabled = downloadExpand < 0.35f,
                                    onClick = { vm.savePhoto(current) },
                                )
                            }
                        }
                    }
                }


                val liveReady = livePlaying && state.livePhoto.photoId == current.id &&
                    !state.livePhoto.preparing && state.livePhoto.path != null
                androidx.compose.animation.AnimatedVisibility(
                    visible = liveReady,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(120)),
                    modifier = Modifier.matchParentSize(),
                ) {
                    state.livePhoto.path?.let { livePath ->
                        LivePhotoPlayback(
                            path = livePath,
                            rotationDeg = 0,
                            onFinished = { livePlaying = false },
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
            }

            // 详情面板：从底部弹出并将上方媒体区域顶上去
            AnimatedVisibility(
                visible = detailsOpen,
                enter = expandVertically(
                    animationSpec = tween(280, easing = FastOutSlowInEasing),
                    expandFrom = Alignment.Bottom,
                ) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 4 },
                exit = shrinkVertically(
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    shrinkTowards = Alignment.Bottom,
                ) + slideOutVertically(tween(220, easing = FastOutSlowInEasing)) { it / 4 },
            ) {
                PhotoDetailsPanel(
                    photo = current,
                    isFavorite = favorite,
                    actualSize = state.actualSizes[current.id],
                    onClose = { detailsOpen = false },
                )
            }
        }
    }

    LaunchedEffect(showAddAlbum) {
        if (showAddAlbum) vm.loadAlbumsForPicker()
    }

    if (showAddAlbum) {
        AlbumPickerDialog(
            title = "添加到相册",
            albums = state.albums,
            loading = state.albumsLoading,
            error = state.albumsError,
            onRetry = { vm.retryAlbums() },
            onDismiss = { showAddAlbum = false },
            onPick = { album ->
                showAddAlbum = false
                vm.addPhotoToAlbum(current, album.id)
            },
        )
    }

    if (renameOpen) {
        val originalExt = current.displayName.substringAfterLast('.', "")
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            containerColor = DialogBg,
            title = { Text("重命名", color = Ink, fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        "输入新的文件名" + if (originalExt.isNotEmpty()) "（不写扩展名会自动保留 .$originalExt）" else "",
                        fontSize = 12.sp,
                        color = InkSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(SurfaceGray)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        BasicTextField(
                            value = renameText,
                            onValueChange = { renameText = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp, color = Ink),
                            cursorBrush = SolidColor(Ink),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.trim().isNotBlank() && state.renameBusyId == null,
                    onClick = {
                        val raw = renameText.trim()
                        if (raw.isBlank()) return@TextButton
                        val finalName = if (originalExt.isNotEmpty() && !raw.contains('.')) "$raw.$originalExt" else raw
                        renameOpen = false
                        vm.renamePhoto(current, finalName)
                    },
                ) { Text("保存", color = Color(0xFF3F6DF2), fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) { Text("取消", color = InkSecondary) }
            },
        )
    }

    if (state.cast.dialogOpen) {
        val cast = state.cast
        AlertDialog(
            onDismissRequest = { vm.dismissCastDialog() },
            containerColor = DialogBg,
            title = { Text("投屏到设备", color = Ink, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                ) {
                    if (cast.castingDeviceName != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_cast),
                                contentDescription = null,
                                tint = Color(0xFF3F6DF2),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("正在投屏", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                                Text(cast.castingDeviceName, fontSize = 12.sp, color = InkSecondary, maxLines = 1)
                            }
                            TextButton(onClick = { vm.stopCast() }) {
                                Text("停止", fontSize = 12.5.sp, color = Color(0xFFE5484D), fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    if (cast.busy) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Ink)
                            Spacer(Modifier.width(10.dp))
                            Text("正在连接投屏设备…", fontSize = 13.sp, color = InkSecondary)
                        }
                    } else if (cast.discovering) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Ink)
                            Spacer(Modifier.width(10.dp))
                            Text("正在搜索同一 Wi-Fi 下的电视/投影设备…", fontSize = 13.sp, color = InkSecondary)
                        }
                    } else {
                        if (cast.error != null) {
                            Text(cast.error, fontSize = 12.5.sp, color = Color(0xFFE5484D))
                            Spacer(Modifier.height(6.dp))
                        }
                        if (cast.devices.isEmpty()) {
                            Text(
                                "未发现支持 DLNA 投屏的设备，请确认手机与电视连接同一 Wi-Fi 后重试。",
                                fontSize = 12.5.sp,
                                color = InkSecondary,
                            )
                        } else {
                            cast.devices.forEach { device ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { vm.castPhoto(current, device) }
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_lucide_cast),
                                        contentDescription = null,
                                        tint = InkSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(device.name, fontSize = 13.5.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        if (cast.error != null || cast.devices.isEmpty()) {
                            TextButton(onClick = { vm.openCastDialog(current) }) {
                                Text("重新搜索", color = Color(0xFF3F6DF2), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.dismissCastDialog() }) { Text("关闭", color = InkSecondary) }
            },
        )
    }

    if (deleteConfirm) {
        AlertDialog(
            onDismissRequest = { deleteConfirm = false },
            containerColor = DialogBg,
            title = {
                Text(
                    "删除这个${if (current.isVideo) "视频" else "照片"}？",
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    "将移入小米云相册的回收站（可在设置 → 回收站或小米云相册中恢复）。",
                    color = InkSecondary,
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteConfirm = false
                    vm.deletePhoto(current)
                }) {
                    Text("删除", color = Color(0xFFE5484D))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirm = false }) {
                    Text("取消", color = Color(0xFF6B6B70))
                }
            },
        )
    }
}

@Composable
private fun PhotoPage(
    photo: Photo,
    isActive: Boolean,
    onTap: () -> Unit,
    livePlayable: Boolean = false,
    onLivePressStart: () -> Unit = {},
    onLivePressEnd: () -> Unit = {},
    onZoomChanged: (Boolean) -> Unit = {},
) {
    val image = rememberRemoteImage(photo.bigThumbnail ?: photo.thumbnail, reqWidth = 1080, cacheKey = "big:${photo.id}")
    val scope = rememberCoroutineScope()
    var scale by remember(photo.id) { mutableFloatStateOf(1f) }
    var offset by remember(photo.id) { mutableStateOf(Offset.Zero) }
    var rotation by remember(photo.id) { mutableFloatStateOf(0f) }
    var wasPressed by remember(photo.id) { mutableStateOf(false) }
    var snapJob by remember(photo.id) { mutableStateOf<Job?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var zoomJob by remember(photo.id) { mutableStateOf<Job?>(null) }
    var liveHeld by remember(photo.id) { mutableStateOf(false) }

    fun clampOffset(value: Offset, s: Float): Offset {
        val maxX = containerSize.width * (s - 1f) / 2f
        val maxY = containerSize.height * (s - 1f) / 2f
        return Offset(value.x.coerceIn(-maxX, maxX), value.y.coerceIn(-maxY, maxY))
    }

    fun snapRotation() {
        val target = (rotation / 90f).roundToInt() * 90f
        snapJob?.cancel()
        snapJob = scope.launch {
            if (kotlin.math.abs(target - rotation) < 0.5f) {
                rotation = if (kotlin.math.abs(target % 360f) < 1f) 0f else target
            } else {
                val anim = Animatable(rotation)
                anim.animateTo(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f, visibilityThreshold = 0.05f),
                ) { rotation = value }
                rotation = if (kotlin.math.abs(rotation % 360f) < 1f) 0f else rotation
            }
            onZoomChanged(scale > 1.01f || kotlin.math.abs(rotation) > 1f)
        }
    }

    val transformableState = rememberTransformableState { zoomChange, panChange, rotationChange ->
        val newScale = (scale * zoomChange).coerceIn(1f, 5f)
        rotation = (rotation + rotationChange) % 360f
        if (newScale <= 1.01f) {
            scale = 1f
            offset = Offset.Zero
        } else {
            val newOffset = clampOffset(offset + panChange, newScale)
            scale = newScale
            offset = newOffset
        }
        val transformed = newScale > 1.01f || kotlin.math.abs(rotation) > 1f
        onZoomChanged(transformed)
    }
    LaunchedEffect(photo.id, isActive) {
        if (!isActive) {
            snapJob?.cancel()
            scale = 1f
            offset = Offset.Zero
            rotation = 0f
            onZoomChanged(false)
        }
    }
    DisposableEffect(photo.id) {
        onDispose { onZoomChanged(false) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .transformable(
                state = transformableState,
                canPan = { scale > 1.01f },
                lockRotationOnZoomPan = true,
            )
            .pointerInput(photo.id) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = {
                        if (livePlayable && scale <= 1.01f) {
                            liveHeld = true
                            onLivePressStart()
                        }
                    },
                    onDoubleTap = { pos ->
                        snapJob?.cancel()
                        val zoomOut = scale > 1.01f || kotlin.math.abs(rotation) > 1f
                        if (zoomOut && scale <= 1.01f) {
                            rotation = 0f
                            onZoomChanged(false)
                        }
                        val targetScale = if (zoomOut) 1f else 2.5f
                        val targetOffset = if (zoomOut) {
                            Offset.Zero
                        } else {
                            val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                            clampOffset(
                                Offset(
                                    (center.x - pos.x) * (targetScale - 1f),
                                    (center.y - pos.y) * (targetScale - 1f),
                                ),
                                targetScale,
                            )
                        }
                        onZoomChanged(!zoomOut)
                        zoomJob?.cancel()
                        zoomJob = scope.launch {
                            rotation = if (zoomOut) 0f else rotation
                            val startScale = scale
                            val startOffset = offset
                            val scaleAnim = Animatable(startScale)
                            val offsetAnim = Animatable(startOffset, Offset.VectorConverter)
                            val spec = tween<Float>(260, easing = FastOutSlowInEasing)
                            coroutineScope {
                                launch {
                                    scaleAnim.animateTo(targetScale, spec) { scale = value }
                                }
                                launch {
                                    offsetAnim.animateTo(targetOffset, tween(260, easing = FastOutSlowInEasing)) { offset = value }
                                }
                            }
                        }
                    },
                )
            }
            .pointerInput(photo.id) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val pressed = event.changes.any { it.pressed }
                        if (pressed && !wasPressed) {
                            snapJob?.cancel()
                        }
                        if (!pressed && wasPressed) {
                            if (liveHeld) {
                                liveHeld = false
                                onLivePressEnd()
                            }
                            snapRotation()
                        }
                        wasPressed = pressed
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            ) {
                RotatedFitImage(
                    bitmap = image,
                    rotationDeg = rotation,
                    contentDescription = photo.displayName,
                )
            }
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                strokeWidth = 2.dp,
                color = Ink,
            )
        }
    }
}

@Composable
private fun RotatedFitImage(
    bitmap: ImageBitmap,
    rotationDeg: Float,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val angle = rotationDeg
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    Box(
        modifier = modifier.fillMaxSize().onSizeChanged { containerSize = it },
        contentAlignment = Alignment.Center,
    ) {
        val cw = containerSize.width.toFloat()
        val ch = containerSize.height.toFloat()
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val fit = if (bw > 0f && bh > 0f && cw > 0f && ch > 0f) minOf(cw / bw, ch / bh) else 0f
        val drawnW = bw * fit
        val drawnH = bh * fit
        val sideways = ((rotationDeg / 90f).roundToInt() % 2) != 0
        val targetScale = if (sideways && drawnW > 0f && drawnH > 0f) {
            val s = minOf(1f, cw / drawnH, ch / drawnW)
            if (s.isFinite() && s > 0f) s else 1f
        } else {
            1f
        }
        val fitScale by animateFloatAsState(
            targetValue = targetScale,
            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
            label = "rotateScale",
        )
        val transform = if (rotationDeg > 0 || angle != 0f) {
            Modifier.graphicsLayer {
                rotationZ = angle
                scaleX = fitScale
                scaleY = fitScale
            }
        } else {
            Modifier
        }
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().then(transform),
        )
    }
}

@Composable
private fun OverlayVisibility(
    visible: Boolean,
    modifier: Modifier = Modifier,
    enter: EnterTransition,
    exit: ExitTransition,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = enter,
        exit = exit,
    ) {
        content()
    }
}

// ------------------------------------------------------------------ video

class VideoPlaybackController {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var attachedView: TextureView? = null
    private var currentPath: String? = null

    var prepared by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var muted by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var durationMs by mutableLongStateOf(0L)
    var positionMs by mutableLongStateOf(0L)
    var videoW by mutableIntStateOf(0)
    var videoH by mutableIntStateOf(0)
    var scrubbing by mutableStateOf(false)
    var previewMs by mutableLongStateOf(0L)
    var boosting by mutableStateOf(false)
    private var resumeAfterScrub = false
    private var resumeOnSeekComplete = false
    private var pendingSeekMs = 0L
    private var lastSeekStarted = -1L
    private var seekInFlight = false

    fun attach(view: TextureView, path: String) {
        if (attachedView === view && currentPath == path && (player != null || prepared)) return
        releasePlayer()
        attachedView = view
        currentPath = path
        failed = false
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                startPlayer(view, st, path)
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
            }

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                releasePlayer()
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        if (view.isAvailable && view.surfaceTexture != null) {
            startPlayer(view, view.surfaceTexture!!, path)
        }
    }

    private fun startPlayer(view: TextureView, st: SurfaceTexture, path: String) {
        if (player != null) return
        try {
            val p = MediaPlayer()
            val sf = Surface(st)
            p.setDataSource(path)
            p.setSurface(sf)
            applyVolume(p)
            p.setOnVideoSizeChangedListener { _, w, h ->
                videoW = w
                videoH = h
            }
            p.setOnPreparedListener { mp ->
                durationMs = mp.duration.toLong().coerceAtLeast(0L)
                prepared = true
                ended = false
                playing = true
                runCatching { mp.start() }
            }
            p.setOnCompletionListener {
                playing = false
                ended = true
                positionMs = durationMs
            }
            p.setOnErrorListener { _, _, _ ->
                failed = true
                playing = false
                true
            }
            p.setOnSeekCompleteListener {
                seekInFlight = false
                if (scrubbing) {
                    if (pendingSeekMs != lastSeekStarted) pumpSeek()
                } else if (pendingSeekMs != lastSeekStarted) {
                    val target = pendingSeekMs
                    lastSeekStarted = target
                    seekInFlight = true
                    runCatching { p.seekTo(target, MediaPlayer.SEEK_CLOSEST) }
                        .onFailure {
                            seekInFlight = false
                            resumeOnSeekComplete = false
                        }
                } else if (resumeOnSeekComplete) {
                    resumeOnSeekComplete = false
                    if (resumeAfterScrub && prepared && !ended) {
                        runCatching {
                            val params = p.playbackParams
                            params.speed = 1f
                            params.pitch = 1f
                            p.playbackParams = params
                            p.start()
                        }
                        playing = true
                    }
                    resumeAfterScrub = false
                }
            }
            p.prepareAsync()
            player = p
            surface = sf
        } catch (t: Throwable) {
            failed = true
        }
    }

    private fun applyVolume(p: MediaPlayer) {
        val v = if (muted) 0f else 1f
        runCatching { p.setVolume(v, v) }
    }

    fun togglePlay() {
        val p = player ?: return
        if (!prepared || failed) return
        resumeOnSeekComplete = false
        try {
            when {
                ended -> {
                    p.seekTo(0L, MediaPlayer.SEEK_CLOSEST)
                    positionMs = 0L
                    ended = false
                    p.start()
                    playing = true
                }
                p.isPlaying -> {
                    p.pause()
                    positionMs = p.currentPosition.toLong().coerceIn(0L, durationMs)
                    playing = false
                }
                else -> {
                    p.start()
                    playing = true
                }
            }
        } catch (_: Throwable) {
        }
    }

    fun toggleMute() {
        muted = !muted
        player?.let { applyVolume(it) }
    }

    fun syncPosition() {
        if (scrubbing) return
        val p = player ?: return
        if (prepared && playing) {
            runCatching { positionMs = p.currentPosition.toLong().coerceIn(0L, durationMs) }
        }
    }

    fun setBoost(active: Boolean) {
        if (boosting == active) return
        boosting = active
        val p = player
        if (p == null || !prepared || failed) return
        val wasPlaying = playing
        runCatching {
            val params = p.playbackParams
            params.speed = if (active) 2f else 1f
            params.pitch = 1f
            p.playbackParams = params
            if (!wasPlaying) p.pause()
        }
        playing = wasPlaying
    }

    private fun pumpSeek() {
        val p = player ?: return
        if (!prepared || failed || !scrubbing) return
        if (seekInFlight) return
        val target = pendingSeekMs
        if (target == lastSeekStarted) return
        lastSeekStarted = target
        seekInFlight = true
        runCatching { p.seekTo(target, MediaPlayer.SEEK_CLOSEST) }
            .onFailure { seekInFlight = false }
    }

    fun startScrub() {
        val p = player
        scrubbing = true
        previewMs = positionMs
        pendingSeekMs = previewMs
        lastSeekStarted = -1L
        seekInFlight = false
        resumeOnSeekComplete = false
        resumeAfterScrub = playing
        if (p != null && prepared && playing) {
            runCatching { p.pause() }
            playing = false
        }
    }

    fun scrubBy(deltaMs: Long) {
        previewMs = (previewMs + deltaMs).coerceIn(0L, durationMs)
        pendingSeekMs = previewMs
        pumpSeek()
    }

    fun endScrub() {
        val p = player
        val wantResume = resumeAfterScrub && previewMs < durationMs
        resumeAfterScrub = false
        scrubbing = false
        if (p != null && prepared) {
            positionMs = previewMs
            if (previewMs < durationMs) ended = false
            pendingSeekMs = previewMs
            resumeOnSeekComplete = wantResume
            if (!wantResume) playing = false
            if (!seekInFlight) {
                lastSeekStarted = previewMs
                seekInFlight = true
                runCatching { p.seekTo(previewMs, MediaPlayer.SEEK_CLOSEST) }
                    .onFailure {
                        seekInFlight = false
                        resumeOnSeekComplete = false
                    }
            }
        }
    }

    fun release() {
        resumeOnSeekComplete = false
        resumeAfterScrub = false
        scrubbing = false
        releasePlayer()
        attachedView = null
        currentPath = null
    }

    private fun releasePlayer() {
        prepared = false
        playing = false
        ended = false
        positionMs = 0L
        durationMs = 0L
        scrubbing = false
        boosting = false
        seekInFlight = false
        resumeOnSeekComplete = false
        runCatching { player?.release() }
        player = null
        runCatching { surface?.release() }
        surface = null
    }
}

@Composable
private fun VideoPage(
    photo: Photo,
    video: VideoUi,
    vm: GalleryViewModel,
    controller: VideoPlaybackController,
    rotationDeg: Int,
    onTap: () -> Unit,
) {
    val active = video.photoId == photo.id
    when {
        active && video.phase == VideoPhase.Ready && video.path != null ->
            VideoSurface(
                path = video.path,
                controller = controller,
                rotationDeg = rotationDeg,
                onTap = onTap,
                modifier = Modifier.fillMaxSize(),
            )
        active && video.phase == VideoPhase.Failed ->
            VideoCoverPage(
                photo = photo,
                rotationDeg = rotationDeg,
                progress = null,
                message = video.error ?: "视频加载失败",
                onRetry = { vm.prepareVideo(photo) },
                onTap = onTap,
            )
        active && video.phase == VideoPhase.Preparing ->
            VideoCoverPage(
                photo = photo,
                rotationDeg = rotationDeg,
                progress = video.progress ?: 0f,
                message = null,
                onRetry = null,
                onTap = onTap,
            )
        else -> VideoIdleCover(
            photo = photo,
            rotationDeg = rotationDeg,
            onPlay = { vm.prepareVideo(photo) },
            onTap = onTap,
        )
    }
}

@Composable
private fun VideoIdleCover(photo: Photo, rotationDeg: Int, onPlay: () -> Unit, onTap: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(photo.id) { detectTapGestures { onTap() } },
        contentAlignment = Alignment.Center,
    ) {
        val image = rememberRemoteImage(photo.bigThumbnail ?: photo.thumbnail, reqWidth = 1080, cacheKey = "big:${photo.id}")
        if (image != null) {
            RotatedFitImage(
                bitmap = image,
                rotationDeg = rotationDeg.toFloat(),
                contentDescription = photo.displayName,
            )
        }
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.90f))
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center,
        ) {
            PlayPauseSwitch(
                playing = false,
                tint = Color(0xFF18191D),
                size = 28.dp,
            )
        }
    }
}

@Composable
private fun VideoCoverPage(
    photo: Photo,
    rotationDeg: Int,
    progress: Float?,
    message: String?,
    onRetry: (() -> Unit)?,
    onTap: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(photo.id) { detectTapGestures { onTap() } },
        contentAlignment = Alignment.Center,
    ) {
        val image = rememberRemoteImage(photo.bigThumbnail ?: photo.thumbnail, reqWidth = 1080, cacheKey = "big:${photo.id}")
        if (image != null) {
            RotatedFitImage(
                bitmap = image,
                rotationDeg = rotationDeg.toFloat(),
                contentDescription = photo.displayName,
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(24.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(DialogBg.copy(alpha = 0.92f))
                .padding(horizontal = 24.dp, vertical = 18.dp),
        ) {
            if (onRetry == null) {
                CircularProgressIndicator(
                    progress = { progress ?: 0f },
                    modifier = Modifier.size(36.dp),
                    strokeWidth = 3.dp,
                    color = Ink,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    if (progress != null) "正在加载视频 ${(progress * 100).toInt()}%" else "正在加载视频…",
                    color = Ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                Text(
                    message ?: "视频加载失败",
                    color = Ink,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(12.dp))
                PillButton("重新加载", onClick = onRetry)
            }
        }
    }
}

@Composable
private fun VideoSurface(
    path: String,
    controller: VideoPlaybackController,
    rotationDeg: Int,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    LaunchedEffect(controller, path) {
        while (true) {
            controller.syncPosition()
            delay(120)
        }
    }
    val angle by animateFloatAsState(
        targetValue = rotationDeg.toFloat(),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "videoRotateAngle",
    )
    val sideways = ((rotationDeg / 90) % 2) != 0
    var container by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val vw = controller.videoW
    val vh = controller.videoH
    val videoModifier = if (vw > 0 && vh > 0 && container.width > 0 && container.height > 0) {
        val dispW = if (sideways) vh.toFloat() else vw.toFloat()
        val dispH = if (sideways) vw.toFloat() else vh.toFloat()
        val scale = minOf(container.width.toFloat() / dispW, container.height.toFloat() / dispH)
        val w = (vw * scale).toInt().coerceAtLeast(1)
        val h = (vh * scale).toInt().coerceAtLeast(1)
        with(density) {
            Modifier
                .size(w.toDp(), h.toDp())
                .graphicsLayer { rotationZ = angle }
        }
    } else {
        Modifier.fillMaxSize()
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { container = it },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = videoModifier,
            factory = { ctx ->
                TextureView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    controller.attach(this, path)
                }
            },
            onRelease = { runCatching { controller.release() } },
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .pointerInput(controller) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            waitForUpOrCancellation()
                        }
                        if (up == null) {
                            controller.setBoost(true)
                            try {
                                waitForUpOrCancellation()
                            } finally {
                                controller.setBoost(false)
                            }
                        } else {
                            onTap()
                        }
                    }
                }
        )
        if (controller.boosting) {
            val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarTop + 64.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text("2x 倍速播放中", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (!controller.prepared && !controller.failed) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 2.dp,
                color = Ink,
            )
        }
        if (controller.failed) {
            Text(
                "无法播放该视频，可保存到本机后用系统播放器打开",
                color = Ink,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
                modifier = Modifier.padding(24.dp),
            )
        }
    }
}

@Composable
private fun PlayPauseSwitch(
    playing: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 19.dp,
) {
    // Heroicons 圆角空心播放三角 ↔ Tabler 圆角空心暂停双竖条：四角顶点与圆角半径一起插值
    val morph by animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f),
        label = "playPauseMorph",
    )
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        fun lerp(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        val stroke = Stroke(width = 2.0f * s, join = StrokeJoin.Round, cap = StrokeCap.Round)

        fun roundedPolygon(points: List<Offset>, radius: Float): Path {
            val path = Path()
            val n = points.size
            val firstX = (points[n - 1].x + points[0].x) / 2f
            val firstY = (points[n - 1].y + points[0].y) / 2f
            path.moveTo(firstX, firstY)
            for (i in 0 until n) {
                val prev = points[(i - 1 + n) % n]
                val cur = points[i]
                val next = points[(i + 1) % n]
                val v1x = cur.x - prev.x
                val v1y = cur.y - prev.y
                val v2x = next.x - cur.x
                val v2y = next.y - cur.y
                val l1 = kotlin.math.sqrt(v1x * v1x + v1y * v1y).coerceAtLeast(1e-4f)
                val l2 = kotlin.math.sqrt(v2x * v2x + v2y * v2y).coerceAtLeast(1e-4f)
                val rr = radius.coerceAtMost(minOf(l1, l2) / 2f)
                val p1 = Offset(cur.x - v1x / l1 * rr, cur.y - v1y / l1 * rr)
                val p2 = Offset(cur.x + v2x / l2 * rr, cur.y + v2y / l2 * rr)
                path.lineTo(p1.x, p1.y)
                path.quadraticBezierTo(cur.x, cur.y, p2.x, p2.y)
            }
            path.close()
            return path
        }

        // 播放三角（第 4 点在左边上，与起点重合以保持四点结构）
        val play1 = listOf(p(5.4f, 5.7f), p(19.2f, 12.0f), p(5.4f, 18.3f), p(5.4f, 12.0f))
        val pause1 = listOf(p(6f, 5f), p(10f, 5f), p(10f, 19f), p(6f, 19f))
        val hidden2 = listOf(p(10.5f, 12f), p(10.5f, 12f), p(10.5f, 12f), p(10.5f, 12f))
        val pause2 = listOf(p(14f, 5f), p(18f, 5f), p(18f, 19f), p(14f, 19f))

        val rPlay = 2.0f * s
        val rPause = 1.9f * s
        val clampedMorph = morph.coerceIn(0f, 1f)
        val mixed1 = play1.indices.map { lerp(play1[it], pause1[it], morph) }
        drawPath(
            path = roundedPolygon(mixed1, rPlay + (rPause - rPlay) * clampedMorph),
            color = tint,
            style = stroke,
        )
        if (morph > 0.02f) {
            val mixed2 = pause2.indices.map { lerp(hidden2[it], pause2[it], morph) }
            drawPath(
                path = roundedPolygon(mixed2, rPause),
                color = tint,
                alpha = clampedMorph,
                style = stroke,
            )
        }
    }
}

@Composable
private fun MuteIconMorph(
    muted: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    // Lucide volume-2 的声波曲线与 volume-x 的叉号曲线做路径插值变形
    val morph by animateFloatAsState(
        targetValue = if (muted) 1f else 0f,
        animationSpec = tween(200),
        label = "muteMorph",
    )
    Canvas(modifier) {
        val s = size.minDimension / 24f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        fun lerp(a: Offset, b: Offset): Offset =
            Offset(a.x + (b.x - a.x) * morph, a.y + (b.y - a.y) * morph)
        val sw = 2f * s
        val speaker = Path().apply {
            moveTo(11f * s, 5f * s)
            lineTo(6f * s, 9f * s)
            lineTo(2f * s, 9f * s)
            lineTo(2f * s, 15f * s)
            lineTo(6f * s, 15f * s)
            lineTo(11f * s, 19f * s)
            close()
        }
        drawPath(speaker, tint, style = Stroke(width = sw, join = StrokeJoin.Round, cap = StrokeCap.Round))
        val arcs = listOf(
            listOf(p(15.54f, 8.46f), p(17.94f, 9.36f), p(17.94f, 14.64f), p(15.54f, 15.54f)),
            listOf(p(19.07f, 4.93f), p(22.27f, 6.23f), p(22.27f, 17.77f), p(19.07f, 19.07f)),
        )
        val lines = listOf(
            listOf(p(16f, 9f), p(18f, 11f), p(20f, 13f), p(22f, 15f)),
            listOf(p(22f, 9f), p(20f, 11f), p(18f, 13f), p(16f, 15f)),
        )
        for (i in 0..1) {
            val c = arcs[i].indices.map { lerp(arcs[i][it], lines[i][it]) }
            val path = Path().apply {
                moveTo(c[0].x, c[0].y)
                cubicTo(c[1].x, c[1].y, c[2].x, c[2].y, c[3].x, c[3].y)
            }
            drawPath(path, tint, style = Stroke(width = sw, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun VideoControlsOverlay(
    controller: VideoPlaybackController,
    backdrop: BackdropState,
    redraw: State<Int>,
    navBottom: Dp,
    capsuleWidth: Dp,
    visible: Boolean,
    onScrubbingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val expanded = controller.scrubbing
    val expand by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 480f),
        label = "vcExpand",
    )
    val capsuleHeight = 52.dp + (68.dp - 52.dp) * expand
    val cornerRadius = 26.dp + (18.dp - 26.dp) * expand
    val duration = controller.durationMs
    val pos = if (expanded) controller.previewMs else controller.positionMs
    val progress = if (duration > 0) (pos.toFloat() / duration).coerceIn(0f, 1f) else 0f

    // 单条进度轨道随展开连续位移/加宽，而不是两条进度条交叉淡入淡出
    val trackLeft = 50.dp + (14.dp - 50.dp) * expand
    val trackWidth = capsuleWidth - trackLeft * 2
    val trackCenterY = capsuleHeight / 2f + (capsuleHeight - 19.dp - capsuleHeight / 2f) * expand
    val trackThickness = 4.dp + 1.dp * expand.coerceIn(0f, 1f)
    val trackWidthPx = rememberUpdatedState(with(density) { trackWidth.toPx() })
    val trackRootX = remember { mutableFloatStateOf(0f) }
    var lastPointerRootX = remember { mutableStateOf<Float?>(null) }

    OverlayVisibility(
        visible = visible,
        modifier = modifier.fillMaxSize(),
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 4 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 4 },
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = navBottom + 80.dp)
                    .width(capsuleWidth)
                    .height(capsuleHeight),
            ) {
                GlassSurface(
                    backdrop = backdrop,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(cornerRadius),
                    blurRadius = 20.dp,
                    maskBrush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.88f), Color.White.copy(alpha = 0.72f))
                    ),
                    borderBrush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
                    ),
                    shadowElevation = 10.dp,
                    redraw = redraw,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        val controlsAlpha = (1f - expand).coerceIn(0f, 1f)
                        // 播放按钮
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 6.dp)
                                .size(44.dp)
                                .graphicsLayer {
                                    alpha = controlsAlpha
                                    scaleX = 1f + 0.35f * expand.coerceIn(0f, 1f)
                                    scaleY = 1f + 0.35f * expand.coerceIn(0f, 1f)
                                }
                                .clip(CircleShape)
                                .clickable(enabled = !expanded && expand < 0.2f) { controller.togglePlay() },
                            contentAlignment = Alignment.Center,
                        ) {
                            PlayPauseSwitch(
                                playing = controller.playing,
                                tint = Ink,
                                size = 19.dp,
                            )
                        }
                        // 静音按钮
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 6.dp)
                                .size(44.dp)
                                .graphicsLayer {
                                    alpha = controlsAlpha
                                    scaleX = 1f + 0.35f * expand.coerceIn(0f, 1f)
                                    scaleY = 1f + 0.35f * expand.coerceIn(0f, 1f)
                                }
                                .clip(CircleShape)
                                .clickable(enabled = !expanded && expand < 0.2f) { controller.toggleMute() },
                            contentAlignment = Alignment.Center,
                        ) {
                            MuteIconMorph(
                                muted = controller.muted,
                                tint = Ink,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        // 单条进度轨道：胶囊态夹在播放/静音之间，展开态滑到下方并铺满整行
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(with(density) { trackLeft.roundToPx() }, with(density) { (trackCenterY - 22.dp).roundToPx() }) }
                                .width(trackWidth)
                                .height(44.dp)
                                .onGloballyPositioned { trackRootX.floatValue = it.positionInRoot().x }
                                .pointerInput(duration, capsuleWidth) {
                                    detectHorizontalDragGestures(
                                        onDragStart = {
                                            lastPointerRootX.value = null
                                            controller.startScrub()
                                            onScrubbingChange(true)
                                        },
                                        onDragEnd = {
                                            lastPointerRootX.value = null
                                            controller.endScrub()
                                            onScrubbingChange(false)
                                        },
                                        onDragCancel = {
                                            lastPointerRootX.value = null
                                            controller.endScrub()
                                            onScrubbingChange(false)
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            change.consume()
                                            val w = trackWidthPx.value
                                            if (w > 0f && duration > 0) {
                                                // 用屏幕根坐标位移，避免轨道展开移动时本地坐标变化造成进度跳变
                                                val rootX = trackRootX.floatValue + change.position.x
                                                val prev = lastPointerRootX.value
                                                val deltaX = if (prev != null) rootX - prev else dragAmount
                                                lastPointerRootX.value = rootX
                                                controller.scrubBy((deltaX / w * duration).toLong())
                                            }
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            ProgressTrack(
                                progress = progress,
                                modifier = Modifier.fillMaxWidth().height(20.dp),
                                track = trackThickness,
                            )
                        }

                        // 展开态顶部时间文字
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, top = 9.dp)
                                .graphicsLayer { alpha = expand.coerceIn(0f, 1f) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                formatVideoTime(controller.previewMs),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Ink,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                formatVideoTime(duration),
                                fontSize = 11.sp,
                                color = Ink.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressTrack(
    progress: Float,
    modifier: Modifier = Modifier,
    track: Dp = 4.dp,
) {
    Canvas(modifier) {
        val cy = size.height / 2f
        val th = track.toPx()
        val r = CornerRadius(th / 2f, th / 2f)
        drawRoundRect(
            color = Ink.copy(alpha = 0.16f),
            topLeft = Offset(0f, cy - th / 2f),
            size = Size(size.width, th),
            cornerRadius = r,
        )
        val filled = (size.width * progress.coerceIn(0f, 1f)).coerceIn(0f, size.width)
        if (filled > 0f) {
            drawRoundRect(
                color = Ink,
                topLeft = Offset(0f, cy - th / 2f),
                size = Size(filled, th),
                cornerRadius = r,
            )
        }
    }
}

// ------------------------------------------------------------------ bottom controls

@Composable
private fun ActionBar(
    backdrop: BackdropState,
    redraw: State<Int>,
    width: Dp,
    isFavorite: Boolean,
    deleteEnabled: Boolean,
    onShare: () -> Unit,
    onFavorite: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
) {
    GlassSurface(
        backdrop = backdrop,
        modifier = Modifier.width(width).height(52.dp),
        shape = RoundedCornerShape(percent = 50),
        blurRadius = 20.dp,
        maskBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.88f), Color.White.copy(alpha = 0.72f))
        ),
        borderBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
        ),
        shadowElevation = 10.dp,
        redraw = redraw,
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionItem(R.drawable.ic_lucide_share, "发送", Modifier.weight(1f), onClick = onShare)
            ActionItem(
                iconRes = R.drawable.ic_lucide_heart,
                label = if (isFavorite) "已收藏" else "收藏",
                modifier = Modifier.weight(1f),
                tint = if (isFavorite) Color(0xFFE5484D) else Ink,
                onClick = onFavorite,
            )
            ActionItem(
                iconRes = R.drawable.ic_lucide_trash,
                label = "删除",
                modifier = Modifier.weight(1f),
                enabled = deleteEnabled,
                onClick = onDelete,
            )
            ActionItem(R.drawable.ic_lucide_info, "详情", Modifier.weight(1f), onClick = onDetails)
        }
    }
}

@Composable
private fun ActionItem(
    iconRes: Int,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = Ink,
    enabled: Boolean = true,
    onClick: () -> Unit,
 
) {
    val view = LocalView.current
    Column(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) {
                Haptics.perform(view, strong = label == "删除")
                onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(painterResource(iconRes), contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = tint,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DownloadCircle(
    backdrop: BackdropState,
    redraw: State<Int>,
    saving: Boolean,
    progress: Float?,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val pct = progress?.let { (it * 100).toInt().coerceIn(0, 100) }
    GlassSurface(
        backdrop = backdrop,
        modifier = Modifier.size(52.dp),
        shape = CircleShape,
        blurRadius = 18.dp,
        maskBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.90f), Color.White.copy(alpha = 0.74f))
        ),
        borderBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
        ),
        shadowElevation = 10.dp,
        redraw = redraw,
        onClick = if (saving || !enabled) null else onClick,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (saving) {
                Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                    val stroke = 2.5.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(
                        color = Color(0x22000000),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                    if (progress != null) {
                        drawArc(
                            color = Ink,
                            startAngle = -90f,
                            sweepAngle = 360f * progress.coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                }
                if (pct != null) {
                    Text("$pct%", fontSize = 10.sp, color = Ink, fontWeight = FontWeight.Medium)
                } else {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Ink,
                    )
                }
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_download),
                    contentDescription = "下载",
                    tint = Ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ details

@Composable
private fun PhotoDetailsPanel(photo: Photo, isFavorite: Boolean, actualSize: Long?, onClose: () -> Unit) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
            .background(PageBg)
            .padding(top = 10.dp)
            .padding(bottom = navBottom + 12.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(38.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(DividerColor)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("详情", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier.size(32.dp).clip(CircleShape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_x),
                    contentDescription = "关闭",
                    tint = InkSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            DetailRow("文件名", photo.displayName)
            DetailRow("类型", if (photo.isVideo) "视频" else "图片", second = photo.mimeType)
            val shownSize = actualSize ?: photo.size
            DetailRow(
                "大小",
                formatBytes(shownSize),
                second = if (photo.looksLikeLivePhoto && actualSize == null && photo.size > 0) {
                    "云端记录值可能仅包含静态图"
                } else if (photo.looksLikeLivePhoto && actualSize != null && shownSize != photo.size) {
                    "实况原图（含内嵌视频）"
                } else null,
            )
            if (photo.width > 0 && photo.height > 0) {
                DetailRow("分辨率", "${photo.width} × ${photo.height}")
            }
            if (photo.isVideo && photo.duration > 0) {
                DetailRow("时长", formatDuration(photo.duration))
            }
            DetailRow("拍摄时间", formatDate(if (photo.dateTaken > 0) photo.dateTaken else photo.sortTime))
            DetailRow("添加时间", formatDate(photo.sortTime))
            if (photo.dateModified > 0) {
                DetailRow("修改时间", formatDate(photo.dateModified))
            }
            if (photo.createTime > 0) {
                DetailRow("创建时间", formatDate(photo.createTime))
            }
            val device = listOf(photo.make, photo.model).filter { it.isNotBlank() }.distinct().joinToString(" ")
            if (device.isNotBlank()) {
                DetailRow("拍摄设备", device)
            }
            if (photo.isFrontCamera) {
                DetailRow("前置镜头", "是")
            }
            if (photo.isVideo) {
                val codecParts = listOf(photo.videoCodec, photo.videoFrameRate).filter { it.isNotBlank() }
                if (codecParts.isNotEmpty()) {
                    DetailRow("视频编码", codecParts.joinToString(" · "))
                }
                if (photo.videoTranscodingStatus.isNotBlank()) {
                    DetailRow("转码状态", photo.videoTranscodingStatus)
                }
            }
            DetailRow("实况照片", if (photo.looksLikeLivePhoto) "是" else "否")
            DetailRow("云端收藏", if (photo.isFavorite) "是" else "否")
            DetailRow("本机收藏", if (isFavorite) "已收藏" else "未收藏")
            if (photo.status.isNotBlank()) {
                DetailRow("状态", photo.status)
            }
            if (photo.geoInfo.isNotBlank()) {
                DetailRow("位置", photo.geoInfo)
            }
            if (photo.descriptionText.isNotBlank()) {
                DetailRow("描述", photo.descriptionText)
            }
            if (photo.sourcePackage.isNotBlank()) {
                DetailRow("来源应用", photo.sourcePackage)
            }
            if (photo.shareId.isNotBlank()) {
                DetailRow("分享 ID", photo.shareId)
            }
            DetailRow("SHA-1", photo.sha1)
            DetailRow("照片 ID", photo.id)
            DetailRow("相册 ID", photo.albumId)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String, second: String? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, fontSize = 13.sp, color = InkSecondary, modifier = Modifier.width(72.dp))
        Column(Modifier.weight(1f)) {
            Text(value.ifBlank { "—" }, fontSize = 13.sp, color = Ink, lineHeight = 18.sp)
            if (!second.isNullOrBlank()) {
                Text(second, fontSize = 11.sp, color = InkTertiary)
            }
        }
    }
}

// ------------------------------------------------------------------ top capsule / glyphs

@Composable
private fun DateCapsule(photo: Photo, backdrop: BackdropState, redraw: State<Int>) {
    val millis = if (photo.dateTaken > 0) photo.dateTaken else photo.sortTime
    val date = remember(millis) { dayTitle(millis) }
    val time = remember(millis) { formatTimeOnly(millis) }
    GlassSurface(
        backdrop = backdrop,
        redraw = redraw,
        modifier = Modifier.height(44.dp),
        shape = RoundedCornerShape(percent = 50),
        blurRadius = 16.dp,
        maskBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.86f), Color.White.copy(alpha = 0.68f))
        ),
        borderBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
        ),
        shadowElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                date,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
            )
            Text(
                time,
                fontSize = 10.sp,
                lineHeight = 11.sp,
                color = InkSecondary,
            )
        }
    }
}


@Composable
private fun LivePhotoPlayback(
    path: String,
    rotationDeg: Int,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var container by remember { mutableStateOf(IntSize.Zero) }
    var videoW by remember(path) { mutableIntStateOf(0) }
    var videoH by remember(path) { mutableIntStateOf(0) }
    var ready by remember(path) { mutableStateOf(false) }
    val density = LocalDensity.current
    val angle by animateFloatAsState(
        targetValue = rotationDeg.toFloat(),
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "liveRotateAngle",
    )
    val frameAlpha by animateFloatAsState(
        targetValue = if (ready) 1f else 0f,
        animationSpec = tween(180),
        label = "liveFrameFade",
    )
    val sideways = ((rotationDeg / 90) % 2) != 0
    val videoModifier = if (videoW > 0 && videoH > 0 && container.width > 0 && container.height > 0) {
        val dispW = if (sideways) videoH.toFloat() else videoW.toFloat()
        val dispH = if (sideways) videoW.toFloat() else videoH.toFloat()
        val scale = minOf(container.width.toFloat() / dispW, container.height.toFloat() / dispH)
        val w = (videoW * scale).toInt().coerceAtLeast(1)
        val h = (videoH * scale).toInt().coerceAtLeast(1)
        with(density) {
            Modifier
                .size(w.toDp(), h.toDp())
                .graphicsLayer {
                    rotationZ = angle
                    alpha = frameAlpha
                }
        }
    } else {
        Modifier.fillMaxSize().graphicsLayer { alpha = frameAlpha }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { container = it }
            .background(Color.Transparent)
            .pointerInput(path) {
                detectTapGestures { onFinished() }
            },
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            modifier = videoModifier,
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var player: MediaPlayer? = null
                        private var surface: Surface? = null

                        private fun releasePlayer() {
                            runCatching { player?.release() }
                            player = null
                            runCatching { surface?.release() }
                            surface = null
                        }

                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            releasePlayer()
                            runCatching {
                                val s = Surface(st)
                                val mp = MediaPlayer()
                                mp.setDataSource(path)
                                mp.setSurface(s)
                                mp.isLooping = false
                                mp.setOnVideoSizeChangedListener { _, vw, vh ->
                                    videoW = vw
                                    videoH = vh
                                }
                                mp.setOnPreparedListener { p ->
                                    videoW = p.videoWidth
                                    videoH = p.videoHeight
                                    p.start()
                                }
                                mp.setOnCompletionListener { onFinished() }
                                mp.setOnErrorListener { _, _, _ ->
                                    onFinished()
                                    true
                                }
                                mp.prepareAsync()
                                player = mp
                                surface = s
                            }.onFailure { onFinished() }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            releasePlayer()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                            if (!ready) ready = true
                        }
                    }
                }
            },
        )
    }
}
