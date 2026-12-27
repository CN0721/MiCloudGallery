package com.micloud.gallery.ui

import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import com.micloud.gallery.data.Photo
import com.micloud.gallery.data.SortBy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface GridEntry {
    data class Day(val title: String, val count: Int, val ids: List<String> = emptyList()) : GridEntry
    data class Item(val photo: Photo) : GridEntry
}

fun photoSortTime(photo: Photo, sortBy: SortBy): Long =
    if (sortBy == SortBy.TAKEN) {
        if (photo.dateTaken > 0) photo.dateTaken else photo.sortTime
    } else {
        photo.sortTime
    }

fun sortPhotosForDisplay(photos: List<Photo>, sortBy: SortBy): List<Photo> =
    photos.sortedWith(
        compareByDescending<Photo> { photoSortTime(it, sortBy) }
            .thenByDescending { it.sortTime }
            .thenByDescending { it.id }
    )

fun buildGridEntries(photos: List<Photo>, sortBy: SortBy, grouped: Boolean): List<GridEntry> {
    val unique = if (photos.size < 2) photos else photos.distinctBy { it.id }
    if (!grouped) return unique.map { GridEntry.Item(it) }
    val fmt = SimpleDateFormat("yyyyMMdd", Locale.CHINA)
    fun keyOf(t: Long): String = fmt.format(Date(t))
    val out = ArrayList<GridEntry>(unique.size + 16)
    var i = 0
    while (i < unique.size) {
        val firstTime = photoSortTime(unique[i], sortBy)
        val key = keyOf(firstTime)
        var j = i + 1
        while (j < unique.size && keyOf(photoSortTime(unique[j], sortBy)) == key) j++
        out.add(GridEntry.Day(dayTitle(firstTime), j - i, unique.subList(i, j).map { it.id }))
        for (k in i until j) out.add(GridEntry.Item(unique[k]))
        i = j
    }
    return out
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoGrid(
    entries: List<GridEntry>,
    gridState: LazyGridState,
    topSpacer: Dp,
    bottomPadding: Dp,
    loading: Boolean,
    error: String?,
    end: Boolean,
    onPhotoClick: (Photo) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    onPhotoLongClick: (Photo) -> Unit = {},
    onToggleDaySelection: (List<String>) -> Unit = {},
) {
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 8
        }
    }
    LaunchedEffect(nearEnd, entries.size, loading, end, error) {
        if (nearEnd && !loading && !end && error == null) onLoadMore()
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 2.dp, end = 2.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(Modifier.height(topSpacer))
        }
        items(
            items = entries,
            key = { entry ->
                when (entry) {
                    is GridEntry.Day -> "day_${entry.title}"
                    is GridEntry.Item -> "p_${entry.photo.id}"
                }
            },
            span = { entry ->
                when (entry) {
                    is GridEntry.Day -> GridItemSpan(maxLineSpan)
                    is GridEntry.Item -> GridItemSpan(1)
                }
            },
        ) { entry ->
            val itemModifier = Modifier.animateItem(
                fadeInSpec = tween(220),
                placementSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
                fadeOutSpec = tween(160),
            )
            when (entry) {
                is GridEntry.Day -> {
                    val allSelected = entry.ids.isNotEmpty() && entry.ids.all { it in selectedIds }
                    DayHeader(
                        entry = entry,
                        selectionMode = selectionMode,
                        allSelected = allSelected,
                        onToggleDay = { onToggleDaySelection(entry.ids) },
                        modifier = itemModifier,
                    )
                }
                is GridEntry.Item -> PhotoCell(
                    photo = entry.photo,
                    selected = entry.photo.id in selectedIds,
                    selectionMode = selectionMode,
                    modifier = itemModifier,
                    onClick = { onPhotoClick(entry.photo) },
                    onLongClick = { onPhotoLongClick(entry.photo) },
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            GridFooter(loading = loading, error = error, end = end, onRetry = onRetry)
        }
    }
}

@Composable
private fun DayHeader(
    entry: GridEntry.Day,
    selectionMode: Boolean,
    allSelected: Boolean,
    onToggleDay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 10.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            entry.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
        )
        Spacer(Modifier.weight(1f))
        if (selectionMode) {
            val view = LocalView.current
            Text(
                text = if (allSelected) "取消全选" else "全选",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF3F6DF2),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        Haptics.perform(view, strong = false)
                        onToggleDay()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun GridFooter(loading: Boolean, error: String?, end: Boolean, onRetry: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            loading -> CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
                color = Ink,
            )
            error != null -> TextButton(onClick = onRetry) {
                Text("加载失败，点击重试：$error", color = Color(0xFFE5484D), fontSize = 12.sp)
            }
            end -> Text("已加载全部", fontSize = 12.sp, color = InkTertiary)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoCell(
    photo: Photo,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val image = rememberRemoteImage(photo.thumbnail, reqWidth = 320, cacheKey = "thumb:${photo.id}")
    val view = LocalView.current
    val scale by animateFloatAsState(
        targetValue = if (selectionMode && selected) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 700f),
        label = "cellSelectScale",
    )
    val corner by animateFloatAsState(
        targetValue = if (selectionMode) 10f else 3f,
        animationSpec = tween(180),
        label = "cellSelectCorner",
    )
    var cellBounds by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(image, cellBounds, photo.id) {
        HeroTransition.rememberCell(photo.id, image, cellBounds)
    }
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner.dp))
            .background(SurfaceGray)
            .onGloballyPositioned { cellBounds = it.boundsInRoot() }
            .combinedClickable(
                onClick = {
                    if (selectionMode) Haptics.perform(view, strong = false)
                    if (!selectionMode && cellBounds.width > 0f) {
                        HeroTransition.startEnter(
                            id = photo.id,
                            bitmap = RemoteImage.cached(photo.bigThumbnail ?: "") ?: image,
                            from = cellBounds,
                        )
                    }
                    onClick()
                },
                onLongClick = {
                    Haptics.perform(view, strong = true)
                    onLongClick()
                },
            )
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (selectionMode && selected) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.24f)))
        }
        if (photo.looksLikeLivePhoto && !selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.Black.copy(alpha = 0.46f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text("实况", color = Color.White, fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
        if (photo.isVideo && photo.duration > 0) {
            val pill = RoundedCornerShape(percent = 50)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .clip(pill)
                    .background(Color.White.copy(alpha = 0.80f))
                    .border(1.dp, Color.White.copy(alpha = 0.92f), pill)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    formatDuration(photo.duration),
                    color = Color(0xFF17181C),
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        if (selectionMode) {
            val ring = RoundedCornerShape(percent = 50)
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .shadow(2.dp, ring)
                    .clip(ring)
                    .background(if (selected) Color(0xFF3F6DF2) else Color.Black.copy(alpha = 0.16f))
                    .border(1.5.dp, if (selected) Color.White else Color.White.copy(alpha = 0.82f), ring),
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
