package com.micloud.gallery.ui

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.border
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import com.micloud.gallery.data.Updater
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Home) }
    LaunchedEffect(Unit) { vm.refreshProfile() }
    var uploadUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val uploadPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uploadUris = uris
            vm.loadAlbumsForPicker()
        }
    }
    SettingsScaffold(title = "设置", onBack = { vm.navigate(Screen.Home) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
        ) {
            ProfileCard(
                state = state,
                onManage = { vm.navigate(Screen.Account) },
                onStorage = { vm.navigate(Screen.Storage) },
                onRefresh = { vm.refreshProfile() },
            )
            SettingsGroup {
                SettingsRow(
                    title = "上传照片/视频",
                    subtitle = if (state.upload.active) {
                        state.upload.text ?: "正在上传…"
                    } else {
                        "从本机选择照片或视频上传到云相册"
                    },
                    onClick = {
                        if (!state.upload.active) {
                            uploadPicker.launch(arrayOf("image/*", "video/*"))
                        }
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = "存储空间",
                    subtitle = "云空间与本机缓存管理",
                    onClick = { vm.navigate(Screen.Storage) },
                )
                SettingsDivider()
                SettingsRow(
                    title = "OpenList 同步",
                    subtitle = "与 OpenList 双向上传 / 下载",
                    onClick = { vm.navigate(Screen.OpenList) },
                )
                SettingsDivider()
                SettingsRow(
                    title = "NAS 存储",
                    subtitle = "WebDAV / SMB2 多目标管理与文件同步",
                    onClick = { vm.navigate(Screen.Nas) },
                )
                SettingsDivider()
                SettingsRow(
                    title = "回收站",
                    subtitle = "查看已删除照片，可恢复或彻底删除",
                    onClick = { vm.openTrash() },
                )
                SettingsDivider()
                SettingsRow(
                    title = "软件设置",
                    subtitle = "外观、缓存与刷新",
                    onClick = { vm.navigate(Screen.AppSettings) },
                )
                SettingsDivider()
                SettingsRow(
                    title = "关于",
                    subtitle = "版本与说明",
                    onClick = { vm.navigate(Screen.About) },
                )
            }
        }
    }

    if (uploadUris.isNotEmpty()) {
        AlbumPickerDialog(
            title = "上传到哪个相册",
            albums = state.albums,
            loading = state.albumsLoading,
            error = state.albumsError,
            onRetry = { vm.retryAlbums() },
            onDismiss = { uploadUris = emptyList() },
            onPick = { album ->
                val list = uploadUris
                uploadUris = emptyList()
                vm.uploadUris(list, album.id)
            },
        )
    }
}

