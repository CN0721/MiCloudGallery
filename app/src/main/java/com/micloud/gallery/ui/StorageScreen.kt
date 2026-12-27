package com.micloud.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import java.util.Locale

@Composable
fun StorageScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Settings) }
    LaunchedEffect(Unit) {
        vm.refreshProfile()
        vm.refreshCacheInfo()
    }
    SettingsScaffold(title = "存储", onBack = { vm.navigate(Screen.Settings) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            StorageSectionTitle("云空间")
            CloudSpaceCard(state = state, onRetry = { vm.refreshProfile() })
            Spacer(Modifier.height(22.dp))
            StorageSectionTitle("本机缓存")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray),
            ) {
                CacheClearRow(
                    title = "缩略图缓存",
                    bytes = state.thumbCacheBytes,
                    onClear = { vm.clearThumbCache() },
                )
                StorageDivider()
                CacheClearRow(
                    title = "视频缓存",
                    bytes = state.videoCacheBytes,
                    onClear = { vm.clearVideoCache() },
                )
                StorageDivider()
                CacheClearRow(
                    title = "全部缓存",
                    bytes = state.cacheSizeBytes,
                    onClear = { vm.clearCache() },
                )
                StorageDivider()
                Text(
                    "清除缓存不影响云端数据与已保存到相册的文件",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = InkSecondary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(percent = 50))
                    .background(SurfaceGray)
                    .clickable { vm.clearCache() }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "清除全部缓存",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                )
            }
        }
    }
}

@Composable
private fun StorageSectionTitle(title: String) {
    Text(
        title,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = Ink,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp),
    )
}

@Composable
private fun CloudSpaceCard(state: GalleryUiState, onRetry: () -> Unit) {
    val used = state.storageUsed
    val total = state.storageTotal
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(squircle(24.dp))
            .background(SurfaceGray)
            .padding(18.dp),
    ) {
        if (used != null && total != null && total > 0L) {
            val fraction = (used.toDouble() / total.toDouble()).coerceIn(0.0, 1.0).toFloat()
            val percent = fraction * 100f
            val percentText = if (percent >= 10f) {
                String.format(Locale.US, "%.0f%%", percent)
            } else {
                String.format(Locale.US, "%.1f%%", percent)
            }
            val remaining = (total - used).coerceAtLeast(0L)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("云空间已用", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                Spacer(Modifier.weight(1f))
                Text(
                    percentText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                )
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color(0xFFE4E6EC)),
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(percent = 50))
                            .background(Ink),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                StorageStat("已用", formatBytes(used), Modifier.weight(1f))
                StorageStat("总量", formatBytes(total), Modifier.weight(1f))
                StorageStat("剩余", formatBytes(remaining), Modifier.weight(1f))
            }
            if (state.storageDetails.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text("占用明细", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary)
                Spacer(Modifier.height(10.dp))
                StorageBreakdownRows(details = state.storageDetails, used = used)
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onRetry() }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("云空间", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        if (state.profileLoading) "正在获取云空间信息…" else "暂未获取到云空间信息，点击重试",
                        fontSize = 12.sp,
                        color = InkSecondary,
                    )
                }
                if (state.profileLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Ink,
                    )
                } else {
                    Text(
                        "重试",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF3F6DF2),
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, fontSize = 11.5.sp, color = InkSecondary)
        Spacer(Modifier.height(3.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Ink)
    }
}

@Composable
private fun CacheClearRow(title: String, bytes: Long?, onClear: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
            Spacer(Modifier.height(2.dp))
            Text(
                if (bytes == null) "正在统计…" else formatBytes(bytes),
                fontSize = 11.5.sp,
                color = InkSecondary,
            )
        }
        Text(
            "清除",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF3F6DF2),
            modifier = Modifier
                .clip(RoundedCornerShape(percent = 50))
                .clickable(onClick = onClear)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun StorageDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(Color(0xFFECECF0)),
    )
}
