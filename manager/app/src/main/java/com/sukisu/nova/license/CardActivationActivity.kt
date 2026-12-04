package com.sukisu.nova.license

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
        val scope = rememberCoroutineScope()
        val gold = Color(0xFFE8C46A)

        LaunchedEffect(Unit) {
            while (true) {
                online = withContext(Dispatchers.IO) { CardLicense.serverReachable() }
                delay(5000)
            }
        }

        Box(modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "xdovo",
                    color = gold,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Start),
                )
                Spacer(Modifier.height(32.dp))
                Text("卡密验证", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(24.dp))
                Image(
                    painter = painterResource(R.mipmap.ic_launcher),
                    contentDescription = null,
                    modifier = Modifier.size(96.dp).clip(CircleShape),
                )
                Spacer(Modifier.height(28.dp))
                OutlinedTextField(
                    value = card,
                    onValueChange = { card = it },
                    label = { Text("请输入卡密") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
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
                            val result = withContext(Dispatchers.IO) { CardLicense.activate(context, card) }
                            loading = false
                            if (result.ok) {
                                message = "激活成功"
                                success = true
                                context.startActivity(Intent(context, MainActivity::class.java))
                                (context as? ComponentActivity)?.finish()
                            } else {
                                message = result.error ?: "激活失败"
                                success = false
                            }
                        }
                    },
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) {
                    Text(if (loading) "激活中..." else "激活")
                }
                if (message.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = message,
                        color = if (success) Color(0xFF6FD39A) else Color(0xFFF08C86),
                    )
                }
            }

            Row(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val dotColor = when (online) {
                    true -> Color(0xFF6FD39A)
                    false -> Color(0xFFF08C86)
                    null -> Color(0xFF8B9089)
                }
                Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when (online) {
                        true -> "服务运行中"
                        false -> "未连接到服务器"
                        null -> "正在连接..."
                    },
                    color = Color(0xFFE0E0E0),
                    fontSize = 14.sp,
                )
            }
        }
    }
}
