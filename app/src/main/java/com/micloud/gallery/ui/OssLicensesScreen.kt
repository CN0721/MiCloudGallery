package com.micloud.gallery.ui

import androidx.compose.foundation.layout.size
import com.micloud.gallery.R
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.vm.GalleryUiState
import com.micloud.gallery.vm.GalleryViewModel
import com.micloud.gallery.vm.Screen

private data class OssProject(
    val name: String,
    val repo: String,
    val license: String,
    val note: String,
    val url: String,
)

private val ossProjects = listOf(
    OssProject(
        name = "米云相册 MiCloudGallery",
        repo = "CN0721/MiCloudGallery",
        license = "GPL-3.0",
        note = "本项目开源仓库，可查看完整源码与许可证",
        url = "https://github.com/CN0721/MiCloudGallery",
    ),
    OssProject(
        name = "xiaomi-drive-go",
        repo = "Guyuepp/xiaomi-drive-go",
        license = "MIT",
        note = "接口协议参考",
        url = "https://github.com/Guyuepp/xiaomi-drive-go",
    ),
    OssProject(
        name = "XiaomiAlbumSyncer",
        repo = "Coooolfan/XiaomiAlbumSyncer",
        license = "GPL-3.0",
        note = "云相册接口参考",
        url = "https://github.com/Coooolfan/XiaomiAlbumSyncer",
    ),
    OssProject(
        name = "Jetpack Compose",
        repo = "androidx/androidx",
        license = "Apache-2.0",
        note = "界面框架",
        url = "https://github.com/androidx/androidx",
    ),
    OssProject(
        name = "Kotlin",
        repo = "JetBrains/kotlin",
        license = "Apache-2.0",
        note = "开发语言",
        url = "https://github.com/JetBrains/kotlin",
    ),
    OssProject(
        name = "kotlinx.coroutines",
        repo = "Kotlin/kotlinx.coroutines",
        license = "Apache-2.0",
        note = "异步与协程",
        url = "https://github.com/Kotlin/kotlinx.coroutines",
    ),
    OssProject(
        name = "ZXing",
        repo = "zxing/zxing",
        license = "Apache-2.0",
        note = "二维码生成与解析",
        url = "https://github.com/zxing/zxing",
    ),
    OssProject(
        name = "Lucide",
        repo = "lucide-icons/lucide",
        license = "ISC",
        note = "界面图标",
        url = "https://github.com/lucide-icons/lucide",
    ),
    OssProject(
        name = "Simple Icons",
        repo = "simple-icons/simple-icons",
        license = "CC0-1.0",
        note = "品牌图标",
        url = "https://github.com/simple-icons/simple-icons",
    ),
    OssProject(
        name = "Heroicons",
        repo = "tailwindlabs/heroicons",
        license = "MIT",
        note = "界面图标",
        url = "https://github.com/tailwindlabs/heroicons",
    ),
    OssProject(
        name = "Tabler Icons",
        repo = "tabler/tabler-icons",
        license = "MIT",
        note = "界面图标",
        url = "https://github.com/tabler/tabler-icons",
    ),
)

@Composable
fun OssLicensesScreen(state: GalleryUiState, vm: GalleryViewModel) {
    BackHandler { vm.navigate(Screen.About) }
    val uriHandler = LocalUriHandler.current
    SettingsScaffold(title = "开源致谢", onBack = { vm.navigate(Screen.About) }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Text(
                "感谢以下开源项目为本应用提供的参考与支持，点击卡片可查看项目主页。",
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = InkSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                ossProjects.forEach { project ->
                    OssProjectCard(project) {
                        runCatching { uriHandler.openUri(project.url) }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(squircle(24.dp))
                    .background(SurfaceGray)
                    .padding(18.dp),
            ) {
                Text(
                    "本项目「米云相册 MiCloudGallery」以 GPL-3.0 协议开源。",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Ink,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "以上项目仅用于接口参考、功能实现与界面图标，版权归各自作者所有，具体授权条款以各项目仓库为准。",
                    fontSize = 12.sp,
                    lineHeight = 19.sp,
                    color = InkSecondary,
                )
            }
        }
    }
}

@Composable
private fun OssProjectCard(project: OssProject, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(squircle(24.dp))
            .background(SurfaceGray)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                project.name,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_si_github),
                contentDescription = "GitHub",
                tint = InkSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            "${project.repo} · ${project.license}",
            fontSize = 11.5.sp,
            color = InkSecondary,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            project.note,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = InkSecondary,
        )
    }
}
