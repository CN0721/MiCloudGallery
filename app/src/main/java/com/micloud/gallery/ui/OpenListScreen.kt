package com.micloud.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import com.micloud.gallery.data.OpenListEntry
import com.micloud.gallery.data.Photo
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen

private const val DEFAULT_REMOTE_DIR = "/MiCloudGallery"
private val AccentBlue = Color(0xFF3B82F6)
private val CardShape = RoundedCornerShape(20.dp)

@Composable
fun OpenListScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Settings) }
    val ol = state.openList
    var tab by remember { mutableStateOf(0) }
    var baseUrl by remember { mutableStateOf(ol.config.baseUrl) }
    var username by remember { mutableStateOf(ol.config.username) }
    var password by remember { mutableStateOf(ol.config.password) }
    var remoteDir by remember { mutableStateOf(ol.config.remoteDir.ifBlank { DEFAULT_REMOTE_DIR }) }
    var selectedPhotos by remember { mutableStateOf(setOf<String>()) }
    var selectedRemote by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(ol.config.baseUrl, ol.config.username, ol.config.password, ol.config.remoteDir) {
        baseUrl = ol.config.baseUrl
        username = ol.config.username
        password = ol.config.password
        remoteDir = ol.config.remoteDir.ifBlank { DEFAULT_REMOTE_DIR }
    }

    val photoIds = remember(state.photos) { state.photos.map { it.id }.toSet() }
    LaunchedEffect(photoIds) {
        selectedPhotos = selectedPhotos.intersect(photoIds)
    }

    val remoteFileNames = remember(ol.remoteFiles) {
        ol.remoteFiles.filter { !it.isDir }.map { it.name }.toSet()
    }
    LaunchedEffect(remoteFileNames) {
        selectedRemote = selectedRemote.intersect(remoteFileNames)
    }

    SettingsScaffold(
        title = "OpenList 同步",
        onBack = { vm.navigate(Screen.Settings) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ConnectionCard(
                baseUrl = baseUrl,
                username = username,
                password = password,
                remoteDir = remoteDir,
                testing = ol.testing,
                status = ol.status,
                busy = ol.busy,
                onBaseUrlChange = { baseUrl = it },
                onUsernameChange = { username = it },
                onPasswordChange = { password = it },
                onRemoteDirChange = { remoteDir = it },
                onSaveTest = {
                    val dir = normalizeRemoteDir(remoteDir)
                    remoteDir = dir
                    vm.openListSaveConfig(baseUrl.trim(), username.trim(), password, dir)
                    vm.openListTest()
                },
            )

            if (ol.busy) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(SurfaceGray)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "正在同步",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${(((ol.progress ?: 0f).coerceIn(0f, 1f)) * 100).toInt()}%",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = InkSecondary,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ol.progress ?: 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(percent = 50)),
                        color = AccentBlue,
                        trackColor = Color(0xFFE4E6EC),
                    )
                    val progressText = ol.progressText
                    if (!progressText.isNullOrBlank()) {
                        Text(
                            progressText,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = InkSecondary,
                        )
                    }
                }
            }

            TabSwitcher(selectedTab = tab, onSelect = { tab = it })

            if (tab == 0) {
                UploadSection(
                    photos = state.photos,
                    selected = selectedPhotos,
                    busy = ol.busy,
                    onToggle = { id ->
                        selectedPhotos = if (id in selectedPhotos) selectedPhotos - id else selectedPhotos + id
                    },
                    onSelectAll = { selectedPhotos = state.photos.map { it.id }.toSet() },
                    onClearAll = { selectedPhotos = emptySet() },
                    onUploadSelected = {
                        val list = state.photos.filter { it.id in selectedPhotos }
                        if (list.isNotEmpty()) vm.openListUpload(list)
                    },
                    onUploadAll = {
                        if (state.photos.isNotEmpty()) vm.openListUpload(state.photos)
                    },
                )
            } else {
                DownloadSection(
                    entries = ol.remoteFiles,
                    loading = ol.loadingRemote,
                    selected = selectedRemote,
                    busy = ol.busy,
                    onRefresh = { vm.openListLoadRemote() },
                    onToggle = { name ->
                        selectedRemote = if (name in selectedRemote) selectedRemote - name else selectedRemote + name
                    },
                    onSelectAll = { selectedRemote = remoteFileNames },
                    onClearAll = { selectedRemote = emptySet() },
                    onDownloadSelected = {
                        val list = ol.remoteFiles.filter { !it.isDir && it.name in selectedRemote }
                        if (list.isNotEmpty()) vm.openListDownload(list)
                    },
                    onDownloadAll = {
                        val list = ol.remoteFiles.filter { !it.isDir }
                        if (list.isNotEmpty()) vm.openListDownload(list)
                    },
                )
            }
        }
    }
}