@Composable
private fun ProfileCard(state: GalleryUiState, onManage: () -> Unit, onStorage: () -> Unit, onRefresh: () -> Unit) {
    val cardRadius = 26.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .sharedAccountBounds("account_card")
            .clip(squircle(cardRadius))
            .background(SurfaceGray)
            .padding(20.dp),
    ) {
        AccountIdentityRow(state)
        Spacer(Modifier.height(18.dp))
        AccountCloudBlock(
            state = state,
            modifier = Modifier.sharedAccountElement("account_cloud"),
            onClick = onStorage,
        )
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(squircle(nestedRadius(cardRadius, 18.dp)))
                .background(Ink)
                .clickable(onClick = onManage),
            contentAlignment = Alignment.Center,
        ) {
            Text("管理账号", color = if (com.micloud.gallery.ui.theme.AppTheme.dark) Color(0xFF111114) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun AccountScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Settings) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.refreshProfile() }
    val extra = state.accountInfo
    val used = state.storageUsed
    val total = state.storageTotal
    val hasQuota = used != null && total != null && total > 0L
    val extras = listOfNotNull(
        extra?.email?.takeIf { it.isNotBlank() }?.let { "邮箱" to it },
        extra?.phone?.takeIf { it.isNotBlank() }?.let { "手机" to it },
        extra?.region?.takeIf { it.isNotBlank() }?.let { "地区" to it },
        extra?.birthday?.takeIf { it.isNotBlank() }?.let { "生日" to it },
        extra?.gender?.takeIf { it.isNotBlank() }?.let {
            val g = when (it) {
                "0", "female", "f", "女" -> "女"
                "1", "male", "m", "男" -> "男"
                else -> it
            }
            "性别" to g
        },
        extra?.registerTime?.takeIf { it.isNotBlank() }?.let { "注册时间" to it },
        extra?.introduce?.takeIf { it.isNotBlank() }?.let { "个性签名" to it },
    )

    SettingsScaffold(title = "管理账号", onBack = { vm.navigate(Screen.Settings) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .sharedAccountBounds("account_card")
                    .clip(squircle(26.dp))
                    .background(SurfaceGray)
                    .padding(20.dp),
            ) {
                AccountIdentityRow(state)
                Spacer(Modifier.height(18.dp))
                AccountCloudBlock(
                    state = state,
                    modifier = Modifier.sharedAccountElement("account_cloud"),
                )

                if (hasQuota && state.storageDetails.isNotEmpty()) {
                    AccountReveal(delayMillis = 70) {
                        Column {
                            Spacer(Modifier.height(18.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("空间分布", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary)
                                Spacer(Modifier.weight(1f))
                                Text("共 ${formatBytes(used!!)}", fontSize = 11.sp, color = InkTertiary)
                            }
                            Spacer(Modifier.height(12.dp))
                            StorageBreakdownRows(details = state.storageDetails, used = used)
                        }
                    }
                }

                AccountReveal(delayMillis = 150) {
                    Column {
                        Spacer(Modifier.height(18.dp))
                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Ink.copy(alpha = 0.06f)))
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF34A853)),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("已登录 · 自动续期", fontSize = 12.5.sp, color = InkSecondary)
                        }
                        if (extras.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            extras.forEach { (label, value) -> AccountInfoRow(label, value) }
                        }
                    }
                }
            }

            AccountReveal(delayMillis = 240) {
                AccountStatsCard(state)
            }

            AccountReveal(delayMillis = 310) {
                SettingsGroup {
                    SettingsRow(
                        title = "退出登录 / 切换账号",
                        tint = Color(0xFFE5484D),
                        onClick = { confirm = true },
                    )
                }
            }

            AccountReveal(delayMillis = 360) {
                Text(
                    "登录凭据仅保存在本机应用私有目录中。",
                    fontSize = 12.sp,
                    color = InkTertiary,
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                )
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = DialogBg,
            title = { Text("退出登录？", color = Ink, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "退出后将清除本机保存的登录凭据，并返回扫码登录页。",
                    color = InkSecondary,
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    vm.logout()
                }) {
                    Text("退出", color = Color(0xFFE5484D))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    Text("取消", color = InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun AccountStatsCard(state: GalleryUiState) {
    val albumCount = if (state.albumsLoaded) state.albums.size.toString() else "—"
    val usage = state.storageUsed?.takeIf { it > 0L }?.let { u ->
        state.storageTotal?.takeIf { it > 0L }?.let { t ->
            "${((u.toFloat() / t.toFloat()) * 100).toInt().coerceIn(0, 100)}%"
        }
    } ?: "—"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(squircle(26.dp))
            .background(SurfaceGray)
            .padding(18.dp),
    ) {
        Text("账号概览", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary)
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccountStatTile("相册", albumCount, Modifier.weight(1f))
            AccountStatTile("空间使用率", usage, Modifier.weight(1f))
            AccountStatTile("本地收藏", state.favoriteIds.size.toString(), Modifier.weight(1f))
        }
    }
}

@Composable
private fun AccountStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(DialogBg)
            .border(1.dp, Ink.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1)
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, color = InkSecondary, maxLines = 1)
    }
}

