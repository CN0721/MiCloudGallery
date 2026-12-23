package com.micloud.gallery

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import com.micloud.gallery.ui.AppSettingsScreen
import com.micloud.gallery.ui.HomeScreen
import com.micloud.gallery.ui.LoginScreen
import com.micloud.gallery.ui.SettingsScreen
import com.micloud.gallery.ui.ViewerScreen
import com.micloud.gallery.ui.theme.MiCloudTheme
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReporter.install(this)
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
        setContent {
            MiCloudTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color.White,
                ) {
                    MiCloudApp()
                }
            }
        }
    }
}

private fun screenDepth(screen: Screen): Int = when (screen) {
    is Screen.Home -> 0
    is Screen.AlbumDetail, is Screen.Settings -> 1
    is Screen.Viewer, is Screen.Account, is Screen.AppSettings, is Screen.About -> 2
}

@Composable
private fun MiCloudApp(vm: GalleryViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var crashText by remember { mutableStateOf(CrashReporter.read(context)) }
    val prefs = remember { UiPrefs(context) }
    var disclaimerAccepted by remember { mutableStateOf(prefs.disclaimerAccepted()) }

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
            containerColor = Color.White,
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

    crashText?.let { text ->
        AlertDialog(
            onDismissRequest = {
                CrashReporter.clear(context)
                crashText = null
            },
            containerColor = Color.White,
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

    Box(Modifier.fillMaxSize().background(Color.White)) {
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
                AnimatedContent(
                    targetState = state.screen,
                    transitionSpec = {
                        val forward = screenDepth(targetState) >= screenDepth(initialState)
                        val enter = slideInHorizontally(
                            animationSpec = tween(280, easing = FastOutSlowInEasing),
                        ) { width -> if (forward) width / 4 else -width / 4 } +
                            fadeIn(tween(240))
                        val exit = slideOutHorizontally(
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                        ) { width -> if (forward) -width / 6 else width / 6 } +
                            fadeOut(tween(170))
                        enter togetherWith exit
                    },
                    label = "screen",
                    modifier = Modifier.fillMaxSize(),
                ) { screen ->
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
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp),
        )
    }
}