@Composable
private fun ConnectionCard(
    baseUrl: String,
    username: String,
    password: String,
    remoteDir: String,
    testing: Boolean,
    status: String?,
    busy: Boolean,
    onBaseUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onRemoteDirChange: (String) -> Unit,
    onSaveTest: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(SurfaceGray)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("连接设置", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(2.dp))
                Text("兼容 AList / OpenList API", fontSize = 12.sp, color = InkSecondary)
            }
            if (testing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = AccentBlue,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "测试中",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AccentBlue,
                    )
                }
            }
        }
        SyncField(
            label = "服务器地址",
            value = baseUrl,
            placeholder = "http://ip:5244",
            enabled = !busy,
            keyboardType = KeyboardType.Uri,
            onValueChange = onBaseUrlChange,
        )
        SyncField(
            label = "用户名",
            value = username,
            placeholder = "OpenList 用户名",
            enabled = !busy,
            onValueChange = onUsernameChange,
        )
        SyncField(
            label = "密码",
            value = password,
            placeholder = "OpenList 密码",
            enabled = !busy,
            password = true,
            onValueChange = onPasswordChange,
        )
        SyncField(
            label = "远程目录",
            value = remoteDir,
            placeholder = DEFAULT_REMOTE_DIR,
            enabled = !busy,
            onValueChange = onRemoteDirChange,
        )
        Button(
            onClick = onSaveTest,
            enabled = !busy && !testing,
            shape = RoundedCornerShape(percent = 50),
            colors = ButtonDefaults.buttonColors(
                containerColor = Ink,
                contentColor = Color.White,
                disabledContainerColor = Color(0xFFD6D6DC),
                disabledContentColor = Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp),
        ) {
            Text(
                if (testing) "正在测试…" else "保存并测试",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (!status.isNullOrBlank()) {
            val isError = status.contains("失败") || status.contains("错误") || status.contains("无法")
            Text(
                status,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = if (isError) Color(0xFFD04141) else InkSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DialogBg)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun SyncField(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        label = { Text(label, fontSize = 13.sp) },
        placeholder = { Text(placeholder, fontSize = 13.sp) },
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Ink,
            unfocusedTextColor = Ink,
            disabledTextColor = InkSecondary,
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White,
            disabledContainerColor = Color.White,
            cursorColor = AccentBlue,
            focusedBorderColor = AccentBlue,
            unfocusedBorderColor = Color(0xFFE4E4EA),
            disabledBorderColor = Color(0xFFE9E9EE),
            focusedLabelColor = AccentBlue,
            unfocusedLabelColor = InkSecondary,
            disabledLabelColor = InkTertiary,
            focusedPlaceholderColor = InkTertiary,
            unfocusedPlaceholderColor = InkTertiary,
        ),
    )
}

@Composable
private fun TabSwitcher(selectedTab: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(squircle(24.dp))
            .background(SurfaceGray)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TabPill("上传到 OpenList", selectedTab == 0, Modifier.weight(1f)) { onSelect(0) }
        TabPill("从 OpenList 下载", selectedTab == 1, Modifier.weight(1f)) { onSelect(1) }
    }
}

