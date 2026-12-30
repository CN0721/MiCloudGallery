package com.micloud.gallery.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.micloud.gallery.R
import com.micloud.gallery.data.AppLogger
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val TerminalBg = Color(0xFF080A0D)
private val TerminalPanel = Color(0xFF0D1117)
private val TerminalField = Color(0xFF161B22)
private val TerminalBorder = Color(0xFF21262D)
private val TerminalText = Color(0xFFC9D1D9)
private val TerminalGreen = Color(0xFF7EE787)
private val TerminalCyan = Color(0xFF79C0FF)
private val TerminalYellow = Color(0xFFE3B341)
private val TerminalRed = Color(0xFFFF7B72)
private val TerminalPurple = Color(0xFFD2A8FF)
private val TerminalMuted = Color(0xFF8B949E)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DeveloperLogsScreen(vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.Developer) }
    val context = LocalContext.current
    val view = LocalView.current
    val activity = view.context as? Activity
    DisposableEffect(Unit) {
        val window = activity?.window
        if (window != null) {
            val c = WindowCompat.getInsetsController(window, view)
            c.isAppearanceLightStatusBars = false
            c.isAppearanceLightNavigationBars = false
        }
        onDispose {
            if (window != null) {
                val c = WindowCompat.getInsetsController(window, view)
                c.isAppearanceLightStatusBars = true
                c.isAppearanceLightNavigationBars = true
            }
        }
    }

    var raw by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("ALL") }
    var query by remember { mutableStateOf("") }
    var autoScroll by remember { mutableStateOf(true) }
    var paused by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    var injectOpen by remember { mutableStateOf(false) }
    var injectText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    fun copyToClipboard(text: String, message: String) {
        if (text.isBlank()) return
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("米云相册日志", text))
            hint = message
        }
    }

    LaunchedEffect(paused) {
        while (true) {
            if (!paused) raw = withContext(Dispatchers.IO) { AppLogger.snapshot() }
            delay(800)
        }
    }
    LaunchedEffect(hint) {
        val current = hint ?: return@LaunchedEffect
        delay(1500)
        if (hint == current) hint = null
    }

    val allLines: List<String> = remember(raw) { raw.lines().filter { it.isNotBlank() } }
    val lines: List<String> = remember(allLines, filter, query) {
        val q = query.trim()
        val matched = ArrayList<String>()
        for (line in allLines) {
            val tagOk = when (filter) {
                "HTTP" -> line.contains("[HTTP]")
                "API" -> line.contains("[API]")
                "ERROR" -> line.contains("ERROR") || line.contains("-> 4") || line.contains("-> 5")
                else -> true
            }
            if (!tagOk) continue
            if (q.isNotEmpty() && !line.contains(q, ignoreCase = true)) continue
            matched.add(line)
        }
        if (matched.size > 1200) matched.subList(matched.size - 1200, matched.size) else matched
    }
    val filtered = filter != "ALL" || query.isNotBlank()
    LaunchedEffect(lines.size, autoScroll, paused) {
        if (autoScroll && !paused && lines.isNotEmpty()) {
            runCatching { listState.scrollToItem(lines.lastIndex) }
        }
    }

    Box(Modifier.fillMaxSize().background(TerminalBg)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(42.dp).clip(CircleShape).clickable { vm.navigate(Screen.Developer) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_arrow_left),
                        contentDescription = "返回",
                        tint = Color(0xFFE6EDF3),
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("运行日志", color = Color(0xFFE6EDF3), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        "终端 · 实时日志（敏感参数已隐藏）",
                        color = TerminalMuted,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).clickable {
                        copyToClipboard(lines.joinToString("\n"), if (filtered) "已复制筛选结果" else "已复制全部日志")
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_copy),
                        contentDescription = "复制",
                        tint = TerminalCyan,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).clickable {
                        if (lines.isNotEmpty()) {
                            runCatching {
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "米云相册运行日志")
                                    putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
                                }
                                context.startActivity(Intent.createChooser(send, "分享运行日志"))
                            }
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_share),
                        contentDescription = "分享",
                        tint = TerminalGreen,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).clickable {
                        AppLogger.clear()
                        raw = ""
                        hint = "日志已清空"
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_trash),
                        contentDescription = "清空",
                        tint = TerminalRed,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(TerminalField)
                        .border(1.dp, TerminalBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_lucide_search),
                        contentDescription = null,
                        tint = TerminalMuted,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it.replace("\n", "") },
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = TerminalText,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        cursorBrush = SolidColor(TerminalGreen),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) {
                                    Text(
                                        "搜索日志内容…",
                                        color = TerminalMuted,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier.size(22.dp).clip(CircleShape).clickable { query = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lucide_x),
                                contentDescription = "清除搜索",
                                tint = TerminalMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(TerminalField)
                        .border(1.dp, TerminalBorder, RoundedCornerShape(8.dp))
                        .clickable { injectOpen = true }
                        .padding(horizontal = 9.dp, vertical = 8.dp),
                ) {
                    Text("注入", color = TerminalPurple, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf("ALL" to "全部", "HTTP" to "HTTP", "API" to "API", "ERROR" to "错误").forEach { (key, label) ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (filter == key) Color(0xFF1F6FEB) else TerminalField)
                            .clickable { filter = key }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Text(
                            label,
                            color = if (filter == key) Color.White else TerminalMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (paused) Color(0xFF3A2A12) else TerminalField)
                        .clickable { paused = !paused }
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                ) {
                    Text(
                        if (paused) "已暂停" else "实时",
                        color = if (paused) TerminalYellow else TerminalGreen,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(TerminalField)
                        .clickable { autoScroll = !autoScroll }
                        .padding(horizontal = 7.dp, vertical = 5.dp),
                ) {
                    Text(
                        if (autoScroll) "滚动:开" else "滚动:关",
                        color = if (autoScroll) TerminalGreen else TerminalMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            Box(Modifier.fillMaxWidth().height(1.dp).background(TerminalBorder))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(TerminalPanel)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    if (lines.isEmpty()) {
                        item {
                            Text(
                                if (raw.isBlank()) "$ 暂无日志，操作应用后会自动输出网络请求与接口错误…"
                                else "$ 没有匹配当前搜索或筛选条件的日志",
                                color = TerminalGreen,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 15.sp,
                            )
                        }
                    } else {
                        itemsIndexed(lines) { _, line ->
                            val color = when {
                                line.contains("[INJECT]") -> TerminalPurple
                                line.contains("ERROR") || line.contains("-> 4") || line.contains("-> 5") -> TerminalRed
                                line.contains("[API]") -> TerminalYellow
                                line.contains("[HTTP]") -> TerminalCyan
                                line.contains("-> 200") -> TerminalGreen
                                else -> TerminalText
                            }
                            Text(
                                highlightLine(line, query.trim(), color),
                                color = color,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.5.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClick = { copyToClipboard(line, "已复制该行") },
                                    )
                                    .padding(vertical = 1.dp),
                            )
                        }
                    }
                    item {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            if (paused) "|| 已暂停刷新（长按任意一行可复制）" else "> 实时监控中…（长按任意一行可复制）",
                            color = if (paused) TerminalYellow else TerminalGreen,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                        )
                    }
                }
            }
        }
        if (hint != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 26.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF30363D))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) {
                Text(hint.orEmpty(), color = Color.White, fontSize = 11.5.sp)
            }
        }
    }

    if (injectOpen) {
        AlertDialog(
            onDismissRequest = { injectOpen = false },
            containerColor = TerminalPanel,
            title = { Text("注入日志", color = Color(0xFFE6EDF3), fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        "手动写入一条日志，便于标记或测试日志页面。",
                        color = TerminalMuted,
                        fontSize = 11.5.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    BasicTextField(
                        value = injectText,
                        onValueChange = { if (it.length <= 500) injectText = it.replace("\n", " ") },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = TerminalText,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                        cursorBrush = SolidColor(TerminalGreen),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(TerminalField)
                            .border(1.dp, TerminalBorder, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        decorationBox = { inner ->
                            Box {
                                if (injectText.isEmpty()) {
                                    Text(
                                        "例如：测试标记 / 问题复现开始",
                                        color = TerminalMuted,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = injectText.isNotBlank(),
                    onClick = {
                        AppLogger.inject(injectText)
                        injectText = ""
                        injectOpen = false
                        paused = false
                        raw = AppLogger.snapshot()
                        autoScroll = true
                        hint = "已注入日志"
                    },
                ) {
                    Text("注入", color = TerminalPurple, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { injectOpen = false }) {
                    Text("取消", color = TerminalMuted)
                }
            },
        )
    }
}

private fun highlightLine(line: String, query: String, color: Color): AnnotatedString {
    if (query.isEmpty()) return AnnotatedString(line)
    val lowerLine = line.lowercase()
    val lowerQuery = query.lowercase()
    if (lowerQuery.isEmpty() || !lowerLine.contains(lowerQuery)) return AnnotatedString(line)
    return buildAnnotatedString {
        var cursor = 0
        while (cursor < line.length) {
            val idx = lowerLine.indexOf(lowerQuery, cursor)
            if (idx < 0) {
                append(line.substring(cursor))
                break
            }
            if (idx > cursor) append(line.substring(cursor, idx))
            val end = (idx + query.length).coerceAtMost(line.length)
            withStyle(
                SpanStyle(
                    color = Color(0xFFFFE08A),
                    background = Color(0x66E3B341),
                    fontWeight = FontWeight.Bold,
                )
            ) {
                append(line.substring(idx, end))
            }
            cursor = end
        }
    }
}
