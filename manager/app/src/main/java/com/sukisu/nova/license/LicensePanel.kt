package com.sukisu.nova.license

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.nova.ui.LocalUiMode
import com.sukisu.nova.ui.UiMode
import com.sukisu.nova.ui.component.miuix.AppCard
import com.sukisu.nova.ui.theme.backgroundAwareColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles

private val OK_COLOR = Color(0xFF57D98A)
private val BAD_COLOR = Color(0xFFF0564B)

private fun maskCard(card: String): String {
    if (card.isBlank()) return "未绑定"
    val parts = card.split("-")
    return if (parts.size >= 4) "${parts[0]}-****-****-${parts.last()}" else card.take(4) + "****"
}

private fun remainText(expiresAt: Long, now: Long): String {
    if (expiresAt <= 0L) return "永久"
    val left = expiresAt - now
    if (left <= 0L) return "已过期"
    val days = left / 86_400_000L
    val hours = (left % 86_400_000L) / 3_600_000L
    return if (days > 0) "$days 天 $hours 小时" else "$hours 小时"
}

private data class LicenseInfo(
    val card: String = "",
    val expiresAt: Long = 0L,
    val activated: Boolean = false,
    val checking: Boolean = false,
    val message: String = "",
)

@Composable
fun LicensePanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var info by remember { mutableStateOf(LicenseInfo()) }
    var tick by remember { mutableLongStateOf(0L) }

    fun reload(refresh: Boolean) {
        scope.launch {
            info = info.copy(checking = true, message = "")
            val loaded = withContext(Dispatchers.IO) {
                val card = CardLicense.activatedCard(context)
                var expiresAt = CardLicense.savedExpiresAt(context)
                var activated = CardLicense.isActivated(context)
                if (refresh) {
                    val r = CardLicense.verify(context)
                    if (r.ok) {
                        expiresAt = r.expiresAt
                        activated = true
                    } else if (!r.error.isNullOrBlank()) {
                        activated = CardLicense.isActivated(context)
                    }
                }
                LicenseInfo(card = card, expiresAt = expiresAt, activated = activated)
            }
            info = loaded.copy(checking = false, message = if (refresh) "已刷新" else "")
        }
    }

    LaunchedEffect(Unit) {
        reload(false)
        while (true) {
            kotlinx.coroutines.delay(60_000)
            tick = System.currentTimeMillis()
        }
    }

    val now = if (tick > 0L) tick else System.currentTimeMillis()
    val expired = info.expiresAt > 0L && info.expiresAt <= now
    val dotColor = if (info.activated && !expired) OK_COLOR else BAD_COLOR
    val statusText = if (info.card.isBlank()) "未激活" else if (expired) "已过期" else "正常"

    when (LocalUiMode.current) {
        UiMode.Miuix -> AppCard(modifier = modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiuixText(text = "我的卡密", style = textStyles.body1, color = colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                    Spacer(Modifier.weight(1f))
                    Spacer(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Spacer(Modifier.width(6.dp))
                    MiuixText(text = statusText, style = textStyles.footnote1, color = dotColor)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiuixText(
                        text = maskCard(info.card),
                        style = textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.weight(1f))
                    MiuixText(
                        text = if (info.checking) "校验中…" else remainText(info.expiresAt, now),
                        style = textStyles.footnote1,
                        color = if (expired) BAD_COLOR else colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = "复制卡密",
                        onClick = {
                            if (info.card.isNotBlank()) {
                                clipboard.setText(AnnotatedString(info.card))
                                info = info.copy(message = "已复制")
                            }
                        },
                        enabled = info.card.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = if (info.checking) "刷新中…" else "刷新状态",
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = { reload(true) },
                        enabled = !info.checking,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        UiMode.Material -> Surface(
            modifier = modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceContainerLow),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("我的卡密", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    Spacer(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(statusText, style = MaterialTheme.typography.labelMedium, color = dotColor)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = maskCard(info.card),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (info.checking) "校验中…" else remainText(info.expiresAt, now),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (expired) BAD_COLOR else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            if (info.card.isNotBlank()) {
                                clipboard.setText(AnnotatedString(info.card))
                                info = info.copy(message = "已复制")
                            }
                        },
                        enabled = info.card.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) { Text("复制卡密") }
                    TextButton(
                        onClick = { reload(true) },
                        enabled = !info.checking,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (info.checking) "刷新中…" else "刷新状态") }
                }
            }
        }
    }
}