@Composable
private fun TabPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .border(
                1.dp,
                if (selected) Color(0xFFE6E6EB) else Color.Transparent,
                RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Ink else InkSecondary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SelectionHeader(
    selectedCount: Int,
    totalCount: Int,
    enabled: Boolean,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
) {
    val canSelectAll = enabled && totalCount > 0
    val canClear = enabled && selectedCount > 0
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "已选 $selectedCount / $totalCount",
            fontSize = 12.sp,
            color = InkSecondary,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onSelectAll,
            enabled = canSelectAll,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp),
        ) {
            Text(
                "全选",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (canSelectAll) AccentBlue else InkTertiary,
            )
        }
        TextButton(
            onClick = onClearAll,
            enabled = canClear,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp),
        ) {
            Text(
                "取消全选",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (canClear) InkSecondary else InkTertiary,
            )
        }
    }
}

@Composable
private fun UploadSection(
    photos: List<Photo>,
    selected: Set<String>,
    busy: Boolean,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onUploadSelected: () -> Unit,
    onUploadAll: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(SurfaceGray)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("选择要上传的照片", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(2.dp))
            Text("点击照片多选，上传到配置的远程目录", fontSize = 12.sp, color = InkSecondary)
        }
        SelectionHeader(
            selectedCount = selected.size,
            totalCount = photos.size,
            enabled = !busy,
            onSelectAll = onSelectAll,
            onClearAll = onClearAll,
        )
        if (photos.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(DialogBg),
                contentAlignment = Alignment.Center,
            ) {
                Text("暂无可上传的照片，请先返回首页加载相册", fontSize = 12.5.sp, color = InkSecondary)
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val rows = (photos.size + 2) / 3
                val visibleRows = rows.coerceAtMost(4)
                val cell = (maxWidth - 8.dp) / 3
                val gridHeight = cell * visibleRows + 4.dp * (visibleRows - 1) + 2.dp
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().height(gridHeight),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    gridItems(items = photos, key = { it.id }) { photo ->
                        UploadPhotoCell(
                            photo = photo,
                            selected = photo.id in selected,
                            enabled = !busy,
                            onClick = { onToggle(photo.id) },
                        )
                    }
                }
            }
        }
        ActionButtonRow(
            primaryLabel = "上传所选 (${selected.size})",
            primaryEnabled = !busy && selected.isNotEmpty(),
            onPrimary = onUploadSelected,
            secondaryLabel = "全部上传",
            secondaryEnabled = !busy && photos.isNotEmpty(),
            onSecondary = onUploadAll,
        )
    }
}

@Composable
private fun UploadPhotoCell(
    photo: Photo,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val image = rememberRemoteImage(photo.thumbnail ?: photo.bigThumbnail, reqWidth = 256, cacheKey = "thumb:${photo.id}")
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(DialogBg)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (photo.isVideo) "视频" else "照片",
                    fontSize = 11.sp,
                    color = InkTertiary,
                )
            }
        }
        if (selected) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
        }
        val ring = CircleShape
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(20.dp)
                .clip(ring)
                .background(if (selected) AccentBlue else Color.Black.copy(alpha = 0.28f))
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

