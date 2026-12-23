package com.micloud.gallery.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.QrUi

@Composable
fun LoginScreen(state: GalleryUiState, vm: GalleryViewModel) {
    LaunchedEffect(Unit) {
        if (state.qr is QrUi.Idle) vm.beginQrLogin()
    }
    DisposableEffect(Unit) {
        onDispose { vm.cancelQr() }
    }
    val density = LocalDensity.current
    val topInset = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val context = LocalContext.current
    var altHint by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .verticalScroll(rememberScrollState())
            .padding(top = topInset + 36.dp, bottom = bottomInset + 24.dp)
            .padding(horizontal = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher),
            contentDescription = null,
            modifier = Modifier.size(72.dp).clip(RoundedCornerShape(20.dp)),
        )
        Spacer(Modifier.height(18.dp))
        Text("米云相册", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(6.dp))
        Text("登录小米账号，浏览你的小米云相册", fontSize = 14.sp, color = InkSecondary)
        Spacer(Modifier.height(30.dp))

        val qr = state.qr
        when (qr) {
            is QrUi.Ready -> {
                Box(
                    modifier = Modifier
                        .size(250.dp)
                        .shadow(
                            elevation = 16.dp,
                            shape = RoundedCornerShape(24.dp),
                            clip = false,
                            ambientColor = Color(0x12000000),
                            spotColor = Color(0x1F000000),
                        )
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White)
                        .border(1.dp, Color(0xFFF0F0F3), RoundedCornerShape(24.dp))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val bitmap = remember(qr.payload) { QrCodes.render(qr.payload) }
                    Image(
                        bitmap = bitmap,
                        contentDescription = "登录二维码",
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    "用小米账号 App 扫码并在手机上确认",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "小米手机：设置 > 小米账号 > 扫码登录",
                    fontSize = 12.sp,
                    color = InkSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AltLoginButton("在浏览器中登录") {
                        altHint = "已在浏览器打开登录页，完成登录后会自动进入应用"
                        openExternalUrl(context, qr.payload) { altHint = "没有可用的浏览器" }
                    }
                }
                altHint?.let { hint ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        hint,
                        fontSize = 12.sp,
                        color = InkSecondary,
                        textAlign = TextAlign.Center,
                        lineHeight = 17.sp,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .clickable { vm.beginQrLogin() }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text("刷新二维码", fontSize = 13.sp, color = Ink, fontWeight = FontWeight.Medium)
                }
            }
            is QrUi.Loading -> {
                Box(
                    modifier = Modifier
                        .size(250.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFFF7F7F9)),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = Ink,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("正在获取二维码…", fontSize = 13.sp, color = InkSecondary)
            }
            is QrUi.Failed -> {
                Text(
                    qr.message,
                    color = Color(0xFFE5484D),
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp,
                )
                Spacer(Modifier.height(16.dp))
                PillButton("重新获取二维码") { vm.beginQrLogin() }
            }
            QrUi.Idle -> {}
        }

        state.loginNotice?.let { notice ->
            Spacer(Modifier.height(16.dp))
            Text(
                notice,
                color = Color(0xFFC2410C),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(34.dp))
        Text(
            "支持浏览云相册、下载原图、删除（移入回收站）、上传与多选管理。\n接口为社区逆向所得（非官方），可能因官方变更或风控而失效。",
            fontSize = 12.sp,
            color = Color(0xFFA6A6AC),
            textAlign = TextAlign.Center,
            lineHeight = 18.sp,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AltLoginButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(Color(0xFFF2F2F5))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 13.sp, color = Ink, fontWeight = FontWeight.Medium)
    }
}

private fun openExternalUrl(context: Context, url: String, onError: () -> Unit) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure { onError() }
}
