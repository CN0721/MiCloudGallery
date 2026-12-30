package com.micloud.gallery

import com.micloud.gallery.ui.SharedNavScope
import com.micloud.gallery.ui.LocalSharedNavScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import com.micloud.gallery.ui.NasScreen
import com.micloud.gallery.ui.DividerColor
import com.micloud.gallery.ui.InkSecondary
import com.micloud.gallery.ui.Ink
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.foundation.border
import com.micloud.gallery.ui.RecycleBinScreen
import com.micloud.gallery.data.DownloadQueue
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxWidth
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.ui.Haptics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedVisibility
import com.micloud.gallery.ui.HeroZoomOverlay
import com.micloud.gallery.ui.DeveloperScreen
import com.micloud.gallery.ui.DeveloperLogsScreen
import com.micloud.gallery.ui.OssLicensesScreen
import com.micloud.gallery.ui.FeedbackScreen
import com.micloud.gallery.ui.OpenListScreen
import com.micloud.gallery.ui.StorageScreen
import com.micloud.gallery.ui.DialogBg
import com.micloud.gallery.ui.PageBg
import com.micloud.gallery.ui.theme.AppTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.micloud.gallery.data.UiPrefs
import com.micloud.gallery.ui.AboutScreen
import com.micloud.gallery.ui.AccountScreen
import com.micloud.gallery.ui.DISCLAIMER_TEXT
import com.micloud.gallery.ui.AlbumDetailScreen
import com.micloud.gallery.ui.AlbumPickerDialog
import com.micloud.gallery.ui.AppSettingsScreen
import com.micloud.gallery.ui.HomeScreen
import com.micloud.gallery.ui.LoginScreen
import com.micloud.gallery.ui.SettingsScreen
import com.micloud.gallery.ui.ViewerScreen
import com.micloud.gallery.ui.theme.MiCloudTheme
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen

class MainActivity : ComponentActivity() {
    private var sharedUris by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.micloud.gallery.data.AppLogger.init(this)
        CrashReporter.install(this)
        collectSharedIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            ),
        )
        run {
            val prefs = UiPrefs(this)
            val sysDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            AppTheme.dark = when (prefs.themeMode()) {
                "dark" -> true
                "light" -> false
                else -> sysDark
            }
        }
        setContent {
            MiCloudTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = PageBg,
                ) {
                    MiCloudApp(
                        sharedUris = sharedUris,
                        onSharedConsumed = { sharedUris = emptyList() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        collectSharedIntent(intent)
    }

    private fun collectSharedIntent(raw: Intent?) {
        val action = raw?.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return
        val uris = LinkedHashSet<Uri>()
        val stream = raw.extras?.get(Intent.EXTRA_STREAM)
        when (stream) {
            is Uri -> uris.add(stream)
            is ArrayList<*> -> stream.forEach { if (it is Uri) uris.add(it) }
            is Array<*> -> stream.forEach { if (it is Uri) uris.add(it) }
        }
        raw.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { uris.add(it) }
        }
        if (uris.isNotEmpty()) {
            sharedUris = sharedUris + uris
        }
        raw.removeExtra(Intent.EXTRA_STREAM)
        raw.clipData = null
        setIntent(Intent(Intent.ACTION_MAIN))
    }
}