@Composable
private fun AccountInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 13.sp, color = InkSecondary, modifier = Modifier.width(72.dp))
        Text(value, fontSize = 13.sp, color = Ink, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

@Composable
fun AppSettingsScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Settings) }
    LaunchedEffect(Unit) { vm.refreshCacheInfo() }

    SettingsScaffold(title = "软件设置", onBack = { vm.navigate(Screen.Settings) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
        ) {
            Text("外观", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary, modifier = Modifier.padding(start = 4.dp))
            SettingsGroup {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                    val modes = listOf("system" to "跟随系统", "light" to "浅色模式", "dark" to "深色模式")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                        modes.forEach { (value, label) ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(squircle(14.dp))
                                    .background(if (state.themeMode == value) Ink else Color.Transparent)
                                    .border(1.dp, if (state.themeMode == value) Ink else DividerColor, squircle(14.dp))
                                    .clickable { vm.setThemeMode(value) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    fontSize = 13.sp,
                                    fontWeight = if (state.themeMode == value) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (state.themeMode == value) (if (com.micloud.gallery.ui.theme.AppTheme.dark) Color(0xFF111114) else Color.White) else Ink,
                                )
                            }
                        }
                    }
                }
            }

            val view = LocalView.current
            Text("触觉与更新", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary, modifier = Modifier.padding(start = 4.dp))
            SettingsGroup {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("触觉反馈", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                    val haptics = listOf("off" to "关闭", "light" to "轻柔", "medium" to "适中")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        haptics.forEach { (value, label) ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(squircle(13.dp))
                                    .background(if (state.hapticLevel == value) Ink else Color.Transparent)
                                    .border(1.dp, if (state.hapticLevel == value) Ink else DividerColor, squircle(13.dp))
                                    .clickable {
                                        Haptics.perform(view, strong = value == "medium")
                                        vm.setHapticLevel(value)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    fontSize = 13.sp,
                                    fontWeight = if (state.hapticLevel == value) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (state.hapticLevel == value) (if (com.micloud.gallery.ui.theme.AppTheme.dark) Color(0xFF111114) else Color.White) else Ink,
                                )
                            }
                        }
                    }
                }
                SettingsDivider()
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("更新通道", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                    val channels = listOf("stable" to "正式版", "beta" to "测试版")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        channels.forEach { (value, label) ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(squircle(13.dp))
                                    .background(if (state.updateChannel == value) Ink else Color.Transparent)
                                    .border(1.dp, if (state.updateChannel == value) Ink else DividerColor, squircle(13.dp))
                                    .clickable { vm.setUpdateChannel(value) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    fontSize = 13.sp,
                                    fontWeight = if (state.updateChannel == value) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (state.updateChannel == value) (if (com.micloud.gallery.ui.theme.AppTheme.dark) Color(0xFF111114) else Color.White) else Ink,
                                )
                            }
                        }
                    }
                    Text(
                        "测试版可能包含未稳定的改动；检查更新时只匹配所选通道。",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = InkSecondary,
                    )
                }
                SettingsDivider()
                SettingsRow(
                    title = "更新后显示更新内容",
                    subtitle = "安装新版本后弹出本次改动摘要",
                    trailing = {
                        Switch(
                            checked = state.showChangelog,
                            onCheckedChange = { vm.setShowChangelog(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Color.White),
                        )
                    },
                )
            }

            Text("缓存与数据", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkSecondary, modifier = Modifier.padding(start = 4.dp))
            SettingsGroup {
                SettingsRow(
                    title = "缓存缩略图",
                    subtitle = "已保存的缩略图只保留一份，下次直接读取不重复下载",
                    trailing = {
                        Switch(
                            checked = state.cacheThumbnails,
                            onCheckedChange = { vm.setCacheThumbnails(it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = Ink, checkedThumbColor = Color.White),
                        )
                    },
                )
                SettingsDivider()
                SettingsRow(
                    title = "存储空间",
                    subtitle = "查看云空间与各类缓存占用",
                    onClick = { vm.navigate(Screen.Storage) },
                )
                SettingsDivider()
                SettingsRow(
                    title = "刷新相册数据",
                    subtitle = "重新加载照片与相册（受接口限速影响，较慢）",
                    onClick = { vm.refresh() },
                )
                SettingsDivider()
                SettingsRow(
                    title = "清除图片与视频缓存",
                    subtitle = "不影响云端数据与已保存到相册的文件",
                    trailing = {
                        Text(
                            state.cacheSizeBytes?.let { formatBytes(it) } ?: "计算中…",
                            fontSize = 13.sp,
                            color = InkSecondary,
                        )
                    },
                    onClick = { vm.clearCache() },
                )
            }
            Text(
                "相册接口有频率限制（约 3 秒/次），加载较慢属正常现象；若提示“请求过于频繁”，请等待约 5 分钟后再试。",
                fontSize = 12.sp,
                color = InkTertiary,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
fun AboutScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Settings) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.6.9"
        }.getOrDefault("1.6.9")
    }
    val update = state.update
    var showUpdateDialog by remember { mutableStateOf(false) }
    LaunchedEffect(update.info?.versionName) {
        if (update.info != null) showUpdateDialog = true
    }

    SettingsScaffold(title = "关于", onBack = { vm.navigate(Screen.Settings) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher),
                contentDescription = null,
                modifier = Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)),
            )
            Spacer(Modifier.height(10.dp))
            var devTapCount by remember { mutableIntStateOf(0) }
            var devLastTap by remember { mutableLongStateOf(0L) }
            Text(
                "米云相册",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Ink,
                modifier = Modifier.clickable {
                    val now = System.currentTimeMillis()
                    devTapCount = if (now - devLastTap > 1500L) 1 else devTapCount + 1
                    devLastTap = now
                    if (devTapCount >= 7) {
                        devTapCount = 0
                        vm.unlockDeveloper()
                    }
                },
            )
            Spacer(Modifier.height(2.dp))
            Text("版本 $versionName · 非官方小米云相册客户端", fontSize = 12.5.sp, color = InkSecondary)
            Spacer(Modifier.height(20.dp))

            AboutSectionTitle("更新与支持")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !update.checking && !update.downloading) { vm.checkUpdate() }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("检查更新", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
                        Spacer(Modifier.height(2.dp))
                        val channelLabel = if (state.updateChannel == "beta") "测试版" else "正式版"
                        val statusText = when {
                            update.checking -> "正在测速 GitHub 与官网更新源…"
                            update.downloading -> "正在下载 ${update.info?.versionName.orEmpty()}… ${(((update.progress ?: 0f).coerceIn(0f, 1f)) * 100).toInt()}%"
                            update.error != null -> update.error!!
                            update.status != null -> update.status!!
                            else -> "当前通道：$channelLabel · 自动选择 GitHub 或官网更快源"
                        }
                        Text(
                            statusText,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = if (update.error != null) Color(0xFFD04141) else InkSecondary,
                        )
                    }
                    if (update.checking || update.downloading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Ink,
                        )
                    } else {
                        Text(
                            "检查",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF3F6DF2),
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
                if (update.downloading) {
                    val p = (update.progress ?: 0f).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { p },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 12.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = Color(0xFF3F6DF2),
                        trackColor = Color(0xFFE4E6EC),
                    )
                }
                OssDivider()
                AboutLinkRow(
                    title = "问题反馈",
                    subtitle = "反馈问题或建议，可前往 GitHub 提交",
                    iconRes = R.drawable.ic_lucide_pencil,
                ) { vm.navigate(Screen.Feedback) }
                OssDivider()
                AboutLinkRow(
                    title = "官方网站 / 下载页",
                    subtitle = "micloud.727286.xyz",
                    iconRes = R.drawable.ic_lucide_globe,
                ) { runCatching { uriHandler.openUri(Updater.SITE_HOME) } }
                OssDivider()
                AboutLinkRow(
                    title = "GitHub 开源仓库",
                    subtitle = "CN0721/MiCloudGallery · GPL-3.0",
                    iconRes = R.drawable.ic_si_github,
                ) { runCatching { uriHandler.openUri(Updater.GITHUB_REPO) } }
            }

            Spacer(Modifier.height(22.dp))
            AboutSectionTitle("简介")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray)
                    .padding(18.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
            ) {
                AboutLine("功能", "第三方小米云相册工具：浏览/下载/上传、删除进回收站、多选移动复制、本机收藏。")
                AboutLine("隐私", "登录凭据与缓存仅保存在本机应用私有目录，不上传至任何第三方服务器。")
                AboutLine("声明", "非小米官方应用。接口来自社区逆向，可能变更、失效或触发风控，使用风险自负。")
                AboutLine("协议", "本项目以 GPL-3.0 协议开源，欢迎在 GitHub 反馈问题或提交改进。")
            }

            Spacer(Modifier.height(22.dp))
            AboutSectionTitle("免责声明")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray)
                    .padding(18.dp),
            ) {
                Text(
                    DISCLAIMER_TEXT,
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                    color = InkSecondary,
                )
            }

            Spacer(Modifier.height(22.dp))
            AboutSectionTitle("开源与致谢")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray),
            ) {
                if (state.devUnlocked) {
                    AboutLinkRow(
                        title = "开发者选项",
                        subtitle = "高级调试与演示设置",
                        iconRes = R.drawable.ic_lucide_settings,
                    ) { vm.navigate(Screen.Developer) }
                    OssDivider()
                }
                AboutLinkRow(
                    title = "开源致谢",
                    subtitle = "查看本项目与第三方开源项目清单、许可证",
                    iconRes = R.drawable.ic_lucide_info,
                ) { vm.navigate(Screen.OssLicenses) }
            }

        }
    }

    if (showUpdateDialog && update.info != null) {
        val info = update.info
        val installedReady = update.readyToInstall != null && !update.downloading
        AlertDialog(
            onDismissRequest = { if (!update.downloading) showUpdateDialog = false },
            title = {
                Text("发现新版本 ${info.versionName}", fontWeight = FontWeight.Bold, color = Ink)
            },
            text = {
                Column {
                    Text("更新来源：${info.sourceName} · ${info.latencyMs} ms", fontSize = 12.sp, color = InkSecondary)
                    if (info.sizeBytes > 0) {
                        Text("安装包大小：${formatBytes(info.sizeBytes)}", fontSize = 12.sp, color = InkSecondary)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        info.notes.ifBlank { "修复已知问题并优化体验。" },
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = InkSecondary,
                    )
                    if (update.downloading) {
                        Spacer(Modifier.height(12.dp))
                        val p = (update.progress ?: 0f).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { p },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            color = Color(0xFF3F6DF2),
                            trackColor = Color(0xFFE4E6EC),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text("正在下载 ${(p * 100).toInt()}%", fontSize = 11.sp, color = InkSecondary)
                    }
                    if (update.error != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(update.error, fontSize = 11.5.sp, color = Color(0xFFD04141))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !update.downloading,
                    onClick = { if (installedReady) vm.installUpdate() else vm.downloadUpdate() },
                ) {
                    Text(
                        when {
                            update.downloading -> "下载中…"
                            installedReady -> "安装更新"
                            update.readyToInstall != null -> "重新安装"
                            else -> "立即更新"
                        },
                        color = if (update.downloading) InkSecondary else Color(0xFF3F6DF2),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = !update.downloading, onClick = { showUpdateDialog = false }) {
                    Text("稍后", color = InkSecondary)
                }
            },
        )
    }
}

@Composable
private fun AboutSectionTitle(title: String) {
    Text(
        title,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = Ink,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
    )
}

@Composable
private fun AboutLinkRow(
    title: String,
    subtitle: String,
    iconRes: Int,
    onClick: () -> Unit,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                Haptics.perform(view, strong = false)
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
            Spacer(Modifier.height(1.dp))
            Text(subtitle, fontSize = 11.sp, color = InkSecondary)
        }
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = Color(0xFF5A5A60),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun OssRow(name: String, license: String, url: String) {
    val uriHandler = LocalUriHandler.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { runCatching { uriHandler.openUri(url) } }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Ink)
            Spacer(Modifier.height(1.dp))
            Text(license, fontSize = 11.sp, color = InkSecondary)
        }
        Icon(
            painter = painterResource(R.drawable.ic_si_github),
            contentDescription = "GitHub",
            tint = Color(0xFF5A5A60),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun OssDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(DividerColor)
    )
}

