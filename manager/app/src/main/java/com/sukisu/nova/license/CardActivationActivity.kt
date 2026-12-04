package com.sukisu.nova.license

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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

class CardActivationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val activityContext: Context = this
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(color = Color(0xFF0B0C0E), modifier = Modifier.fillMaxSize()) {
                    ActivationScreen(activityContext)
                }
            }
        }
    }

    @Composable
    private fun ActivationScreen(context: Context) {
        var card by remember { mutableStateOf(CardLicense.activatedCard(context)) }
        var message by remember { mutableStateOf("") }
        var success by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(false) }
        var online by remember { mutableStateOf<Boolean?>(null) }
        val deviceId = remember { CardLicense.deviceId(context) }
        val scope = rememberCoroutineScope()

        val gold = Color(0xFFE8C46A)
        val dim = Color(0xFF9A9D95)

        LaunchedEffect(Unit) {
            while (true) {
                online = withContext(Dispatchers.IO) { CardLicense.serverReachable() }
                delay(5000)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF0B0C0E), Color(0xFF171410)))),
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
                // 顶部品牌
                Text(
                    text = "xdovo",
                    color = gold,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                )

                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 头像与管理器一致
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .border(1.dp, gold.copy(alpha = 0.55f), CircleShape)
                            .padding(6.dp),
                    ) {
                        Image(
                            painter = painterResource(R.mipmap.ic_launcher),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "xdovo 安全网络控制台",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "一机一码 · 联网校验 · 独立守护",
                        color = dim,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "XDOVO SU",
                        color = gold.copy(alpha = 0.9f),
                        fontSize = 11.sp,
                        letterSpacing = 4.sp,
                    )
                    Spacer(Modifier.height(24.dp))

                    // 卡密输入面板
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF121316))
                            .border(1.dp, Color(0xFF2C2A23), RoundedCornerShape(18.dp))
                            .padding(18.dp),
                    ) {
                        Text(
                            text = "LICENSE KEY",
                            color = dim,
                            fontSize = 10.sp,
                            letterSpacing = 3.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = card,
                            onValueChange = { card = it },
                            placeholder = { Text("请输入卡密激活", color = Color(0xFF6F746C)) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = gold,
                                unfocusedBorderColor = Color(0xFF3A362C),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                cursorColor = gold,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                if (card.isBlank()) {
                                    message = "请输入卡密"
                                    success = false
                                    return@Button
                                }
                                loading = true
                                message = ""
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        CardLicense.activate(context, card)
                                    }
                                    loading = false
                                    if (result.ok) {
                                        message = "激活成功"
                                        success = true
                                        context.startActivity(
                                            Intent(context, MainActivity::class.java),
                                        )
                                        (context as? ComponentActivity)?.finish()
                                    } else {
                                        message = result.error ?: "激活失败"
                                        success = false
                                    }
                                }
                            },
                            enabled = !loading,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = gold,
                                contentColor = Color(0xFF171004),
                                disabledContainerColor = gold.copy(alpha = 0.45f),
                                disabledContentColor = Color(0xFF171004),
                            ),
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                        ) {
                            Text(
                                text = if (loading) "激活中..." else "激活并进入",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "PASS VERIFY",
                            color = dim.copy(alpha = 0.8f),
                            fontSize = 9.sp,
                            letterSpacing = 3.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (message.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = message,
                                color = if (success) Color(0xFF6FD39A) else Color(0xFFF08C86),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // 底部状态 / 设备标识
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
                    Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (online) {
                            true -> "服务运行中 · XDOVO SU 1.0"
                            false -> "未连接到服务器"
                            null -> "正在连接..."
                        },
                        color = Color(0xFFE0E0E0),
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "设备标识：$deviceId",
                    color = dim,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "换机请联系作者解绑，卡密一机一码",
                    color = dim,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
