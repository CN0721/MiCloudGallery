package com.micloud.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.data.AppLogger
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import kotlinx.coroutines.delay
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

@Composable
fun DeveloperScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Settings) }
    SettingsScaffold(title = "开发者选项", onBack = { vm.navigate(Screen.Settings) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            DeveloperSectionTitle("模式")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "演示模式",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "下次启动不请求云端",
                            fontSize = 11.5.sp,
                            color = InkSecondary,
                        )
                    }
                    Switch(
                        checked = state.demoMode,
                        onCheckedChange = { vm.setDemoMode(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Ink,
                            checkedBorderColor = Ink,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color(0xFFDADAE0),
                            uncheckedBorderColor = Color(0xFFDADAE0),
                        ),
                    )
                }
                DeveloperDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        "开启后下次启动跳过扫码登录与云端拉取，仅展示内置示例照片/相册。",
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = InkSecondary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "演示模式：${if (state.demoMode) "开启" else "关闭"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkSecondary,
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            DeveloperSectionTitle("调试")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.navigate(Screen.DeveloperLogs) }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("运行日志", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                        Spacer(Modifier.height(2.dp))
                        Text("终端样式查看网络请求与接口错误日志", fontSize = 11.5.sp, color = InkSecondary)
                    }
                    Text(
                        "查看",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF3F6DF2),
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            DeveloperSectionTitle("缓存")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray),
            ) {
                DeveloperActionRow(
                    title = "清除缩略图缓存",
                    bytes = state.thumbCacheBytes,
                    onClick = { vm.clearThumbCache() },
                )
                DeveloperDivider()
                DeveloperActionRow(
                    title = "清除视频缓存",
                    bytes = state.videoCacheBytes,
                    onClick = { vm.clearVideoCache() },
                )
                DeveloperDivider()
                DeveloperActionRow(
                    title = "清除全部缓存",
                    bytes = state.cacheSizeBytes,
                    onClick = { vm.clearCache() },
                )
            }
        }
    }
}

@Composable
private fun DeveloperSectionTitle(title: String) {
    Text(
        title,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = Ink,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp),
    )
}

@Composable
private fun DeveloperActionRow(title: String, bytes: Long?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
            if (bytes != null) {
                Spacer(Modifier.height(2.dp))
                Text(formatBytes(bytes), fontSize = 11.5.sp, color = InkSecondary)
            }
        }
        Text(
            "清除",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFF3F6DF2),
        )
    }
}

@Composable
private fun DeveloperDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(Color(0xFFECECF0)),
    )
}