@Composable
private fun DownloadSection(
    entries: List<OpenListEntry>,
    loading: Boolean,
    selected: Set<String>,
    busy: Boolean,
    onRefresh: () -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onDownloadSelected: () -> Unit,
    onDownloadAll: () -> Unit,
) {
    val files = remember(entries) { entries.filter { !it.isDir } }
    val selectedCount = files.count { it.name in selected }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(SurfaceGray)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("远程文件", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(2.dp))
                Text("目录仅展示，文件可勾选下载", fontSize = 12.sp, color = InkSecondary)
            }
            Button(
                onClick = onRefresh,
                enabled = !busy && !loading,
                shape = RoundedCornerShape(percent = 50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = DialogBg,
                    contentColor = Ink,
                    disabledContainerColor = Color(0xFFEDEDF0),
                    disabledContentColor = InkTertiary,
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 2.dp,
                        color = InkSecondary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "刷新中",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkSecondary,
                    )
                } else {
                    Text("刷新", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        SelectionHeader(
            selectedCount = selectedCount,
            totalCount = files.size,
            enabled = !busy,
            onSelectAll = onSelectAll,
            onClearAll = onClearAll,
        )
        when {
            loading && entries.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(DialogBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = AccentBlue,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("正在读取远程目录…", fontSize = 12.5.sp, color = InkSecondary)
                    }
                }
            }
            entries.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(DialogBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("远程目录为空，点击刷新加载", fontSize = 12.5.sp, color = InkSecondary)
                }
            }
            else -> {
                val rowHeight = 56.dp
                val gap = 6.dp
                val visibleRows = entries.size.coerceAtMost(5)
                val listHeight = rowHeight * visibleRows + gap * (visibleRows - 1) + 2.dp
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(listHeight),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    listItems(
                        items = entries,
                        key = { entry -> if (entry.isDir) "d:${entry.name}" else "f:${entry.name}" },
                    ) { entry ->
                        RemoteFileRow(
                            entry = entry,
                            selected = !entry.isDir && entry.name in selected,
                            enabled = !busy,
                            onToggle = { onToggle(entry.name) },
                        )
                    }
                }
            }
        }
        ActionButtonRow(
            primaryLabel = "下载所选 ($selectedCount)",
            primaryEnabled = !busy && selectedCount > 0,
            onPrimary = onDownloadSelected,
            secondaryLabel = "全部下载",
            secondaryEnabled = !busy && files.isNotEmpty(),
            onSecondary = onDownloadAll,
        )
    }
}

@Composable
private fun RemoteFileRow(
    entry: OpenListEntry,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val selectable = enabled && !entry.isDir
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(DialogBg)
            .clickable(enabled = selectable, onClick = onToggle)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (entry.isDir) InkSecondary else Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (entry.isDir) "目录 · 不可选择" else formatBytes(entry.size),
                fontSize = 11.5.sp,
                color = InkTertiary,
            )
        }
        Spacer(Modifier.width(10.dp))
        if (entry.isDir) {
            Text(
                "目录",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = InkTertiary,
                modifier = Modifier
                    .clip(RoundedCornerShape(percent = 50))
                    .background(SurfaceGray)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        } else {
            val ring = CircleShape
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(ring)
                    .background(if (selected) AccentBlue else Color.Transparent)
                    .border(1.5.dp, if (selected) AccentBlue else Color(0xFFC7C7CC), ring),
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

@Composable
private fun ActionButtonRow(
    primaryLabel: String,
    primaryEnabled: Boolean,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    secondaryEnabled: Boolean,
    onSecondary: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onPrimary,
            enabled = primaryEnabled,
            shape = RoundedCornerShape(percent = 50),
            colors = ButtonDefaults.buttonColors(
                containerColor = Ink,
                contentColor = Color.White,
                disabledContainerColor = Color(0xFFD6D6DC),
                disabledContentColor = Color.White,
            ),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.weight(1f).height(44.dp),
        ) {
            Text(
                primaryLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
        Button(
            onClick = onSecondary,
            enabled = secondaryEnabled,
            shape = RoundedCornerShape(percent = 50),
            colors = ButtonDefaults.buttonColors(
                containerColor = DialogBg,
                contentColor = Ink,
                disabledContainerColor = Color(0xFFEDEDF0),
                disabledContentColor = InkTertiary,
            ),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.weight(1f).height(44.dp),
        ) {
            Text(
                secondaryLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

private fun normalizeRemoteDir(value: String): String {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return DEFAULT_REMOTE_DIR
    val withSlash = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    return if (withSlash.length > 1) withSlash.trimEnd('/') else withSlash
}
