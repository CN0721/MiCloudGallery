package com.micloud.gallery.ui

import androidx.compose.ui.platform.LocalView
import com.micloud.gallery.R
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.data.Album

data class SelectionAction(val key: String, val iconRes: Int, val label: String)

@Composable
fun SelectionTopBar(
    count: Int,
    total: Int,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    onCancel: () -> Unit,
    backdrop: BackdropState,
    redraw: State<Int>,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    GlassSurface(
        backdrop = backdrop,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(percent = 50),
        blurRadius = 18.dp,
        maskBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.90f), Color.White.copy(alpha = 0.76f))
        ),
        borderBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
        ),
        shadowElevation = 8.dp,
        redraw = redraw,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .clickable {
                        Haptics.perform(view, strong = false)
                        onCancel()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_lucide_x),
                    contentDescription = "取消",
                    tint = Ink,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                "已选 $count 项",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
            )
            Spacer(Modifier.weight(1f))
            if (total > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .clickable {
                            Haptics.perform(view, strong = false)
                            onSelectAll()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        if (allSelected) "取消全选" else "全选",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (allSelected) InkSecondary else Color(0xFF3F6DF2),
                    )
                }
            }
        }
    }
}

@Composable
fun SelectionActionBar(
    actions: List<SelectionAction>,
    backdrop: BackdropState,
    redraw: State<Int>,
    navBottom: Dp,
    enabled: Boolean,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    GlassSurface(
        backdrop = backdrop,
        modifier = modifier
            .padding(bottom = navBottom + 16.dp)
            .height(62.dp),
        shape = RoundedCornerShape(percent = 50),
        blurRadius = 20.dp,
        maskBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.88f), Color.White.copy(alpha = 0.72f))
        ),
        borderBrush = Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.95f), Color(0xFFDCDCE2).copy(alpha = 0.72f))
        ),
        shadowElevation = 10.dp,
        redraw = redraw,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp).graphicsLayer { alpha = if (enabled) 1f else 0.42f },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEach { action ->
                Column(
                    modifier = Modifier
                        .width(74.dp)
                        .height(56.dp)
                        .clickable(enabled = enabled) {
                            Haptics.perform(view, strong = action.key == "delete")
                            onClick(action.key)
                        }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Ink.copy(alpha = 0.07f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(action.iconRes),
                            contentDescription = action.label,
                            tint = if (action.key == "delete") Color(0xFFE5484D) else Ink,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        action.label,
                        fontSize = 11.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                    )
                }
            }
        }
    }
}

@Composable
fun AlbumPickerDialog(
    title: String,
    albums: List<Album>,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onPick: (Album) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogBg,
        title = { Text(title, color = Ink, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when {
                    loading && albums.isEmpty() -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp,
                                color = Ink,
                            )
                        }
                    }
                    error != null && albums.isEmpty() -> {
                        Text(error, color = Color(0xFFE5484D), fontSize = 13.sp)
                        TextButton(onClick = onRetry) { Text("重试") }
                    }
                    albums.isEmpty() -> {
                        Text("没有可用的相册，请先刷新相册列表", color = InkSecondary, fontSize = 13.sp)
                    }
                    else -> {
                        albums.forEach { album ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPick(album) }
                                    .padding(horizontal = 4.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    albumDisplayName(album),
                                    fontSize = 15.sp,
                                    color = Ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("${album.mediaCount} 项", fontSize = 12.sp, color = InkSecondary)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = Color(0xFF6B6B70)) }
        },
    )
}

@Composable
fun ConfirmActionDialog(
    title: String,
    text: String,
    confirmLabel: String,
    danger: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DialogBg,
        title = { Text(title, color = Ink, fontWeight = FontWeight.SemiBold) },
        text = { Text(text, color = InkSecondary, fontSize = 14.sp, lineHeight = 20.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (danger) Color(0xFFE5484D) else Ink)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = Color(0xFF6B6B70)) }
        },
    )
}
