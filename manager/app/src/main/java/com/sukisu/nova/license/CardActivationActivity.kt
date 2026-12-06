package com.sukisu.nova.license

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.nova.R
import com.sukisu.nova.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 卡密激活页（黑金）。
 *
 * 勾了「记住卡密」时会把卡密额外存到 /data/adb/xdovosu-hide/license_card，
 * 所以管理器被隐身卸载再装回来也能自动激活，不用重新输入。
 */
class CardActivationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val autoTry = intent?.getBooleanExtra("auto", false) ?: false
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ActivationScreen(this, autoTry)
            }
        }
    }

    @Composable
    private fun ActivationScreen(activity: ComponentActivity, autoTry: Boolean) {
        val context: Context = activity
        val scope = rememberCoroutineScope()

        var card by remember { mutableStateOf(CardLicense.vaultCard(context)) }
        var remember by remember { mutableStateOf(CardLicense.rememberKey(context)) }
        var message by remember { mutableStateOf("") }
        var success by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(false) }
        var online by remember { mutableStateOf<Boolean?>(null) }
        var activated by remember { mutableStateOf(CardLicense.isActivated(context)) }
        val deviceId = remember { CardLicense.deviceId(context) }

        val gold = Color(0xFFE9CE85)
        val goldDeep = Color(0xFFC79A3C)
        val dim = Color(0xFF8E8A7C)
        val panel = Color(0xFF0C0C0E)

        fun goIn() {
            context.startActivity(Intent(context, MainActivity::class.java))
            activity.finish()
        }

        fun submit(raw: String, silent: Boolean = false) {
            val value = raw.trim()
            if (value.isBlank()) {
                if (!silent) {
                    message = "请输入卡密"
                    success = false
                }
                return
            }
            loading = true
            if (!silent) message = ""
            scope.launch {
                val result = withContext(Dispatchers.IO) { CardLicense.activate(context, value) }
                loading = false
                if (result.ok) {
                    success = true
                    message = "激活成功"
                    activated = true
                    goIn()
                } else {
                    success = false
                    message = result.error ?: "激活失败"
                }
            }
        }

        LaunchedEffect(Unit) {
            while (true) {
                online = withContext(Dispatchers.IO) { CardLicense.serverReachable() }
                delay(5000)
            }
        }

        // 「记住卡密」开着时，进来先静默试一把，成功就直接进主界面
        LaunchedEffect(Unit) {
            if (autoTry && !activated && card.isNotBlank()) {
                message = "正在用记住的卡密自动激活…"
                submit(card, silent = true)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF030303), Color(0xFF0B0905), Color(0xFF030303)),
                    ),
                ),
        ) {
            // 顶部金色光晕
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(gold.copy(alpha = 0.16f), Color.Transparent),
                            radius = 900f,
                        ),
                    ),
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
            ) {
                // 品牌
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Brush.horizontalGradient(listOf(gold, goldDeep))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("X", color = Color(0xFF14100A), fontSize = 15.sp, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "XDOVO  SU",
                        color = gold,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 徽标
                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .border(1.dp, gold.copy(alpha = 0.30f), CircleShape)
                            .padding(9.dp)
                            .border(1.dp, gold.copy(alpha = 0.55f), CircleShape)
                            .padding(7.dp),
                    ) {
                        Image(
                            painter = painterResource(R.mipmap.ic_launcher),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "安全网络控制台",
                        color = Color(0xFFF5EFE2),
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = "一机一码 · 联网校验 · 独立守护",
                        color = dim,
                        fontSize = 12.sp,
                        letterSpacing = 0.5.sp,
                    )
                    Spacer(Modifier.height(26.dp))

                    // 卡密面板
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(panel)
                            .border(1.dp, gold.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
                            .padding(20.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "LICENSE KEY",
                                color = gold.copy(alpha = 0.75f),
                                fontSize = 10.sp,
                                letterSpacing = 3.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (activated) "已激活" else "未激活",
                                color = if (activated) Color(0xFF7ED9A2) else goldDeep,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = card,
                            onValueChange = { card = it },
                            placeholder = { Text("请输入卡密", color = Color(0xFF5E5A4E)) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = gold,
                                unfocusedBorderColor = Color(0xFF2C2820),
                                focusedTextColor = Color(0xFFF5EFE2),
                                unfocusedTextColor = Color(0xFFEFE8D8),
                                cursorColor = gold,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "记住卡密",
                                    color = Color(0xFFEFE8D8),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "下次自动进入，重装后也不用再输",
                                    color = dim,
                                    fontSize = 11.sp,
                                )
                            }
                            Switch(
                                checked = remember,
                                onCheckedChange = {
                                    remember = it
                                    CardLicense.setRemember(context, it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF14100A),
                                    checkedTrackColor = gold,
                                    uncheckedThumbColor = Color(0xFF6B6658),
                                    uncheckedTrackColor = Color(0xFF23201A),
                                    uncheckedBorderColor = Color(0xFF33302A),
                                ),
                            )
                        }

                        Spacer(Modifier.height(18.dp))
                        val canSubmit = !loading && card.isNotBlank()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    Brush.horizontalGradient(listOf(Color(0xFFF1D79A), goldDeep)),
                                )
                                .alpha(if (canSubmit) 1f else 0.5f)
                                .clickable(enabled = canSubmit) { submit(card) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when {
                                    loading -> "校验中…"
                                    activated -> "重新激活并进入"
                                    else -> "激活并进入"
                                },
                                color = Color(0xFF14100A),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                            )
                        }

                        if (message.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = message,
                                color = if (success) Color(0xFF7ED9A2) else Color(0xFFF08C86),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (activated) {
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, gold.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                    .clickable { goIn() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("直接进入", color = gold, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }

                // 底部状态
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dotColor = when (online) {
                        true -> Color(0xFF6FD39A)
                        false -> Color(0xFFF08C86)
                        null -> Color(0xFF8B9089)
                    }
                    Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (online) {
                            true -> "服务在线"
                            false -> "未连接到服务器"
                            null -> "正在连接…"
                        },
                        color = Color(0xFF9C9788),
                        fontSize = 11.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF0C0C0E))
                        .border(1.dp, Color(0xFF1E1C17), RoundedCornerShape(9.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "设备 $deviceId",
                        color = Color(0xFF7C7768),
                        fontSize = 10.sp,
                        letterSpacing = 0.6.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "卡密一机一码 · 换机请联系作者解绑",
                    color = Color(0xFF5F5B4F),
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    @Suppress("unused")
    private fun formatExpiry(expiresAt: Long): String {
        if (expiresAt <= 0L) return "永久"
        return runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(expiresAt))
        }.getOrDefault("-")
    }
}
