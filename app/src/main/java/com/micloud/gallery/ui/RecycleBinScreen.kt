package com.micloud.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.data.TrashItem
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RecycleBinScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Settings) }
    val trash = state.trash
    var purgeTarget by remember { mutableStateOf<TrashItem?>(null) }

    SettingsScaffold(title = "回收站", onBack = { vm.navigate(Screen.Settings) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    "这里显示小米云相册云端回收站（与 i.mi.com 云相册回收站一致）；手机本地相册的“最近删除”不会出现在这里。恢复后会回到原来的相册；彻底删除后无法恢复。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = InkSecondary,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { vm.loadTrash(reset = true) },
                    enabled = !trash.loading && !trash.loadingMore,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text("刷新", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF3F6DF2))
                }
            }
            when {
                trash.loading && trash.items.isEmpty() -> WhiteLoading("正在加载回收站…")
                trash.error != null && trash.items.isEmpty() -> WhiteError(
                    message = trash.error,
                    onRetry = { vm.loadTrash(reset = true) },
                )
                trash.items.isEmpty() && !trash.loading -> {
                    WhiteEmpty("回收站是空的")
                    if (!trash.end) {
                        TextButton(
                            onClick = { vm.loadTrash(reset = false) },
                            enabled = !trash.loadingMore,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text(
                                if (trash.loadingMore) "正在加载…" else "继续加载",
                                color = Color(0xFF3F6DF2),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                else -> {
                    trash.items.forEach { item ->
                        TrashRow(
                            item = item,
                            busy = trash.busyId == item.photo.id,
                            anyBusy = trash.busyId != null,
                            onRestore = { vm.restoreTrashItem(item) },
                            onPurge = { purgeTarget = item },
                        )
                    }
                    if (trash.error != null) {
                        Text(
                            "加载失败：${trash.error}",
                            fontSize = 12.sp,
                            color = Color(0xFFD04141),
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                    if (!trash.end) {
                        TextButton(
                            onClick = { vm.loadTrash(reset = false) },
                            enabled = !trash.loadingMore,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text(
                                if (trash.loadingMore) "正在加载…" else "加载更多",
                                color = Color(0xFF3F6DF2),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    purgeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { if (trash.busyId == null) purgeTarget = null },
            containerColor = DialogBg,
            title = { Text("彻底删除照片？", fontWeight = FontWeight.SemiBold, color = Ink) },
            text = {
                Text(
                    "「${target.photo.displayName}」将被永久删除，无法恢复。",
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = InkSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = trash.busyId == null,
                    onClick = {
                        val item = target
                        purgeTarget = null
                        vm.purgeTrashItem(item)
                    },
                ) { Text("彻底删除", color = Color(0xFFD04141), fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(enabled = trash.busyId == null, onClick = { purgeTarget = null }) {
                    Text("取消", color = InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun TrashRow(
    item: TrashItem,
    busy: Boolean,
    anyBusy: Boolean,
    onRestore: () -> Unit,
    onPurge: () -> Unit,
) {
    val thumbnail = rememberRemoteImage(item.photo.thumbnail ?: item.photo.bigThumbnail, reqWidth = 160, cacheKey = "thumb:${item.photo.id}")
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(squircle(18.dp))
            .background(SurfaceGray)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DividerColor),
                contentAlignment = Alignment.Center,
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = item.photo.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(56.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.photo.displayName,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val time = item.deleteTime.takeIf { it > 0 } ?: item.photo.sortTime
                Text(
                    "删除时间：" + formatTimestamp(time, fmt),
                    fontSize = 11.5.sp,
                    color = InkSecondary,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onRestore, enabled = !anyBusy) {
                Text(
                    if (busy) "处理中…" else "恢复",
                    color = if (anyBusy) InkTertiary else Color(0xFF3F6DF2),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            TextButton(onClick = onPurge, enabled = !anyBusy) {
                Text(
                    "彻底删除",
                    color = if (anyBusy) InkTertiary else Color(0xFFD04141),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private fun formatTimestamp(ms: Long, fmt: SimpleDateFormat): String =
    if (ms <= 0L) "未知" else fmt.format(Date(ms))
