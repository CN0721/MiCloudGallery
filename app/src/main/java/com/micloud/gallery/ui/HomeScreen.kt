package com.micloud.gallery.ui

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

    LaunchedEffect(state.tab) {
        if (selectionMode) exitSelection()
        if (tabPager.currentPage != state.tab) {
            tabPager.animateScrollToPage(state.tab)
        }
    }
    LaunchedEffect(tabPager.settledPage) {
        if (state.tab != tabPager.settledPage) {
            vm.setTab(tabPager.settledPage)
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

    val scrolling = gridState.isScrollInProgress || listState.isScrollInProgress
    LowApiBackdropUpdater(backdrop, scrolling)
    val redraw = remember { mutableStateOf(0) }
    LaunchedEffect(scrolling) {
        if (scrolling) {
            while (true) {
                withFrameNanos { redraw.value++ }
            }
        } else {
            while (true) {
                delay(750)
                redraw.value++
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backdropSource(backdrop)
                .background(Color.White)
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
                            onLoadMore = { vm.loadMoreOverview() },
                            onRetry = { vm.loadMoreOverview() },
                        )
                    }
                } else {
                    AlbumsList(
                        state = state,
                        vm = vm,
                        listState = listState,
                        topInset = topInset,
                        bottomPadding = bottomPad,
                        selectionMode = selectionMode,
                        selectedIds = selectedAlbums,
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
                onSelect = { vm.setTab(it) },
                redraw = redraw,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navBottom + 12.dp),
            )
        } else {
            SelectionTopBar(
                count = if (state.tab == 0) selectedPhotos.size else selectedAlbums.size,
                onCancel = { exitSelection() },
                backdrop = backdrop,
                redraw = redraw,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topInset + 8.dp),
            )
            SelectionActionBar(
                actions = if (state.tab == 0) {
                    listOf(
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
            onClosed = { filterMorphActive = false },
        )
    }

    if (showDeletePhotos) {
        val count = selectedPhotos.size
        ConfirmActionDialog(
            title = "删除所选 $count 项？",
            text = "将移入小米云相册回收站，可在小米云相册中恢复。",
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
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    var dragging by remember { mutableStateOf(false) }
    var capsuleVisible by remember { mutableStateOf(false) }
    var fastScrolling by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var targetIndex by remember { mutableIntStateOf(0) }
    var containerHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    // 仅当短时间快速滚动多个条目时才判定为“快速滑动”
    LaunchedEffect(gridState, visible) {
        if (!visible) {
            fastScrolling = false
            return@LaunchedEffect
        }
        var windowStart = 0L
        var windowStartIndex = 0
        var lastIndex = -1
        snapshotFlow {
            gridState.firstVisibleItemIndex to gridState.isScrollInProgress
        }.collect { (idx, scrolling) ->
            if (!scrolling) {
                fastScrolling = false
                windowStart = 0L
                lastIndex = -1
            } else if (idx != lastIndex) {
                val now = System.currentTimeMillis()
                if (windowStart == 0L || now - windowStart > 260L) {
                    windowStart = now
                    windowStartIndex = idx
                }
                val moved = kotlin.math.abs(idx - windowStartIndex)
                if (moved >= 4 || (moved >= 2 && now - windowStart <= 160L)) {
                    fastScrolling = true
                }
                lastIndex = idx
            }
        }
    }

    LaunchedEffect(gridState.isScrollInProgress, dragging, fastScrolling, visible) {
        when {
            !visible -> capsuleVisible = false
            dragging || (gridState.isScrollInProgress && fastScrolling) -> capsuleVisible = true
            else -> {
                delay(900)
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

    val scrollFraction = remember(entries.size) {
        derivedStateOf {
            val total = entries.size
            if (total <= 1) 0f
            else ((gridState.firstVisibleItemIndex - 1).coerceAtLeast(0) / (total - 1).toFloat())
                .coerceIn(0f, 1f)
        }
    }

    val dateText = if (entries.isEmpty()) "" else {
        val idx = targetIndex.coerceIn(0, entries.size - 1)
        when (val entry = entries[idx]) {
            is GridEntry.Day -> entry.title
            is GridEntry.Item -> dayTitle(photoSortTime(entry.photo, sortBy))
        }
    }

    Box(modifier.fillMaxSize().onSizeChanged { containerHeight = it.height }) {
        if (visible && entries.isNotEmpty() && (capsuleVisible || dragging)) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(42.dp)
                    .pointerInput(entries.size) {
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        detectVerticalDragGestures(
                            onDragStart = { pos ->
                                dragging = true
                                val f = (pos.y / h).coerceIn(0f, 1f)
                                dragFraction = f
                                targetIndex = (f * (entries.size - 1)).roundToInt()
                                    .coerceIn(0, entries.size - 1)
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                val f = (change.position.y / h).coerceIn(0f, 1f)
                                dragFraction = f
                                targetIndex = (f * (entries.size - 1)).roundToInt()
                                    .coerceIn(0, entries.size - 1)
                            },
                        )
                    },
                contentAlignment = Alignment.TopCenter,
            ) {
                val capHPx = with(density) { 64.dp.toPx() }
                val maxTop = (containerHeight.toFloat() - capHPx).coerceAtLeast(0f)
                GlassSurface(
                    backdrop = backdrop,
                    modifier = Modifier
                        .offset {
                            val f = if (dragging) dragFraction else scrollFraction.value
                            IntOffset(0, (f * maxTop).roundToInt())
                        }
                        .width(28.dp)
                        .height(64.dp),
                    shape = RoundedCornerShape(percent = 50),
                    blurRadius = 14.dp,
                    maskBrush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.90f), Color.White.copy(alpha = 0.78f))
                    ),
                    borderBrush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
                    ),
                    shadowElevation = 4.dp,
                    redraw = redraw,
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(vertical = 9.dp),
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lucide_chevron_up),
                            contentDescription = "向上快速滑动",
                            tint = InkSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_lucide_chevron_down),
                            contentDescription = "向下快速滑动",
                            tint = InkSecondary,
                            modifier = Modifier.size(13.dp),
                        )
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
                    val capHPx = with(density) { 64.dp.toPx() }
                    val maxTop = (containerHeight.toFloat() - capHPx).coerceAtLeast(0f)
                    val centerY = dragFraction * maxTop + capHPx / 2f
                    val yRaw = centerY - with(density) { 19.dp.toPx() }
                    val maxY = (containerHeight.toFloat() - with(density) { 60.dp.toPx() }).coerceAtLeast(0f)
                    IntOffset(0, yRaw.coerceIn(0f, maxY).roundToInt())
                }
                .padding(end = 48.dp),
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
                    .background(Color.White)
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
        else -> LazyColumn(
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumRow(
    album: Album,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cover = rememberRemoteImage(album.thumbnail, reqWidth = 180)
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
