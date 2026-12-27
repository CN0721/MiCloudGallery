package com.micloud.gallery.ui

import com.micloud.gallery.vm.GalleryUiState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.micloud.gallery.R
import com.micloud.gallery.data.AccountStorageDetail
import com.micloud.gallery.ui.theme.AppTheme

enum class MembershipTier { FREE, GOLD, PLATINUM, DIAMOND }

data class MembershipInfo(val label: String, val tier: MembershipTier)

fun membershipInfo(level: String?, totalBytes: Long?): MembershipInfo? {
    val raw = level?.trim().orEmpty()
    val gb = (totalBytes ?: 0L).toDouble() / (1024.0 * 1024.0 * 1024.0)
    val byQuota = when {
        gb >= 1000.0 -> MembershipTier.DIAMOND
        gb >= 150.0 -> MembershipTier.PLATINUM
        gb >= 40.0 -> MembershipTier.GOLD
        gb >= 1.0 -> MembershipTier.FREE
        else -> null
    }
    val byLevel = when (raw.lowercase()) {
        "firstlevel" -> MembershipTier.GOLD
        "secondlevel" -> MembershipTier.PLATINUM
        "thirdlevel", "fourthlevel" -> MembershipTier.DIAMOND
        "free", "normal", "normallevel", "baselevel", "none" -> MembershipTier.FREE
        else -> null
    }
    val tier = byQuota ?: byLevel
    if (tier != null) {
        val label = when (tier) {
            MembershipTier.FREE -> "普通用户"
            MembershipTier.GOLD -> "黄金会员"
            MembershipTier.PLATINUM -> "白金会员"
            MembershipTier.DIAMOND -> "钻石会员"
        }
        return MembershipInfo(label, tier)
    }
    if (raw.isNotBlank() && !raw.endsWith("level", ignoreCase = true)) return MembershipInfo(raw, MembershipTier.FREE)
    return null
}

private fun membershipColor(tier: MembershipTier): Color = when (tier) {
    MembershipTier.GOLD -> if (AppTheme.dark) Color(0xFFF1C777) else Color(0xFF8A5A00)
    MembershipTier.PLATINUM -> if (AppTheme.dark) Color(0xFFB4C0F0) else Color(0xFF445482)
    MembershipTier.DIAMOND -> if (AppTheme.dark) Color(0xFFCBB9FF) else Color(0xFF5B3FA6)
    MembershipTier.FREE -> InkSecondary
}

@Composable
fun MembershipPill(level: String?, totalBytes: Long?, modifier: Modifier = Modifier) {
    val info = membershipInfo(level, totalBytes) ?: return
    val content = membershipColor(info.tier)
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(content.copy(alpha = 0.13f))
            .border(1.dp, content.copy(alpha = 0.22f), shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_lucide_crown),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(13.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            info.label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
fun E2eeBadge(status: String?, modifier: Modifier = Modifier) {
    if (status == null) return
    val enabled = !status.equals("close", ignoreCase = true)
    val label = e2eeStatusLabel(status)
    val content = if (enabled) {
        if (AppTheme.dark) Color(0xFF9AD6B4) else Color(0xFF2E7D5B)
    } else InkSecondary
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = modifier
            .clip(shape)
            .background(if (enabled) content.copy(alpha = 0.12f) else Ink.copy(alpha = 0.05f))
            .border(1.dp, content.copy(alpha = 0.16f), shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_lucide_shield),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(12.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            "端到端加密 · $label",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = content,
            maxLines = 1,
        )
    }
}

fun storageCategoryLabel(raw: String): String = when (raw.trim()) {
    "Drive" -> "云盘"
    "GalleryImage" -> "云相册图片"
    "GalleryVideo" -> "云相册视频"
    "Gallery" -> "云相册"
    "Contact", "Contacts" -> "通讯录"
    "Note", "Notes" -> "笔记"
    "Record", "Records" -> "录音"
    "Sms", "SMS" -> "短信"
    else -> raw.trim().ifBlank { "其他" }
}

private fun storageCategoryColor(raw: String): Color = when (raw.trim()) {
    "GalleryImage", "Gallery" -> Color(0xFF3F6DF2)
    "GalleryVideo" -> Color(0xFF7B61FF)
    "Drive" -> Color(0xFF2FA7A0)
    "Note", "Notes" -> Color(0xFFD99A2B)
    "Contact", "Contacts", "Sms", "SMS" -> Color(0xFF5C9E6B)
    else -> Color(0xFF8E8E93)
}

fun e2eeStatusLabel(status: String?): String = when {
    status == null -> "未获取"
    status.equals("close", ignoreCase = true) -> "未开启"
    else -> "已开启"
}

fun storageSummaryLine(details: List<AccountStorageDetail>, max: Int = 2): String? {
    val list = details.filter { it.size > 0L }.sortedByDescending { it.size }.take(max)
    if (list.isEmpty()) return null
    return list.joinToString(" · ") { "${storageCategoryLabel(it.text)} ${formatBytes(it.size)}" }
}

@Composable
fun AccountBadge(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
        color = InkSecondary,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(DialogBg)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    )
}