@Composable
fun SettingsScaffold(
    title: String,
    onBack: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val topInset = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val backdrop = rememberBackdropState()
    LowApiBackdropUpdater(backdrop, scrolling = false)
    val redraw = remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(400)
            redraw.value++
        }
    }
    Box(Modifier.fillMaxSize().background(PageBg)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .backdropSource(backdrop, redraw)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                Spacer(Modifier.height(topInset + 72.dp))
                Spacer(Modifier.height(12.dp))
                content()
                Spacer(Modifier.height(30.dp))
            }
        }
        // 吸顶标题毛玻璃渐隐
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
            if (onBack != null) {
                HeaderIconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_arrow_left),
                        contentDescription = "返回",
                        tint = Ink,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(14.dp))
            }
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(squircle(24.dp))
            .background(SurfaceGray)
            .padding(vertical = 4.dp),
        content = content,
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String? = null,
    tint: Color = Ink,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val view = LocalView.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable {
                Haptics.perform(view, strong = false)
                onClick()
            } else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = tint)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 12.sp, color = InkSecondary, lineHeight = 17.sp)
            }
        }
        trailing?.invoke()
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                painter = painterResource(R.drawable.ic_lucide_chevron_right),
                contentDescription = null,
                tint = InkTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(DividerColor)
    )
}

@Composable
private fun AboutLine(label: String, text: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Ink,
            modifier = Modifier.width(38.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            fontSize = 13.sp,
            color = InkSecondary,
            lineHeight = 19.sp,
            modifier = Modifier.weight(1f),
        )
    }
}
