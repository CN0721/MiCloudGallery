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
import androidx.compose.material3.AlertDialog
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
import com.micloud.gallery.data.NasDiscovered
import com.micloud.gallery.data.NasEntry
import com.micloud.gallery.data.NasProtocol
import com.micloud.gallery.data.NasTarget
import com.micloud.gallery.data.Photo
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import java.util.UUID

private val AccentBlue = Color(0xFF3B82F6)
private val CardShape = RoundedCornerShape(20.dp)

@Composable
fun NasScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Settings) }
    val nas = state.nas
    var tab by remember { mutableStateOf(0) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var localNotice by remember { mutableStateOf<String?>(null) }

    var name by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf(NasProtocol.WEBDAV) }
    var host by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var useHttps by remember { mutableStateOf(true) }
    var fingerprint by remember { mutableStateOf("") }

    var selectedPhotos by remember { mutableStateOf(setOf<String>()) }
    var selectedRemote by remember { mutableStateOf(setOf<String>()) }
    var loadedTargetId by remember { mutableStateOf<String?>(null) }

    fun loadTarget(t: NasTarget?) {
        name = t?.name.orEmpty()
        protocol = t?.protocol ?: NasProtocol.WEBDAV
        host = t?.host.orEmpty()
        portText = t?.port?.takeIf { it > 0 }?.toString().orEmpty()
        path = t?.path.orEmpty()
        username = t?.username.orEmpty()
        password = t?.password.orEmpty()
        domain = t?.domain.orEmpty()
        useHttps = t?.useHttps ?: true
        fingerprint = t?.trustFingerprint.orEmpty()
        localNotice = null
        loadedTargetId = null
    }

    fun buildTarget(idOverride: String? = null): NasTarget {
        val defaultPort = when (protocol) {
            NasProtocol.SMB -> 445
            NasProtocol.WEBDAV -> if (useHttps) 443 else 80
        }
        return NasTarget(
            id = idOverride ?: selectedId.orEmpty(),
            name = name.trim().ifBlank { host.trim() },
            protocol = protocol,
            host = host.trim(),
            port = portText.trim().toIntOrNull() ?: defaultPort,
            path = path.trim(),
            username = username.trim(),
            password = password,
            domain = domain.trim(),
            useHttps = useHttps,
            trustFingerprint = fingerprint.trim(),
        )
    }

    fun saveCurrent(testAfter: Boolean): Boolean {
        if (host.isBlank()) {
            localNotice = "请填写服务器主机地址"
            return false
        }
        val id = selectedId ?: UUID.randomUUID().toString().also { selectedId = it }
        val target = buildTarget(id)
        vm.nasSaveTarget(target)
        localNotice = "已保存"
        if (testAfter) vm.nasTest(target)
        return true
    }

    LaunchedEffect(nas.targets) {
        if (selectedId == null || nas.targets.none { it.id == selectedId }) {
            val first = nas.targets.firstOrNull()
            selectedId = first?.id
            if (first != null) loadTarget(first)
        }
    }

    val activeTarget = nas.targets.firstOrNull { it.id == selectedId }

    LaunchedEffect(activeTarget?.id, tab) {
        if (tab == 1 && activeTarget != null && loadedTargetId != activeTarget.id && !nas.loadingRemote) {
            loadedTargetId = activeTarget.id
            vm.nasClearRemote()
            vm.nasList(activeTarget, "")
        }
    }
    val remoteFiles = remember(nas.remoteEntries) { nas.remoteEntries.filter { !it.isDir } }
    LaunchedEffect(remoteFiles) {
        selectedRemote = selectedRemote.intersect(remoteFiles.map { it.name }.toSet())
    }

    val certPrompt = nas.certFingerprint
    if (certPrompt != null) {
        AlertDialog(
            onDismissRequest = { vm.nasClearFingerprintPrompt() },
            containerColor = DialogBg,
            title = { Text("信任服务器证书？", fontWeight = FontWeight.SemiBold, color = Ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("请核对服务器返回的证书指纹：", fontSize = 13.sp, color = InkSecondary)
                    Text(certPrompt, fontSize = 12.sp, color = Ink, fontWeight = FontWeight.Medium)
                    Text("确认后仅对当前连接固定信任此指纹。", fontSize = 12.sp, color = InkSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = selectedId ?: UUID.randomUUID().toString().also { selectedId = it }
                    fingerprint = certPrompt
                    vm.nasTrustCertificate(buildTarget(id), certPrompt)
                }) { Text("信任并测试", color = AccentBlue, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { vm.nasClearFingerprintPrompt() }) { Text("取消") }
            },
        )
    }

    SettingsScaffold(
        title = "NAS 存储",
        onBack = { vm.navigate(Screen.Settings) },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            NasConnectionCard(
                targets = nas.targets,
                selectedId = selectedId,
                testing = nas.testing,
                busy = nas.busy,
                status = localNotice ?: nas.status,
                protocol = protocol,
                name = name,
                host = host,
                portText = portText,
                path = path,
                username = username,
                password = password,
                domain = domain,
                useHttps = useHttps,
                fingerprint = fingerprint,
                discovering = nas.discovering,
                discovered = nas.discovered,
                onSelectTarget = { t -> selectedId = t.id; vm.nasClearRemote(); loadTarget(t) },
                onNewTarget = { selectedId = null; loadTarget(null) },
                onName = { name = it; localNotice = null },
                onProtocol = { protocol = it; portText = ""; localNotice = null },
                onHost = { host = it; localNotice = null },
                onPort = { portText = it.filter { ch -> ch.isDigit() } },
                onPath = { path = it },
                onUsername = { username = it },
                onPassword = { password = it },
                onDomain = { domain = it },
                onUseHttps = { useHttps = it; portText = "" },
                onFingerprint = { fingerprint = it },
                onSaveTest = { saveCurrent(testAfter = true) },
                onSaveOnly = { saveCurrent(testAfter = false) },
                onFetchCert = {
                    if (host.isBlank()) localNotice = "请填写服务器主机地址" else vm.nasFetchFingerprint(buildTarget())
                },
                onDelete = {
                    if (selectedId != null) {
                        vm.nasDeleteTarget(selectedId!!)
                        selectedId = null
                        loadTarget(null)
                    }
                },
                onDiscover = { vm.nasDiscover() },
                onPickDiscovered = { item ->
                    selectedId = null
                    loadTarget(null)
                    protocol = item.protocol
                    host = item.host
                    portText = item.port.toString()
                    name = item.name
                    if (item.protocol == NasProtocol.WEBDAV) useHttps = item.port == 443 || item.port == 8443
                    localNotice = "已填入发现的服务，请补充账号后保存"
                },
            )

            if (nas.busy) {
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
                            "${(((nas.progress ?: 0f).coerceIn(0f, 1f)) * 100).toInt()}%",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = InkSecondary,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (nas.progress ?: 0f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(percent = 50)),
                        color = AccentBlue,
                        trackColor = Color(0xFFE4E6EC),
                    )
                    val progressText = nas.progressText
                    if (!progressText.isNullOrBlank()) {
                        Text(progressText, fontSize = 12.sp, lineHeight = 17.sp, color = InkSecondary)
                    }
                }
            }

            NasTabSwitcher(selectedTab = tab, onSelect = {
                tab = it
                selectedRemote = emptySet()
            })

            if (tab == 0) {
                NasUploadSection(
                    photos = state.photos,
                    selected = selectedPhotos,
                    target = activeTarget,
                    busy = nas.busy,
                    onToggle = { id ->
                        selectedPhotos = if (id in selectedPhotos) selectedPhotos - id else selectedPhotos + id
                    },
                    onSelectAll = { selectedPhotos = state.photos.map { it.id }.toSet() },
                    onClearAll = { selectedPhotos = emptySet() },
                    onUploadSelected = {
                        val list = state.photos.filter { it.id in selectedPhotos }
                        if (activeTarget != null && list.isNotEmpty()) vm.nasUploadPhotos(activeTarget, list, nas.remotePath)
                    },
                    onUploadAll = {
                        if (activeTarget != null && state.photos.isNotEmpty()) vm.nasUploadPhotos(activeTarget, state.photos, nas.remotePath)
                    },
                )
            } else {
                NasDownloadSection(
                    target = activeTarget,
                    entries = nas.remoteEntries,
                    remotePath = nas.remotePath,
                    loading = nas.loadingRemote,
                    selected = selectedRemote,
                    busy = nas.busy,
                    onRefresh = { activeTarget?.let { vm.nasList(it, nas.remotePath) } },
                    onGoUp = {
                        activeTarget?.let { t ->
                            val up = nas.remotePath.trim('/').substringBeforeLast('/', "")
                            vm.nasList(t, up)
                        }
                    },
                    onOpenDir = { entry ->
                        activeTarget?.let { t ->
                            val base = nas.remotePath.trim('/')
                            val targetPath = if (base.isEmpty()) entry.name else "$base/${entry.name}"
                            vm.nasList(t, targetPath)
                        }
                    },
                    onToggle = { name ->
                        selectedRemote = if (name in selectedRemote) selectedRemote - name else selectedRemote + name
                    },
                    onSelectAll = { selectedRemote = remoteFiles.map { it.name }.toSet() },
                    onClearAll = { selectedRemote = emptySet() },
                    onDownloadSelected = {
                        if (activeTarget != null) {
                            val chosen = nas.remoteEntries.filter { !it.isDir && it.name in selectedRemote }
                            if (chosen.isNotEmpty()) vm.nasDownloadEntries(activeTarget, chosen, nas.remotePath)
                        }
                    },
                    onDownloadAll = {
                        if (activeTarget != null) {
                            val all = nas.remoteEntries.filter { !it.isDir }
                            if (all.isNotEmpty()) vm.nasDownloadEntries(activeTarget, all, nas.remotePath)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun NasConnectionCard(
    targets: List<NasTarget>,
    selectedId: String?,
    testing: Boolean,
    busy: Boolean,
    status: String?,
    protocol: NasProtocol,
    name: String,
    host: String,
    portText: String,
    path: String,
    username: String,
    password: String,
    domain: String,
    useHttps: Boolean,
    fingerprint: String,
    discovering: Boolean,
    discovered: List<NasDiscovered>,
    onSelectTarget: (NasTarget) -> Unit,
    onNewTarget: () -> Unit,
    onName: (String) -> Unit,
    onProtocol: (NasProtocol) -> Unit,
    onHost: (String) -> Unit,
    onPort: (String) -> Unit,
    onPath: (String) -> Unit,
    onUsername: (String) -> Unit,
    onPassword: (String) -> Unit,
    onDomain: (String) -> Unit,
    onUseHttps: (Boolean) -> Unit,
    onFingerprint: (String) -> Unit,
    onSaveTest: () -> Unit,
    onSaveOnly: () -> Unit,
    onFetchCert: () -> Unit,
    onDelete: () -> Unit,
    onDiscover: () -> Unit,
    onPickDiscovered: (NasDiscovered) -> Unit,
) {
    val locked = busy || testing
    val isError = status != null && listOf("失败", "错误", "无法", "中断").any { status.contains(it) }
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
                Text("WebDAV / SMB2 多目标连接", fontSize = 12.sp, color = InkSecondary)
            }
            if (testing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = AccentBlue)
                    Spacer(Modifier.width(6.dp))
                    Text("测试中", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = AccentBlue)
                }
            }
        }

        if (targets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                targets.forEach { t ->
                    val selected = t.id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) Color(0xFFEAF1FF) else DialogBg)
                            .border(
                                1.dp,
                                if (selected) AccentBlue.copy(alpha = 0.55f) else Color.Transparent,
                                RoundedCornerShape(12.dp),
                            )
                            .clickable(enabled = !locked) { onSelectTarget(t) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (t.protocol == NasProtocol.SMB) "SMB" else if (t.useHttps) "HTTPS" else "HTTP",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) AccentBlue else InkSecondary,
                        )
                        Spacer(Modifier.width(9.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                t.name.ifBlank { t.host },
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${t.host}:${t.port}${t.path}",
                                fontSize = 11.5.sp,
                                color = InkTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("新连接", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
            TextButton(
                onClick = onNewTarget,
                enabled = !locked,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text("清空表单", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = AccentBlue)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(DialogBg)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            NasProtocolPill("WebDAV", protocol == NasProtocol.WEBDAV, Modifier.weight(1f)) { onProtocol(NasProtocol.WEBDAV) }
            NasProtocolPill("SMB2 / SMB3", protocol == NasProtocol.SMB, Modifier.weight(1f)) { onProtocol(NasProtocol.SMB) }
        }

        SyncField(
            label = "名称（可选）",
            value = name,
            placeholder = host.ifBlank { "例如：家里 NAS" },
            enabled = !locked,
            onValueChange = onName,
        )
        SyncField(
            label = "主机地址",
            value = host,
            placeholder = "192.168.1.10 或 nas.local",
            enabled = !locked,
            keyboardType = KeyboardType.Uri,
            onValueChange = onHost,
        )
        SyncField(
            label = "端口",
            value = portText,
            placeholder = if (protocol == NasProtocol.SMB) "445" else if (useHttps) "443" else "80",
            enabled = !locked,
            keyboardType = KeyboardType.Number,
            onValueChange = onPort,
        )
        SyncField(
            label = if (protocol == NasProtocol.SMB) "共享名/子目录" else "WebDAV 路径",
            value = path,
            placeholder = if (protocol == NasProtocol.SMB) "share/Photos" else "/dav",
            enabled = !locked,
            onValueChange = onPath,
        )
        SyncField(
            label = "用户名",
            value = username,
            placeholder = if (protocol == NasProtocol.SMB) "DOMAIN\\user 或 user" else "WebDAV 用户名",
            enabled = !locked,
            onValueChange = onUsername,
        )
        SyncField(
            label = "密码",
            value = password,
            placeholder = "密码",
            enabled = !locked,
            password = true,
            onValueChange = onPassword,
        )
        if (protocol == NasProtocol.SMB) {
            SyncField(
                label = "域（可选）",
                value = domain,
                placeholder = "DOMAIN",
                enabled = !locked,
                onValueChange = onDomain,
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DialogBg)
                    .clickable(enabled = !locked) { onUseHttps(!useHttps) }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ring = RoundedCornerShape(6.dp)
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(ring)
                        .background(if (useHttps) AccentBlue else Color.Transparent)
                        .border(1.5.dp, if (useHttps) AccentBlue else Color(0xFFC7C7CC), ring),
                    contentAlignment = Alignment.Center,
                ) {
                    if (useHttps) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lucide_check),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                Spacer(Modifier.width(9.dp))
                Text("使用 HTTPS", fontSize = 13.5.sp, color = Ink)
            }
            if (!useHttps) {
                Text(
                    "当前使用 HTTP 明文传输账号与文件，请仅在可信局域网使用。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Color(0xFFD04141),
                )
            } else {
                SyncField(
                    label = "已信任证书 SHA-256（可留空）",
                    value = fingerprint,
                    placeholder = "AA:BB:CC:...",
                    enabled = !locked,
                    onValueChange = onFingerprint,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = onFetchCert,
                        enabled = !locked,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp),
                    ) {
                        Text("获取证书指纹", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = AccentBlue)
                    }
                    Text("用于自签 HTTPS 证书，确认前不会信任", fontSize = 11.5.sp, color = InkTertiary)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("局域网发现", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
            TextButton(
                onClick = onDiscover,
                enabled = !locked && !discovering,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) {
                Text(if (discovering) "搜索中…" else "搜索 SMB / WebDAV", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = AccentBlue)
            }
        }
        if (discovered.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                discovered.forEach { d ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(DialogBg)
                            .clickable(enabled = !locked) { onPickDiscovered(d) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (d.protocol == NasProtocol.SMB) "SMB" else "WebDAV",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentBlue,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.name, fontSize = 13.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${d.host}:${d.port}", fontSize = 11.5.sp, color = InkTertiary)
                        }
                        Text("填入", fontSize = 12.sp, color = AccentBlue, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        Button(
            onClick = onSaveTest,
            enabled = !locked,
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
            Text(if (testing) "正在测试…" else "保存并测试", fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onSaveOnly,
                enabled = !locked,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) { Text("仅保存", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = AccentBlue) }
            if (selectedId != null) {
                TextButton(
                    onClick = onDelete,
                    enabled = !locked,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp),
                ) { Text("删除连接", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFFD04141)) }
            }
        }
        if (!status.isNullOrBlank()) {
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
private fun NasProtocolPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .border(1.dp, if (selected) Color(0xFFE6E6EB) else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Ink else InkSecondary,
        )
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
private fun NasTabSwitcher(selectedTab: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(squircle(24.dp))
            .background(SurfaceGray)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        NasTabPill("上传到 NAS", selectedTab == 0, Modifier.weight(1f)) { onSelect(0) }
        NasTabPill("从 NAS 下载", selectedTab == 1, Modifier.weight(1f)) { onSelect(1) }
    }
}

@Composable
private fun NasTabPill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .border(1.dp, if (selected) Color(0xFFE6E6EB) else Color.Transparent, RoundedCornerShape(16.dp))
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
private fun NasSelectionHeader(
    selectedCount: Int,
    totalCount: Int,
    enabled: Boolean,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
) {
    val canSelectAll = enabled && totalCount > 0
    val canClear = enabled && selectedCount > 0
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("已选 $selectedCount / $totalCount", fontSize = 12.sp, color = InkSecondary, modifier = Modifier.weight(1f))
        TextButton(
            onClick = onSelectAll,
            enabled = canSelectAll,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp),
        ) { Text("全选", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (canSelectAll) AccentBlue else InkTertiary) }
        TextButton(
            onClick = onClearAll,
            enabled = canClear,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp),
        ) { Text("取消全选", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (canClear) InkSecondary else InkTertiary) }
    }
}

