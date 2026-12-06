package com.sukisu.nova.license

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.ui.draw.scale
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

/**
 * 卡密激活页（黑金 · 动态）。
 *
 * 每次启动都要重新输入卡密（只在本次进程内记一次），激活成功后才进主界面。
 * 底部实时显示服务器状态：绿点＝已连上，红点＝没连上。
 */
class CardActivationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                ActivationScreen(this)
            }
        }
    }

    @Composable
    private fun ActivationScreen(activity: ComponentActivity) {
        val context: Context = activity
        val scope = rememberCoroutineScope()

        var card by remember { mutableStateOf("") }
        var message by remember { mutableStateOf("") }
        var success by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(false) }
        var online by remember { mutableStateOf<Boolean?>(null) }
        var shown by remember { mutableStateOf(false) }
        val deviceId = remember { CardLicense.deviceId(context) }

        val gold = Color(0xFFE9CE85)
        val goldDeep = Color(0xFFC79A3C)
        val dim = Color(0xFF8E8A7C)
        val panel = Color(0xFF0C0C0E)

        // ── 动效 ──
        val anim = rememberInfiniteTransition(label = "license")
        val glow by anim.animateFloat(
            initialValue = 0.10f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(
                animation = tween(2600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "glow",
        )
        val ringScale by anim.animateFloat(
            initialValue = 0.985f,
            targetValue = 1.015f,
            animationSpec = infiniteRepeatable(
                animation = tween(3200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "ring",
        )
        val pulse by anim.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulse",
        )
        val sheen by anim.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "sheen",
        )

        fun goIn() {
            context.startActivity(Intent(context, MainActivity::class.java))
            activity.finish()
        }

        fun submit() {
            val value = card.trim()
            if (value.isBlank()) {
                message = "请输入卡密"
                success = false
                return
            }
            if (loading) return
            loading = true
            message = ""
            scope.launch {
                val result = withContext(Dispatchers.IO) { CardLicense.activate(context, value) }
                loading = false
                if (result.ok) {
                    success = true
                    message = "激活成功，正在进入…"
                    CardLicense.markSessionVerified()
                    // 让「激活成功」这一帧先画出来
                    withContext(Dispatchers.Main) { delay(420) }
                    goIn()
                } else {
                    success = false
                    message = result.error ?: "激活失败"
                }
            }
        }

        LaunchedEffect(Unit) {
            shown = true
            while (true) {
                online = withContext(Dispatchers.IO) { CardLicense.serverReachable() }
                delay(4000)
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
            // 呼吸光晕
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(460.dp)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(gold.copy(alpha = glow), Color.Transparent),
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
                    // 呼吸徽标
                    Box(
                        modifier = Modifier
                            .scale(ringScale)
                            .size(116.dp)
                            .border(1.dp, gold.copy(alpha = 0.22f + glow), CircleShape)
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
                    )
                    Spacer(Modifier.height(26.dp))

                    AnimatedVisibility(
                        visible = shown,
                        enter = fadeIn(tween(520)) + slideInVertically(tween(520)) { it / 7 },
                    ) {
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
                                    text = "每次进入均需验证",
                                    color = goldDeep,
                                    fontSize = 10.sp,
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

                            Spacer(Modifier.height(18.dp))
                            val canSubmit = !loading && card.isNotBlank()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFFF5DEA9), gold, goldDeep),
                                        ),
                                    )
                                    .alpha(if (canSubmit) 1f else 0.5f)
                                    .clickable(enabled = canSubmit) { submit() },
                                contentAlignment = Alignment.Center,
                            ) {
                                // 流光
                                if (canSubmit) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.linearGradient(
                                                    colors = listOf(
                                                        Color.Transparent,
                                                        Color.White.copy(alpha = 0.42f),
                                                        Color.Transparent,
                                                    ),
                                                    start = androidx.compose.ui.geometry.Offset(
                                                        sheen * 1100f - 400f,
                                                        0f,
                                                    ),
                                                    end = androidx.compose.ui.geometry.Offset(
                                                        sheen * 1100f - 120f,
                                                        0f,
                                                    ),
                                                ),
                                            ),
                                    )
                                }
                                Text(
                                    text = if (loading) "校验中…" else "验证并进入",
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
                        }
                    }
                }

                // 服务器状态：绿点=已连接/服务运行中，红点=未连接/服务未运行
                val dotColor = when (online) {
                    true -> Color(0xFF57D98A)
                    false -> Color(0xFFF0564B)
                    null -> Color(0xFF8B9089)
                }
                val statusText = when (online) {
                    true -> "已连接服务器 · 服务运行中"
                    false -> "未连接服务器 · 服务未运行"
                    null -> "正在连接服务器…"
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF0C0C0E))
                        .border(
                            1.dp,
                            if (online == true) {
                                Color(0xFF2E6E4A)
                            } else if (online == false) {
                                Color(0xFF6E2E2E)
                            } else {
                                Color(0xFF26241E)
                            },
                            RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .alpha(if (online == true) pulse else 1f)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(text = statusText, color = Color(0xFFB8B3A4), fontSize = 11.sp)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "设备 $deviceId · 卡密一机一码，换机联系作者解绑",
                    color = Color(0xFF5F5B4F),
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