private fun screenDepth(screen: Screen): Int = when (screen) {
    is Screen.Home -> 0
    is Screen.AlbumDetail, is Screen.Settings -> 1
    is Screen.Viewer, is Screen.Account, is Screen.AppSettings, is Screen.About -> 2
    is Screen.Storage, is Screen.OpenList, is Screen.Nas, is Screen.Feedback, is Screen.OssLicenses, is Screen.Developer, is Screen.RecycleBin -> 3
    is Screen.DeveloperLogs -> 4
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun MiCloudApp(
    vm: GalleryViewModel = viewModel(),
    sharedUris: List<Uri> = emptyList(),
    onSharedConsumed: () -> Unit = {},
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val downloadQueue by DownloadQueue.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var crashText by remember { mutableStateOf(CrashReporter.read(context)) }
    val prefs = remember { UiPrefs(context) }
    var disclaimerAccepted by remember { mutableStateOf(prefs.disclaimerAccepted()) }
    val appVersionCode = remember {
        runCatching {
            val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            if (android.os.Build.VERSION.SDK_INT >= 28) pkg.longVersionCode.toInt() else pkg.versionCode
        }.getOrDefault(0)
    }
    var showChangelogDialog by remember { mutableStateOf(false) }
    LaunchedEffect(sharedUris, disclaimerAccepted) {
        if (sharedUris.isNotEmpty() && disclaimerAccepted) {
            vm.receiveSharedUris(sharedUris)
            onSharedConsumed()
        }
    }
    LaunchedEffect(showChangelogDialog) {
        if (showChangelogDialog) vm.refreshChangelog()
    }
    LaunchedEffect(disclaimerAccepted, state.showChangelog, appVersionCode) {
        if (!disclaimerAccepted) return@LaunchedEffect
        val lastSeen = prefs.lastSeenVersionCode()
        if (!state.showChangelog) {
            if (lastSeen != appVersionCode) prefs.setLastSeenVersionCode(appVersionCode)
            showChangelogDialog = false
        } else if (lastSeen < appVersionCode) {
            showChangelogDialog = true
        }
    }
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (state.themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }
    SideEffect {
        AppTheme.dark = darkTheme
        Haptics.level = state.hapticLevel
        (context as? ComponentActivity)?.let { act ->
            act.enableEdgeToEdge(
                statusBarStyle = if (darkTheme) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
                navigationBarStyle = if (darkTheme) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            )
        }
    }

    // 列表滚动位置在页面切换/进入详情/设置后保持
    val photoGridState = remember(state.userId) { LazyGridState() }
    val albumListState = remember(state.userId) { LazyListState() }
    val albumGridState = remember(state.userId) { LazyGridState() }
    var albumScrollKey by remember(state.userId) { mutableStateOf<String?>(null) }

    LaunchedEffect(state.screen) {
        val s = state.screen
        if (s is Screen.AlbumDetail && albumScrollKey != s.album.id) {
            albumScrollKey = s.album.id
            albumGridState.scrollToItem(0)
        }
    }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.consumeMessage()
    }

    if (!disclaimerAccepted) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
            containerColor = DialogBg,
            title = { Text("免责声明", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        DISCLAIMER_TEXT,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = Color(0xFF3A3A3E),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.setDisclaimerAccepted()
                    disclaimerAccepted = true
                }) { Text("我已阅读并同意") }
            },
            dismissButton = {
                TextButton(onClick = { (context as? Activity)?.finish() }) { Text("不同意并退出") }
            },
        )
    }

    if (showChangelogDialog) {
        AlertDialog(
            onDismissRequest = {
                prefs.setLastSeenVersionCode(appVersionCode)
                showChangelogDialog = false
            },
            containerColor = DialogBg,
            title = {
                Text(
                    "更新内容 · v${state.changelog.versionName}",
                    fontWeight = FontWeight.Bold,
                    color = com.micloud.gallery.ui.Ink,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "本次更新带来了以下改进：",
                        fontSize = 12.5.sp,
                        color = com.micloud.gallery.ui.InkSecondary,
                    )
                    val sections = listOf(
                        "重磅更新" to state.changelog.major,
                        "更多新功能" to state.changelog.more,
                        "体验优化" to state.changelog.improvements,
                    ).filter { it.second.isNotEmpty() }
                    sections.forEachIndexed { index, (title, items) ->
                        Spacer(Modifier.size(if (index == 0) 14.dp else 10.dp))
                        Text(
                            title,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = com.micloud.gallery.ui.Ink,
                        )
                        Spacer(Modifier.size(8.dp))
                        items.forEach { line ->
                            Row(Modifier.padding(bottom = 8.dp)) {
                                Text("•", fontSize = 13.sp, color = com.micloud.gallery.ui.InkSecondary, modifier = Modifier.width(14.dp))
                                Text(
                                    line,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    color = com.micloud.gallery.ui.InkSecondary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.setLastSeenVersionCode(appVersionCode)
                    showChangelogDialog = false
                }) {
                    Text("知道了", color = Color(0xFF3F6DF2), fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    crashText?.let { text ->
        AlertDialog(
            onDismissRequest = {
                CrashReporter.clear(context)
                crashText = null
            },
            containerColor = DialogBg,
            title = { Text("上次运行发生崩溃") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectionContainer {
                        Text(
                            text,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color(0xFF1A1A1E),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("崩溃日志", text))
                    }
                    CrashReporter.clear(context)
                    crashText = null
                }) { Text("复制") }
            },
            dismissButton = {
                TextButton(onClick = {
                    CrashReporter.clear(context)
                    crashText = null
                }) { Text("关闭") }
            },
        )
    }

    Box(Modifier.fillMaxSize().background(PageBg)) {
        AnimatedContent(
            targetState = state.loggedIn,
            transitionSpec = {
                fadeIn(tween(320)) togetherWith fadeOut(tween(220))
            },
            label = "auth",
            modifier = Modifier.fillMaxSize(),
        ) { loggedIn ->
            if (!loggedIn) {
                LoginScreen(state, vm)
            } else {
                SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                    val sharedScope = this
                    AnimatedContent(
                        targetState = state.screen,
                        transitionSpec = {
                            val accountTransition =
                                (initialState == Screen.Settings && targetState == Screen.Account) ||
                                    (initialState == Screen.Account && targetState == Screen.Settings)
                            val toViewer = targetState is Screen.Viewer &&
                                (initialState is Screen.Home || initialState is Screen.AlbumDetail)
                            val fromViewer = initialState is Screen.Viewer &&
                                (targetState is Screen.Home || targetState is Screen.AlbumDetail)
                            if (accountTransition) {
                                fadeIn(tween(200)) togetherWith fadeOut(tween(180))
                            } else if (toViewer || fromViewer) {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            } else {
                                val forward = screenDepth(targetState) >= screenDepth(initialState)
                                val ease = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                                val enter = slideInHorizontally(
                                    animationSpec = tween(260, easing = ease),
                                ) { width -> if (forward) width / 4 else -width / 4 } +
                                    fadeIn(tween(200, easing = ease))
                                val exit = slideOutHorizontally(
                                    animationSpec = tween(200, easing = ease),
                                ) { width -> if (forward) -width / 6 else width / 6 } +
                                    fadeOut(tween(150, easing = ease))
                                enter togetherWith exit
                            }
                        },
                        label = "screen",
                        modifier = Modifier.fillMaxSize(),
                    ) { screen ->
                        val visibilityScope = this
                        CompositionLocalProvider(
                            LocalSharedNavScope provides SharedNavScope(sharedScope, visibilityScope)
                        ) {
                            when (screen) {
                                is Screen.Home -> HomeScreen(state, vm, photoGridState, albumListState)
                                is Screen.AlbumDetail -> AlbumDetailScreen(
                                    state = state,
                                    vm = vm,
                                    album = screen.album,
                                    gridState = albumGridState,
                                )
                                is Screen.Viewer -> ViewerScreen(state, vm, screen)
                                is Screen.Settings -> SettingsScreen(state, vm)
                                is Screen.Account -> AccountScreen(state, vm)
                                is Screen.AppSettings -> AppSettingsScreen(state, vm)
                                is Screen.About -> AboutScreen(state, vm)
                                is Screen.Storage -> StorageScreen(state, vm)
                                is Screen.OpenList -> OpenListScreen(state, vm)
                                is Screen.Nas -> NasScreen(state, vm)
                                is Screen.Feedback -> FeedbackScreen(state, vm)
                                is Screen.OssLicenses -> OssLicensesScreen(state, vm)
                                is Screen.Developer -> DeveloperScreen(state, vm)
                                is Screen.DeveloperLogs -> DeveloperLogsScreen(vm)
                                is Screen.RecycleBin -> RecycleBinScreen(state, vm)
                            }
                        }
                    }
                }
            }
        }

        TransferBanner(
            state = state,
            downloadQueue = downloadQueue,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, bottom = 86.dp),
        )

        if (state.sharePickerOpen) {
            AlbumPickerDialog(
                title = "上传 ${state.pendingShareUris.size} 项到哪个相册",
                albums = state.albums,
                loading = state.albumsLoading,
                error = state.albumsError,
                onRetry = { vm.retryAlbums() },
                onDismiss = { vm.cancelShareUpload() },
                onPick = { album -> vm.uploadShared(state.pendingShareUris, album.id) },
            )
        }

        HeroZoomOverlay()

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 0.dp)
                .padding(bottom = 84.dp),
        ) { data ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(10.dp, RoundedCornerShape(18.dp), clip = false, ambientColor = Color(0x26000000), spotColor = Color(0x38000000))
                    .clip(RoundedCornerShape(18.dp))
                    .background(DialogBg)
                    .border(1.dp, DividerColor, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_info),
                    contentDescription = null,
                    tint = Color(0xFF3F6DF2),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    data.visuals.message,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = Ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}


@Composable
private fun TransferBanner(
    state: GalleryUiState,
    downloadQueue: com.micloud.gallery.data.DownloadQueueState,
    modifier: Modifier = Modifier,
) {
    val queueActive = downloadQueue.active
    val transfer = if (queueActive) {
        com.micloud.gallery.vm.TransferUi(
            active = true,
            title = "正在下载到本机相册",
            detail = downloadQueue.lastError?.let { "重试中：$it" }
                ?: downloadQueue.currentName.ifBlank { "${downloadQueue.completed + downloadQueue.failed}/${downloadQueue.total.coerceAtLeast(1)}" },
            progress = downloadQueue.overallProgress,
        )
    } else state.transfer
    val showBanner = transfer.active && state.screen !is Screen.Viewer && state.screen !is Screen.OpenList
    AnimatedVisibility(
        visible = showBanner,
        modifier = modifier.fillMaxWidth(),
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { it / 3 },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(8.dp, RoundedCornerShape(18.dp), clip = false, ambientColor = Color(0x22000000), spotColor = Color(0x33000000))
                .clip(RoundedCornerShape(18.dp))
                .background(DialogBg)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(transfer.title, fontSize = 13.5.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = com.micloud.gallery.ui.Ink, maxLines = 1)
                    if (!transfer.detail.isNullOrBlank()) {
                        Spacer(Modifier.size(2.dp))
                        Text(transfer.detail.orEmpty(), fontSize = 11.5.sp, color = com.micloud.gallery.ui.InkSecondary, maxLines = 1)
                    }
                }
                transfer.progress?.let { p ->
                    Spacer(Modifier.width(12.dp))
                    Text("${(p.coerceIn(0f, 1f) * 100).toInt()}%", fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = com.micloud.gallery.ui.Ink)
                }
            }
            Spacer(Modifier.size(9.dp))
            val p = transfer.progress
            if (p != null) {
                LinearProgressIndicator(
                    progress = { p.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = Color(0xFF3F6DF2),
                    trackColor = Color(0xFFE4E6EC),
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = Color(0xFF3F6DF2),
                    trackColor = Color(0xFFE4E6EC),
                )
            }
        }
    }
}
