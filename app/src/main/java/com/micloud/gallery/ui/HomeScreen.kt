package com.micloud.gallery.ui

import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import com.micloud.gallery.data.Album
import com.micloud.gallery.data.SortBy
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    state: GalleryUiState,
    vm: GalleryViewModel,
    gridState: LazyGridState,
    listState: LazyListState,
) {
    var filterOpen by remember { mutableStateOf(false) }
    var filterMorphActive by remember { mutableStateOf(false) }
    var filterAnchor by remember { mutableStateOf<Rect?>(null) }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedPhotos by remember { mutableStateOf(setOf<String>()) }
    var selectedAlbums by remember { mutableStateOf(setOf<String>()) }
    var albumAtTop by remember { mutableStateOf(true) }
    var albumListIdle by remember { mutableStateOf(true) }
    var showDeletePhotos by remember { mutableStateOf(false) }
    var showDeleteAlbums by remember { mutableStateOf(false) }
    var pickerMode by remember { mutableStateOf<String?>(null) }

    fun exitSelection() {
        selectionMode = false
        selectedPhotos = emptySet()
        selectedAlbums = emptySet()
    }

    val density = LocalDensity.current
    val topInset = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPad = navBottom + 96.dp

    val backdrop = rememberBackdropState()
    val tabPager = rememberPagerState(initialPage = state.tab, pageCount = { 2 })

    BackHandler(enabled = selectionMode) { exitSelection() }

    var tabNavToken by remember { mutableIntStateOf(0) }
    val currentTab by rememberUpdatedState(state.tab)
    val scope = rememberCoroutineScope()

    // 点击底栏：显式发起程序化滚动；页面滑动停稳只同步状态，绝不反向触发动画
    fun selectTabFromNav(idx: Int) {
        if (selectionMode) exitSelection()
        val needsScroll = tabPager.currentPage != idx || tabPager.isScrollInProgress
        if (!needsScroll) {
            if (state.tab != idx) vm.setTab(idx)
            return
        }
        val token = ++tabNavToken
        if (state.tab != idx) vm.setTab(idx)
        scope.launch {
            try {
                tabPager.animateScrollToPage(
                    idx,
                    animationSpec = tween(280, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
                )
            } finally {
                if (tabNavToken == token) tabNavToken = 0
            }
        }
    }

    LaunchedEffect(tabPager) {
        snapshotFlow { tabPager.settledPage }.collect { page ->
            if (tabNavToken == 0 && currentTab != page) {
                vm.setTab(page)
            }
        }
    }

    val orderedPhotos = remember(state.photos, state.sortBy) {
        sortPhotosForDisplay(state.photos, state.sortBy)
    }
    val entries = remember(orderedPhotos, state.sortBy, state.grouped) {
        buildGridEntries(orderedPhotos, state.sortBy, state.grouped)
    }

    val collapseDistancePx = with(density) { 58.dp.toPx() }
    val fraction by remember(state.tab) {
        derivedStateOf {
            if (state.tab == 0) {
                collapseFraction(
                    gridState.firstVisibleItemIndex,
                    gridState.firstVisibleItemScrollOffset,
                    collapseDistancePx,
                )
            } else {
                collapseFraction(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                    collapseDistancePx,
                )
            }
        }
    }

    val scrolling = gridState.isScrollInProgress || listState.isScrollInProgress || tabPager.isScrollInProgress
    LowApiBackdropUpdater(backdrop, scrolling)
    val redraw = remember { mutableStateOf(0) }
    LaunchedEffect(scrolling) {
        if (scrolling) {
            var frame = 0
            while (true) {
                withFrameNanos {
                    frame++
                    if (frame % 3 == 0) redraw.value++
                }
            }
        } else {
            while (true) {
                delay(750)
                redraw.value++
            }
        }
    }

    Box(Modifier.fillMaxSize().background(PageBg)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backdropSource(backdrop, redraw)
                .background(PageBg)
        ) {
            HorizontalPager(
                state = tabPager,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = !filterOpen && !selectionMode,
            ) { tab ->
                if (tab == 0) {
                    when {
                        state.photos.isEmpty() && state.photosError != null -> WhiteError(
                            message = state.photosError,
                            onRetry = { vm.refresh() },
                        )
                        state.photos.isEmpty() && state.photosLoading -> WhiteLoading(
                            "正在加载云相册…\n接口有频率限制，请稍候"
                        )
                        state.photos.isEmpty() -> WhiteEmpty("云相册里还没有照片")
                        else -> PhotoGrid(
                            entries = entries,
                            gridState = gridState,
                            topSpacer = topInset + 112.dp,
                            bottomPadding = bottomPad,
                            loading = state.photosLoading,
                            error = state.photosError,
                            end = state.photosEnd,
                            selectionMode = selectionMode,
                            selectedIds = selectedPhotos,
                            onPhotoClick = { photo ->
                                if (selectionMode) {
                                    selectedPhotos = if (photo.id in selectedPhotos) {
                                        selectedPhotos - photo.id
                                    } else {
                                        selectedPhotos + photo.id
                                    }
                                } else {
                                    val index = orderedPhotos.indexOfFirst { it.id == photo.id }
                                    if (index >= 0) vm.openViewer(orderedPhotos, index, Screen.Home)
                                }
                            },
                            onPhotoLongClick = { photo ->
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedAlbums = emptySet()
                                    selectedPhotos = setOf(photo.id)
                                } else {
                                    selectedPhotos = if (photo.id in selectedPhotos) {
                                        selectedPhotos - photo.id
                                    } else {
                                        selectedPhotos + photo.id
                                    }
                                }
                            },
                            onToggleDaySelection = { ids ->
                                val set = ids.toSet()
                                selectedPhotos = if (set.isNotEmpty() && set.all { it in selectedPhotos }) {
                                    selectedPhotos - set
                                } else {
                                    selectedPhotos + set
                                }
                            },
                            onLoadMore = { vm.loadMoreOverview() },
                            onRetry = { vm.loadMoreOverview() },
                        )
                    }
                } else {
                    PrivateAlbumPull(
                        enabled = !selectionMode && state.albumsLoaded && state.albums.isNotEmpty(),
                        atTop = albumAtTop,
                        listIdle = albumListIdle,
                        topInset = topInset,
                        onOpen = { vm.openPrivateAlbum() },
                    ) {
                        AlbumsList(
                            state = state,
                            vm = vm,
                            listState = listState,
                            topInset = topInset,
                            bottomPadding = bottomPad,
                            selectionMode = selectionMode,
                            selectedIds = selectedAlbums,
                            onScrollStateChanged = { top, idle ->
                                albumAtTop = top
                                albumListIdle = idle
                            },
                            onAlbumClick = { album ->
                                if (selectionMode) {
                                    selectedAlbums = if (album.id in selectedAlbums) {
                                        selectedAlbums - album.id
                                    } else {
                                        selectedAlbums + album.id
                                    }
                                } else {
                                    vm.openAlbum(album)
                                }
                            },
                            onAlbumLongClick = { album ->
                                if (!selectionMode) {
                                    selectionMode = true
                                    selectedPhotos = emptySet()
                                    selectedAlbums = setOf(album.id)
                                } else {
                                    selectedAlbums = if (album.id in selectedAlbums) {
                                        selectedAlbums - album.id
                                    } else {
                                        selectedAlbums + album.id
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        if (!selectionMode) {
            CollapsingHeader(
                backdrop = backdrop,
                title = if (state.tab == 0) "照片" else "相册",
                fraction = fraction,
                topInset = topInset,
                redraw = redraw,
                showFilter = !filterMorphActive,
                onFilterBounds = { filterAnchor = it },
                onFilter = {
                    filterMorphActive = true
                    filterOpen = true
                },
                onSettings = { vm.navigate(Screen.Settings) },
            )

            FloatingNav(
                backdrop = backdrop,
                selected = state.tab,
                onSelect = { selectTabFromNav(it) },
                redraw = redraw,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + 12.dp),
            )
        } else {
            val allIds = if (state.tab == 0) orderedPhotos.map { it.id }.toSet() else state.albums.map { it.id }.toSet()
            val selIds = if (state.tab == 0) selectedPhotos else selectedAlbums
            SelectionTopBar(
                count = selIds.size,
                total = allIds.size,
                allSelected = allIds.isNotEmpty() && selIds.size >= allIds.size,
                onSelectAll = {
                    if (allIds.isNotEmpty() && selIds.size >= allIds.size) {
                        if (state.tab == 0) selectedPhotos = emptySet() else selectedAlbums = emptySet()
                    } else {
                        if (state.tab == 0) selectedPhotos = allIds else selectedAlbums = allIds
                    }
                },
                onCancel = { exitSelection() },
                backdrop = backdrop,
                redraw = redraw,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topInset + 8.dp, start = 16.dp, end = 16.dp).fillMaxWidth(),
            )
            SelectionActionBar(
                actions = if (state.tab == 0) {
                    listOf(
                        SelectionAction("download", R.drawable.ic_lucide_download, "下载"),
                        SelectionAction("delete", R.drawable.ic_lucide_trash, "删除"),
                        SelectionAction("move", R.drawable.ic_lucide_move, "移动"),
                        SelectionAction("copy", R.drawable.ic_lucide_copy, "复制"),
                    )
                } else {
                    listOf(SelectionAction("delete", R.drawable.ic_lucide_trash, "删除"))
                },
                backdrop = backdrop,
                redraw = redraw,
                navBottom = navBottom,
                enabled = !state.batchBusy &&
                    (if (state.tab == 0) selectedPhotos.isNotEmpty() else selectedAlbums.isNotEmpty()),
                onClick = { key ->
                    if (state.tab == 0) {
                        when (key) {
                            "download" -> {
                                val list = orderedPhotos.filter { it.id in selectedPhotos }
                                exitSelection()
                                vm.batchDownloadPhotos(list)
                            }
                            "delete" -> showDeletePhotos = true
                            "move", "copy" -> {
                                pickerMode = key
                                vm.loadAlbumsForPicker()
                            }
                        }
                    } else {
                        if (key == "delete") showDeleteAlbums = true
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        PhotoGridScrubber(
            entries = entries,
            sortBy = state.sortBy,
            gridState = gridState,
            backdrop = backdrop,
            redraw = redraw,
            topBound = topInset + 58.dp,
            bottomBound = navBottom + 76.dp,
            visible = state.tab == 0 && !selectionMode && !filterOpen,
            modifier = Modifier.matchParentSize(),
        )

        FilterMorphOverlay(
            expanded = filterOpen,
            active = filterMorphActive,
            anchor = filterAnchor,
            rightExtension = 46.dp,
            backdrop = backdrop,
            redraw = redraw,
            state = state,
            onDismiss = { filterOpen = false },
            onSortBy = {
                vm.setSortBy(it)
                filterOpen = false
            },
            onGrouped = {
                vm.setGrouped(it)
                filterOpen = false
            },
            onAlbumLayout = {
                vm.setAlbumLayout(it)
                filterOpen = false
            },
            showAlbumLayout = state.tab == 1,
            anchorBackgroundAlpha = ((fraction - 0.22f) / 0.45f).coerceIn(0f, 1f),
            onClosed = { filterMorphActive = false },
        )
    }

    if (showDeletePhotos) {
        val count = selectedPhotos.size
        ConfirmActionDialog(
            title = "删除所选 $count 项？",
            text = "将移入小米云相册回收站，可在设置 → 回收站或小米云相册中恢复。",
            confirmLabel = "删除",
            onConfirm = {
                val list = orderedPhotos.filter { it.id in selectedPhotos }
                showDeletePhotos = false
                exitSelection()
                vm.batchDeletePhotos(list)
            },
            onDismiss = { showDeletePhotos = false },
        )
    }

    if (showDeleteAlbums) {
        val count = selectedAlbums.size
        ConfirmActionDialog(
            title = "删除所选 $count 个相册？",
            text = "只能删除空相册；含有照片的相册会删除失败，需要先移走或删除其中的照片。",
            confirmLabel = "删除",
            onConfirm = {
                val list = state.albums.filter { it.id in selectedAlbums }
                showDeleteAlbums = false
                exitSelection()
                vm.deleteAlbums(list)
            },
            onDismiss = { showDeleteAlbums = false },
        )
    }

    val mode = pickerMode
    if (mode != null) {
        AlbumPickerDialog(
            title = if (mode == "move") "移动到相册" else "复制到相册",
            albums = state.albums,
            loading = state.albumsLoading,
            error = state.albumsError,
            onRetry = { vm.retryAlbums() },
            onDismiss = { pickerMode = null },
            onPick = { album ->
                val list = orderedPhotos.filter { it.id in selectedPhotos }
                pickerMode = null
                exitSelection()
                if (mode == "move") vm.batchMovePhotos(list, album.id) else vm.batchCopyPhotos(list, album.id)
            },
        )
    }
}

@Composable
private fun PhotoGridScrubber(
    entries: List<GridEntry>,
    sortBy: SortBy,
    gridState: LazyGridState,
    backdrop: BackdropState,
    redraw: State<Int>,
    topBound: Dp,
    bottomBound: Dp,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var capsuleVisible by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var targetIndex by remember { mutableIntStateOf(0) }
    var containerHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val view = LocalView.current

    LaunchedEffect(gridState.isScrollInProgress, dragging, visible) {
        when {
            !visible -> capsuleVisible = false
            dragging -> capsuleVisible = true
            gridState.isScrollInProgress -> capsuleVisible = true
            else -> {
                delay(650)
                capsuleVisible = false
            }
        }
    }

    LaunchedEffect(targetIndex, dragging) {
        if (dragging && entries.isNotEmpty()) {
            val itemIndex = (targetIndex + 1).coerceIn(1, entries.size)
            runCatching { gridState.scrollToItem(itemIndex) }
        }
    }

    // 连续滚动进度：首项索引 + 当前项内像素偏移，按照片格高度折算
    val scrollFraction = remember(entries.size, gridState) {
        derivedStateOf {
            val total = entries.size
            if (total <= 1) {
                0f
            } else {
                val info = gridState.layoutInfo
                val cellH = (info.visibleItemsInfo.maxOfOrNull { it.size.height } ?: 1).coerceAtLeast(1)
                val idx = (gridState.firstVisibleItemIndex - 1).coerceAtLeast(0)
                val frac = idx + gridState.firstVisibleItemScrollOffset.toFloat() / cellH
                (frac / (total - 1).toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    val dateText = if (entries.isEmpty()) "" else {
        val idx = targetIndex.coerceIn(0, entries.size - 1)
        when (val entry = entries[idx]) {
            is GridEntry.Day -> entry.title
            is GridEntry.Item -> dayTitle(photoSortTime(entry.photo, sortBy))
        }
    }

    val capH = 52.dp
    val capHPx = with(density) { capH.toPx() }
    val topPx = with(density) { topBound.toPx() }
    val bottomPx = with(density) { bottomBound.toPx() }
    val trackH = (containerHeight.toFloat() - topPx - bottomPx).coerceAtLeast(capHPx + 1f)
    val maxLocalTop = (trackH - capHPx).coerceAtLeast(1f)

    Box(modifier.fillMaxSize().onSizeChanged { containerHeight = it.height }) {
        if (visible && entries.isNotEmpty()) {
            val dragModifier = if (capsuleVisible || dragging) {
                Modifier.pointerInput(entries.size, topBound, bottomBound, containerHeight) {
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val maxTop = (h - capHPx).coerceAtLeast(1f)
                    fun fractionAt(y: Float): Float = ((y - capHPx / 2f) / maxTop).coerceIn(0f, 1f)
                    detectVerticalDragGestures(
                        onDragStart = { pos ->
                            dragging = true
                            Haptics.perform(view, strong = true)
                            val f = fractionAt(pos.y)
                            dragFraction = f
                            targetIndex = (f * (entries.size - 1)).roundToInt().coerceIn(0, entries.size - 1)
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val f = fractionAt(change.position.y)
                            dragFraction = f
                            targetIndex = (f * (entries.size - 1)).roundToInt().coerceIn(0, entries.size - 1)
                        },
                    )
                }
            } else Modifier
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = topBound, bottom = bottomBound)
                    .fillMaxHeight()
                    .width(40.dp)
                    .then(dragModifier),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (capsuleVisible || dragging) {
                    val f = if (dragging) dragFraction else scrollFraction.value
                    val capShape = RoundedCornerShape(percent = 50)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(0, (f * maxLocalTop).roundToInt()) }
                            .width(24.dp)
                            .height(capH)
                            .shadow(3.dp, capShape, clip = false, ambientColor = Color(0x1A000000), spotColor = Color(0x26000000))
                            .clip(capShape)
                            .background(if (com.micloud.gallery.ui.theme.AppTheme.dark) Color(0xE823262F) else Color(0xF2FFFFFF))
                            .border(
                                1.dp,
                                if (com.micloud.gallery.ui.theme.AppTheme.dark) Color.White.copy(alpha = 0.14f)
                                else Color(0xFFE3E4E9),
                                capShape,
                            )
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_chevron_up),
                                contentDescription = "向上快速滑动",
                                tint = InkSecondary,
                                modifier = Modifier.size(11.dp),
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_chevron_down),
                                contentDescription = "向下快速滑动",
                                tint = InkSecondary,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = dragging && visible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset {
                    val centerY = topPx + dragFraction * maxLocalTop + capHPx / 2f
                    val yRaw = centerY - with(density) { 18.dp.toPx() }
                    val minY = topPx.coerceAtLeast(0f)
                    val maxY = (topPx + trackH - with(density) { 36.dp.toPx() }).coerceAtLeast(minY)
                    IntOffset(0, yRaw.coerceIn(minY, maxY).roundToInt())
                }
                .padding(end = 42.dp),
        ) {
            Box(
                modifier = Modifier
                    .shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(10.dp),
                        clip = false,
                        ambientColor = Color(0x22000000),
                        spotColor = Color(0x33000000),
                    )
                    .clip(RoundedCornerShape(10.dp))
                    .background(DialogBg)
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Text(
                    dateText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AlbumsList(
    state: GalleryUiState,
    vm: GalleryViewModel,
    listState: LazyListState,
    topInset: Dp,
    bottomPadding: Dp,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onScrollStateChanged: (Boolean, Boolean) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onAlbumLongClick: (Album) -> Unit,
) {
    when {
        state.albums.isEmpty() && state.albumsError != null -> WhiteError(
            message = state.albumsError,
            onRetry = { vm.retryAlbums() },
        )
        state.albums.isEmpty() && (state.albumsLoading || !state.albumsLoaded) -> WhiteLoading(
            "正在加载相册…\n接口有频率限制，请稍候"
        )
        state.albums.isEmpty() -> WhiteEmpty("云相册里还没有相册")
        else -> AnimatedContent(
            targetState = state.albumLayout,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(initialScale = 0.97f, animationSpec = tween(220))) togetherWith
                    fadeOut(tween(140))
            },
            label = "albumLayoutSwitch",
            modifier = Modifier.fillMaxSize(),
        ) { layout ->
            when (layout) {
                "compact" -> {
                    val gridState = rememberLazyGridState()
                    val atTop by remember(gridState) {
                        derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0 }
                    }
                    val idle by remember(gridState) { derivedStateOf { !gridState.isScrollInProgress } }
                    LaunchedEffect(atTop, idle) { onScrollStateChanged(atTop, idle) }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = bottomPadding),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(topInset + 112.dp)) }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("${state.albums.size} 个相册", fontSize = 13.sp, color = InkSecondary, modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                        }
                        gridItems(state.albums, key = { it.id }) { album ->
                            AlbumCompactCell(
                                album = album,
                                selected = album.id in selectedIds,
                                selectionMode = selectionMode,
                                onClick = { onAlbumClick(album) },
                                onLongClick = { onAlbumLongClick(album) },
                            )
                        }
                    }
                }
                "banner" -> {
                    val atTop by remember(listState) {
                        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
                    }
                    val idle by remember(listState) { derivedStateOf { !listState.isScrollInProgress } }
                    LaunchedEffect(atTop, idle) { onScrollStateChanged(atTop, idle) }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomPadding),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    ) {
                        item { Spacer(Modifier.height(topInset + 112.dp)) }
                        item {
                            Text("${state.albums.size} 个相册", fontSize = 13.sp, color = InkSecondary, modifier = Modifier.padding(start = 2.dp))
                        }
                        items(state.albums, key = { it.id }) { album ->
                            AlbumBannerCard(
                                album = album,
                                selected = album.id in selectedIds,
                                selectionMode = selectionMode,
                                onClick = { onAlbumClick(album) },
                                onLongClick = { onAlbumLongClick(album) },
                            )
                        }
                    }
                }
                "grid" -> {
                    val gridState = rememberLazyGridState()
                    val atTop by remember(gridState) {
                        derivedStateOf { gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0 }
                    }
                    val idle by remember(gridState) { derivedStateOf { !gridState.isScrollInProgress } }
                    LaunchedEffect(atTop, idle) { onScrollStateChanged(atTop, idle) }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomPadding),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) { Spacer(Modifier.height(topInset + 112.dp)) }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                "${state.albums.size} 个相册",
                                fontSize = 13.sp,
                                color = InkSecondary,
                                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                            )
                        }
                        gridItems(state.albums, key = { it.id }) { album ->
                            AlbumGridCard(
                                album = album,
                                selected = album.id in selectedIds,
                                selectionMode = selectionMode,
                                onClick = { onAlbumClick(album) },
                                onLongClick = { onAlbumLongClick(album) },
                            )
                        }
                    }
                }
                else -> {
                    val atTop by remember(listState) {
                        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
                    }
                    val idle by remember(listState) { derivedStateOf { !listState.isScrollInProgress } }
                    LaunchedEffect(atTop, idle) { onScrollStateChanged(atTop, idle) }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = bottomPadding),
                    ) {
                        item { Spacer(Modifier.height(topInset + 112.dp)) }
                        item {
                            Text(
                                "${state.albums.size} 个相册",
                                fontSize = 13.sp,
                                color = InkSecondary,
                                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp),
                            )
                        }
                        items(state.albums, key = { it.id }) { album ->
                            AlbumRow(
                                album = album,
                                selected = album.id in selectedIds,
                                selectionMode = selectionMode,
                                onClick = { onAlbumClick(album) },
                                onLongClick = { onAlbumLongClick(album) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumCompactCell(
    album: Album,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cover = rememberRemoteImage(album.thumbnail, reqWidth = 240, cacheKey = "album:${album.id}")
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selectionMode && selected) 0.93f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 680f),
        label = "albumCompactScale",
    )
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceGray)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (cover != null) {
            Image(bitmap = cover, contentDescription = albumDisplayName(album), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(44.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))))
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = 8.dp, bottom = 6.dp)) {
            Text(albumDisplayName(album), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${album.mediaCount} 项", fontSize = 10.sp, color = Color.White.copy(alpha = 0.82f))
        }
        if (selectionMode) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (selected) 0.22f else 0.06f)))
            val ring = RoundedCornerShape(percent = 50)
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp).clip(ring)
                    .background(if (selected) Color(0xFF3F6DF2) else Color.Black.copy(alpha = 0.18f))
                    .border(1.5.dp, if (selected) Color.White else Color.White.copy(alpha = 0.85f), ring),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(painterResource(R.drawable.ic_lucide_check), null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumBannerCard(
    album: Album,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cover = rememberRemoteImage(album.thumbnail, reqWidth = 720, cacheKey = "album:${album.id}")
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selectionMode && selected) 0.95f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 680f),
        label = "albumBannerScale",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(2.35f)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceGray)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (cover != null) {
            Image(bitmap = cover, contentDescription = albumDisplayName(album), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(90.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))))
        )
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
            Text(albumDisplayName(album), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${album.mediaCount} 项", fontSize = 12.sp, color = Color.White.copy(alpha = 0.84f))
        }
        if (selectionMode) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (selected) 0.22f else 0.06f)))
            val ring = RoundedCornerShape(percent = 50)
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(22.dp).clip(ring)
                    .background(if (selected) Color(0xFF3F6DF2) else Color.Black.copy(alpha = 0.18f))
                    .border(1.5.dp, if (selected) Color.White else Color.White.copy(alpha = 0.85f), ring),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(painterResource(R.drawable.ic_lucide_check), null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumGridCard(
    album: Album,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cover = rememberRemoteImage(album.thumbnail, reqWidth = 420, cacheKey = "album:${album.id}")
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selectionMode && selected) 0.94f else 1f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.72f, stiffness = 680f),
        label = "albumCardScale",
    )
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceGray)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (cover != null) {
            Image(
                bitmap = cover,
                contentDescription = albumDisplayName(album),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(70.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                    )
                ),
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
        ) {
            Text(
                albumDisplayName(album),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${album.mediaCount} 项",
                fontSize = 11.5.sp,
                color = Color.White.copy(alpha = 0.82f),
            )
        }
        if (selectionMode) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (selected) 0.22f else 0.06f)))
            val ring = RoundedCornerShape(percent = 50)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(22.dp)
                    .clip(ring)
                    .background(if (selected) Color(0xFF3F6DF2) else Color.Black.copy(alpha = 0.18f))
                    .border(1.5.dp, if (selected) Color.White else Color.White.copy(alpha = 0.85f), ring),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_check),
                        contentDescription = "已选",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumRow(
    album: Album,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cover = rememberRemoteImage(album.thumbnail, reqWidth = 180, cacheKey = "album:${album.id}")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceGray),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = albumDisplayName(album),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    albumDisplayName(album).take(1),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkTertiary,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                albumDisplayName(album),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "${album.mediaCount} 项",
                fontSize = 13.sp,
                color = InkSecondary,
            )
        }
        if (selectionMode) {
            val ring = RoundedCornerShape(percent = 50)
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(ring)
                    .background(if (selected) Color(0xFF3B82F6) else Color.Transparent)
                    .border(1.5.dp, if (selected) Color(0xFF3B82F6) else Color(0xFFC7C7CC), ring),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_check),
                        contentDescription = "已选",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_lucide_chevron_right),
                contentDescription = null,
                tint = Color(0xFFC4C4CA),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