@Composable
private fun NasUploadSection(
    photos: List<Photo>,
    selected: Set<String>,
    target: NasTarget?,
    busy: Boolean,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onUploadSelected: () -> Unit,
    onUploadAll: () -> Unit,
) {
    val enabled = !busy && target != null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(SurfaceGray)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Text("选择要上传的云照片", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(2.dp))
            Text(
                if (target == null) "请先在上方保存并选择一个连接" else "上传到 ${target.name.ifBlank { target.host }}",
                fontSize = 12.sp,
                color = InkSecondary,
            )
        }
        NasSelectionHeader(
            selectedCount = selected.size,
            totalCount = photos.size,
            enabled = enabled,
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
                        NasUploadPhotoCell(
                            photo = photo,
                            selected = photo.id in selected,
                            enabled = enabled,
                            onClick = { onToggle(photo.id) },
                        )
                    }
                }
            }
        }
        NasActionButtonRow(
            primaryLabel = "上传所选 (${selected.size})",
            primaryEnabled = enabled && selected.isNotEmpty(),
            onPrimary = onUploadSelected,
            secondaryLabel = "全部上传",
            secondaryEnabled = enabled && photos.isNotEmpty(),
            onSecondary = onUploadAll,
        )
    }
}

@Composable
private fun NasUploadPhotoCell(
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
            Image(bitmap = image, contentDescription = photo.displayName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (photo.isVideo) "视频" else "照片", fontSize = 11.sp, color = InkTertiary)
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
private fun NasDownloadSection(
    target: NasTarget?,
    entries: List<NasEntry>,
    remotePath: String,
    loading: Boolean,
    selected: Set<String>,
    busy: Boolean,
    onRefresh: () -> Unit,
    onGoUp: () -> Unit,
    onOpenDir: (NasEntry) -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearAll: () -> Unit,
    onDownloadSelected: () -> Unit,
    onDownloadAll: () -> Unit,
) {
    val files = remember(entries) { entries.filter { !it.isDir } }
    val selectedCount = files.count { it.name in selected }
    val enabled = !busy && target != null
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
                Text("NAS 文件", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (target == null) "请先在上方保存并选择一个连接" else "目录可进入，文件可勾选下载",
                    fontSize = 12.sp,
                    color = InkSecondary,
                )
            }
            Button(
                onClick = onRefresh,
                enabled = !busy && !loading && target != null,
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
                    CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = InkSecondary)
                    Spacer(Modifier.width(6.dp))
                    Text("刷新中", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = InkSecondary)
                } else {
                    Text("刷新", fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(DialogBg)
                .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "/${remotePath}",
                fontSize = 12.5.sp,
                color = InkSecondary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TextButton(
                onClick = onGoUp,
                enabled = enabled && !loading && remotePath.isNotEmpty(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(32.dp),
            ) { Text("上级", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = AccentBlue) }
        }
        NasSelectionHeader(
            selectedCount = selectedCount,
            totalCount = files.size,
            enabled = enabled,
            onSelectAll = onSelectAll,
            onClearAll = onClearAll,
        )
        when {
            loading && entries.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(14.dp)).background(DialogBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AccentBlue)
                        Spacer(Modifier.width(8.dp))
                        Text("正在读取 NAS 目录…", fontSize = 12.5.sp, color = InkSecondary)
                    }
                }
            }
            target == null || entries.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(14.dp)).background(DialogBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (target == null) "请先在上方保存并选择连接" else "目录为空，点击刷新加载",
                        fontSize = 12.5.sp,
                        color = InkSecondary,
                    )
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
                        key = { entry -> (if (entry.isDir) "d:" else "f:") + entry.name },
                    ) { entry ->
                        NasRemoteRow(
                            entry = entry,
                            selected = !entry.isDir && entry.name in selected,
                            enabled = enabled,
                            onOpenDir = { onOpenDir(entry) },
                            onToggle = { onToggle(entry.name) },
                        )
                    }
                }
            }
        }
        NasActionButtonRow(
            primaryLabel = "下载所选 ($selectedCount)",
            primaryEnabled = enabled && selectedCount > 0,
            onPrimary = onDownloadSelected,
            secondaryLabel = "全部下载",
            secondaryEnabled = enabled && files.isNotEmpty(),
            onSecondary = onDownloadAll,
        )
    }
}

@Composable
private fun NasRemoteRow(
    entry: NasEntry,
    selected: Boolean,
    enabled: Boolean,
    onOpenDir: () -> Unit,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(DialogBg)
            .clickable(enabled = enabled) { if (entry.isDir) onOpenDir() else onToggle() }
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
                if (entry.isDir) "目录 · 点击进入" else formatBytes(entry.size),
                fontSize = 11.5.sp,
                color = InkTertiary,
            )
        }
        Spacer(Modifier.width(10.dp))
        if (entry.isDir) {
            Text(
                "›",
                fontSize = 18.sp,
                color = InkTertiary,
                modifier = Modifier.padding(horizontal = 4.dp),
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
private fun NasActionButtonRow(
    primaryLabel: String,
    primaryEnabled: Boolean,
    onPrimary: () -> Unit,
    secondaryLabel: String,
    secondaryEnabled: Boolean,
    onSecondary: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
            Text(primaryLabel, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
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
            Text(secondaryLabel, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}
