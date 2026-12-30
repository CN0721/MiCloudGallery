package com.micloud.gallery.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

private enum class FeedbackKind(val label: String) {
    Issue("问题反馈"),
    Suggestion("功能建议"),
    Other("其他"),
}

private fun buildFeedbackText(
    kind: String,
    description: String,
    contact: String,
    versionName: String,
): String {
    val contactText = contact.ifBlank { "未填写" }
    return buildString {
        appendLine("[$kind]")
        appendLine(description)
        appendLine()
        appendLine("联系方式：$contactText")
        appendLine()
        appendLine("--- 设备信息 ---")
        appendLine("应用版本：$versionName")
        appendLine("设备型号：${Build.MODEL}")
        append("系统版本：Android ${Build.VERSION.RELEASE}")
    }
}

private fun urlEncode(value: String): String =
    URLEncoder.encode(value, StandardCharsets.UTF_8.name())

private fun copyToClipboard(context: Context, label: String, text: String) {
    runCatching {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

@Composable
fun FeedbackScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.About) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "未知"
        }.getOrDefault("未知")
    }
    var kind by remember { mutableStateOf(FeedbackKind.Issue) }
    var description by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }

    fun validatedText(): String? {
        val desc = description.trim()
        if (desc.isEmpty()) {
            error = "请先填写问题描述"
            return null
        }
        error = null
        return buildFeedbackText(kind.label, desc, contact.trim(), versionName)
    }

    SettingsScaffold(title = "问题反馈", onBack = { vm.navigate(Screen.About) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Text(
                "反馈类型",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FeedbackKind.entries.forEach { item ->
                    val selected = item == kind
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(if (selected) Ink else SurfaceGray)
                            .clickable { kind = item }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            item.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) Color.White else Ink,
                        )
                    }
                }
            }
            Spacer(Modifier.height(18.dp))

            Text(
                "问题描述",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (description.isEmpty()) {
                    Text(
                        "请描述遇到的问题或想要的功能…",
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = InkTertiary,
                    )
                }
                BasicTextField(
                    value = description,
                    onValueChange = {
                        description = it
                        if (error != null) error = null
                        copied = false
                    },
                    textStyle = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = Ink),
                    cursorBrush = SolidColor(Ink),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 112.dp),
                )
            }
            val currentError = error
            if (currentError != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    currentError,
                    fontSize = 12.sp,
                    color = Color(0xFFD04141),
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Spacer(Modifier.height(18.dp))

            Text(
                "联系方式（可选）",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (contact.isEmpty()) {
                    Text(
                        "邮箱、QQ 或 GitHub 账号",
                        fontSize = 14.sp,
                        color = InkTertiary,
                    )
                }
                BasicTextField(
                    value = contact,
                    onValueChange = {
                        contact = it
                        copied = false
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 14.sp, color = Ink),
                    cursorBrush = SolidColor(Ink),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray)
                    .padding(16.dp),
            ) {
                Text(
                    "自动附加的设备与版本信息",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                )
                Spacer(Modifier.height(6.dp))
                Text("应用版本：$versionName", fontSize = 12.sp, color = InkSecondary)
                Spacer(Modifier.height(2.dp))
                Text("设备型号：${Build.MODEL}", fontSize = 12.sp, color = InkSecondary)
                Spacer(Modifier.height(2.dp))
                Text("系统版本：Android ${Build.VERSION.RELEASE}", fontSize = 12.sp, color = InkSecondary)
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "没有 GitHub 账号？点击「分享反馈」后可通过微信、QQ、邮件等任意方式发送给开发者；也可以复制反馈内容自行保存。",
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = InkTertiary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(14.dp))

            PillButton(
                text = "分享反馈内容",
                modifier = Modifier.fillMaxWidth(),
            ) {
                val text = validatedText() ?: return@PillButton
                val descLine = description.trim().lineSequence().firstOrNull().orEmpty().take(50)
                val title = "[${kind.label}] $descLine"
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                runCatching { context.startActivity(Intent.createChooser(send, "分享反馈到…")) }
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(percent = 50))
                    .background(SurfaceGray)
                    .clickable {
                        val text = validatedText() ?: return@clickable
                        copyToClipboard(context, "问题反馈", text)
                        copied = true
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "复制反馈内容",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                )
            }
            if (copied) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "已复制反馈内容到剪贴板",
                    fontSize = 12.sp,
                    color = InkSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = {
                    val text = validatedText() ?: return@TextButton
                    val descLine = description.trim().lineSequence().firstOrNull().orEmpty().take(50)
                    val title = "[${kind.label}] $descLine"
                    val url = "https://github.com/CN0721/MiCloudGallery/issues/new" +
                        "?title=${urlEncode(title)}&body=${urlEncode(text)}"
                    runCatching { uriHandler.openUri(url) }
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("使用 GitHub 账号提交（可选）", fontSize = 12.5.sp, color = InkSecondary)
            }
        }
    }
}