@Composable
fun StorageBreakdownRows(
    details: List<AccountStorageDetail>,
    used: Long,
    modifier: Modifier = Modifier,
    maxItems: Int = 5,
) {
    val list = details.filter { it.size > 0L }.sortedByDescending { it.size }.take(maxItems)
    if (list.isEmpty()) return
    val base = used.takeIf { it > 0L } ?: list.maxOf { it.size }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(11.dp)) {
        list.forEach { d ->
            val fraction = (d.size.toFloat() / base.toFloat()).coerceIn(0f, 1f)
            val color = storageCategoryColor(d.text)
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        storageCategoryLabel(d.text),
                        fontSize = 12.5.sp,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    Text(
                        formatBytes(d.size),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = Ink,
                    )
                }
                Spacer(Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Ink.copy(alpha = 0.09f)),
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .height(5.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .background(color),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AccountIdentityRow(state: GalleryUiState, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val avatar = rememberRemoteImage(state.avatarUrl, reqWidth = 160, cacheKey = "avatar:${state.userId ?: state.avatarUrl ?: ""}")
        Box(
            modifier = Modifier
                .size(58.dp)
                .sharedAccountElement("account_avatar")
                .clip(CircleShape)
                .background(Color(0xFFDADAE0)),
            contentAlignment = Alignment.Center,
        ) {
            if (avatar != null) {
                Image(
                    bitmap = avatar,
                    contentDescription = "头像",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    (state.nickname?.takeIf { it.isNotBlank() } ?: "米").take(1),
                    color = Ink,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                state.nickname?.takeIf { it.isNotBlank() } ?: "小米账号",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Ink,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.sharedAccountElement("account_name"),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "ID ${state.userId ?: "-"}",
                fontSize = 12.5.sp,
                color = InkSecondary,
                maxLines = 1,
                modifier = Modifier.sharedAccountElement("account_uid"),
            )
        }
        MembershipPill(
            level = state.storageLevel,
            totalBytes = state.storageTotal,
            modifier = Modifier.sharedAccountElement("account_member"),
        )
    }
}

@Composable
fun AccountCloudBlock(
    state: GalleryUiState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val used = state.storageUsed
    val total = state.storageTotal
    val hasQuota = used != null && total != null && total > 0L
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("云空间", fontSize = 13.sp, color = InkSecondary)
            Spacer(Modifier.weight(1f))
            if (hasQuota) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatBytes(used!!),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        maxLines = 1,
                    )
                    Text(
                        " / ",
                        fontSize = 13.sp,
                        color = InkTertiary,
                        maxLines = 1,
                    )
                    Text(
                        formatBytes(total!!),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkSecondary,
                        maxLines = 1,
                    )
                }
            } else {
                Text(
                    if (state.profileLoading) "正在获取…" else "暂时无法获取",
                    fontSize = 13.sp,
                    color = InkSecondary,
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        val fraction by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (hasQuota) (used!!.toFloat() / total!!.toFloat()).coerceIn(0f, 1f) else 0f,
            animationSpec = androidx.compose.animation.core.tween(500),
            label = "accountQuota",
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(Ink.copy(alpha = 0.09f)),
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(8.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Ink),
                )
            }
        }
    }
}

@Composable
fun AccountReveal(
    delayMillis: Long,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (delayMillis > 0L) delay(delayMillis)
        progress.animateTo(1f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 300f))
    }
    val p = progress.value.coerceIn(0f, 1f)
    Box(
        modifier = modifier.graphicsLayer {
            alpha = p
            translationY = (1f - p) * 22.dp.toPx()
            scaleX = 0.985f + 0.015f * p
            scaleY = 0.985f + 0.015f * p
            transformOrigin = TransformOrigin(0.5f, 0f)
        },
    ) {
        content()
    }
}
