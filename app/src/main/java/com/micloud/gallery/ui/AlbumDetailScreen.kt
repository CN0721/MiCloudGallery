package com.micloud.gallery.ui

import androidx.compose.foundation.layout.offset
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import com.micloud.gallery.data.Album
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import kotlinx.coroutines.delay

@Composable
fun AlbumDetailScreen(
    state: GalleryUiState,
    vm: GalleryViewModel,
    album: Album,
    gridState: LazyGridState,
) {
    var filterOpen by remember { mutableStateOf(false) }
    var filterMorphActive by remember { mutableStateOf(false) }
    var filterAnchor by remember { mutableStateOf<Rect?>(null) }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedPhotos by remember { mutableStateOf(setOf<String>()) }
    var showDelete by remember { mutableStateOf(false) }
    var pickerMode by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }

    fun exitSelection() {
        selectionMode = false
        selectedPhotos = emptySet()
    }

    BackHandler {
        if (selectionMode) exitSelection() else vm.closeAlbum()
    }

    val av = state.albumView?.takeIf { it.album.id == album.id }
    val detailAlbum = av?.album?.let { if (it.name.isBlank()) it.copy(name = album.name) else it } ?: album
    val density = LocalDensity.current
    val topInset = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val backdrop = rememberBackdropState()

    val ordered = remember(av?.photos, state.sortBy) {
        av?.photos?.let { sortPhotosForDisplay(it, state.sortBy) } ?: emptyList()
    }
    val entries = remember(ordered, state.sortBy, state.grouped) {
        buildGridEntries(ordered, state.sortBy, state.grouped)
    }

    val scrolling = gridState.isScrollInProgress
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

    fun togglePhoto(photo: com.micloud.gallery.data.Photo) {
        selectedPhotos = if (photo.id in selectedPhotos) selectedPhotos - photo.id else selectedPhotos + photo.id
    }

    Box(Modifier.fillMaxSize().background(PageBg)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backdropSource(backdrop, redraw)
                .background(PageBg)
        ) {
            when {
                av == null -> WhiteLoading("正在加载…")
                av.photos.isEmpty() && av.error != null -> WhiteError(
                    message = av.error,
                    onRetry = { vm.reloadAlbum() },
                )
                av.photos.isEmpty() && av.loading -> WhiteLoading("正在加载相册…")
                av.photos.isEmpty() -> WhiteEmpty("这个相册里还没有照片")
                else -> PhotoGrid(
                    entries = entries,
                    gridState = gridState,
                    topSpacer = topInset + 74.dp,
                    bottomPadding = if (selectionMode) navBottom + 100.dp else navBottom + 30.dp,
                    loading = av.loading,
                    error = av.error,
                    end = av.end,
                    selectionMode = selectionMode,
                    selectedIds = selectedPhotos,
                    onPhotoClick = { photo ->
                        if (selectionMode) {
                            togglePhoto(photo)
                        } else {
                            val index = ordered.indexOfFirst { it.id == photo.id }
                            if (index >= 0) vm.openViewer(ordered, index, Screen.AlbumDetail(detailAlbum))
                        }
                    },
                    onPhotoLongClick = { photo ->
                        if (!selectionMode) {
                            selectionMode = true
                            selectedPhotos = setOf(photo.id)
                        } else {
                            togglePhoto(photo)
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
                    onLoadMore = { vm.loadMoreAlbum() },
                    onRetry = { vm.loadMoreAlbum() },
                )
            }
        }

        if (!selectionMode) {
            TopGlassFade(
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth().height(130.dp + topInset).offset(y = -topInset),
                blurRadius = 14.dp,
                redraw = redraw,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topInset + 8.dp, start = 14.dp, end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderIconButton(onClick = { vm.closeAlbum() }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_arrow_left),
                        contentDescription = "返回",
                        tint = Ink,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !selectionMode) {
                            renameText = albumDisplayName(detailAlbum)
                            editingName = true
                        }
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        albumDisplayName(detailAlbum),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${detailAlbum.mediaCount} 项",
                        fontSize = 12.sp,
                        color = InkSecondary,
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (!filterMorphActive) {
                    Box(Modifier.onGloballyPositioned { filterAnchor = it.boundsInRoot() }) {
                        HeaderIconButton(onClick = {
                            filterMorphActive = true
                            filterOpen = true
                        }) {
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
            }
        } else {
            val selTotal = state.albumView?.photos?.size ?: 0
            SelectionTopBar(
                count = selectedPhotos.size,
                total = selTotal,
                allSelected = selTotal > 0 && selectedPhotos.size >= selTotal,
                onSelectAll = {
                    val all = state.albumView?.photos?.map { it.id }?.toSet() ?: emptySet()
                    selectedPhotos = if (selectedPhotos.size >= all.size && all.isNotEmpty()) emptySet() else all
                },
                onCancel = { exitSelection() },
                backdrop = backdrop,
                redraw = redraw,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topInset + 8.dp, start = 16.dp, end = 16.dp).fillMaxWidth(),
            )
            SelectionActionBar(
                actions = listOf(
                    SelectionAction("download", R.drawable.ic_lucide_download, "下载"),
                    SelectionAction("delete", R.drawable.ic_lucide_trash, "删除"),
                    SelectionAction("move", R.drawable.ic_lucide_move, "移动"),
                    SelectionAction("copy", R.drawable.ic_lucide_copy, "复制"),
                ),
                backdrop = backdrop,
                redraw = redraw,
                navBottom = navBottom,
                enabled = !state.batchBusy && selectedPhotos.isNotEmpty(),
                onClick = { key ->
                    when (key) {
                        "download" -> {
                            val list = ordered.filter { it.id in selectedPhotos }
                            exitSelection()
                            vm.batchDownloadPhotos(list)
                        }
                        "delete" -> showDelete = true
                        "move", "copy" -> {
                            pickerMode = key
                            vm.loadAlbumsForPicker()
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    FilterMorphOverlay(
        expanded = filterOpen,
        active = filterMorphActive,
        anchor = filterAnchor,
        rightExtension = 0.dp,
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

    // 内联编辑相册名：整页压暗，名称处变为带阴影的圆角输入框
    if (editingName) {
        val focusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            runCatching { focusRequester.requestFocus() }
        }
        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { editingName = false }
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topInset + 4.dp, start = 56.dp, end = 56.dp)
                    .fillMaxWidth()
                    .shadow(
                        elevation = 14.dp,
                        shape = RoundedCornerShape(14.dp),
                        clip = false,
                        ambientColor = Color(0x33000000),
                        spotColor = Color(0x55000000),
                    )
                    .clip(RoundedCornerShape(14.dp))
                    .background(PageBg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {}
                    .padding(horizontal = 16.dp, vertical = 13.dp)
            ) {
                BasicTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink),
                    cursorBrush = SolidColor(Ink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        val name = renameText.trim()
                        editingName = false
                        if (name.isNotEmpty() && name != albumDisplayName(detailAlbum)) {
                            vm.renameAlbum(detailAlbum, name)
                        }
                    }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
            }
        }
    }

    if (showDelete) {
        ConfirmActionDialog(
            title = "删除所选 ${selectedPhotos.size} 项？",
            text = "将移入小米云相册回收站，可在设置 → 回收站或小米云相册中恢复。",
            confirmLabel = "删除",
            onConfirm = {
                val list = ordered.filter { it.id in selectedPhotos }
                showDelete = false
                exitSelection()
                vm.batchDeletePhotos(list)
            },
            onDismiss = { showDelete = false },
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
            onPick = { target ->
                val list = ordered.filter { it.id in selectedPhotos }
                pickerMode = null
                exitSelection()
                if (mode == "move") vm.batchMovePhotos(list, target.id) else vm.batchCopyPhotos(list, target.id)
            },
        )
    }
}
