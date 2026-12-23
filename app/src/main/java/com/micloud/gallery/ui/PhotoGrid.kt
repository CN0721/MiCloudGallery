package com.micloud.gallery.ui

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
import androidx.compose.ui.graphics.Color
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
    data class Day(val title: String, val count: Int) : GridEntry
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
    if (!grouped) return photos.map { GridEntry.Item(it) }
    val fmt = SimpleDateFormat("yyyyMMdd", Locale.CHINA)
    fun keyOf(t: Long): String = fmt.format(Date(t))
    val out = ArrayList<GridEntry>(photos.size + 16)
    var i = 0
    while (i < photos.size) {
        val firstTime = photoSortTime(photos[i], sortBy)
        val key = keyOf(firstTime)
        var j = i + 1
        while (j < photos.size && keyOf(photoSortTime(photos[j], sortBy)) == key) j++
        out.add(GridEntry.Day(dayTitle(firstTime), j - i))
        for (k in i until j) out.add(GridEntry.Item(photos[k]))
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
                is GridEntry.Day -> DayHeader(entry, itemModifier)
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
private fun DayHeader(entry: GridEntry.Day, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            entry.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = Ink,
        )
        Spacer(Modifier.width(7.dp))
        Text(
            "${entry.count} 项",
            fontSize = 12.sp,
            color = InkTertiary,
            modifier = Modifier.padding(bottom = 1.dp),
        )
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
    val image = rememberRemoteImage(photo.thumbnail, reqWidth = 320)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFFF3F3F5))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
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
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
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
                    color = Ink,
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
                    .padding(5.dp)
                    .size(20.dp)
                    .clip(ring)
                    .background(if (selected) Color(0xFF3B82F6) else Color.Black.copy(alpha = 0.28f))
                    .border(1.5.dp, Color.White, ring),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_check),
                        contentDescription = "已选",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}
