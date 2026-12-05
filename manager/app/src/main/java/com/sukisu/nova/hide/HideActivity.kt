package com.sukisu.nova.hide

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.nova.license.CardLicense
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 管理器内置「隐身」面板（不依赖模块）。
 */
class HideActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val ctx: Context = this
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(color = Color(0xFF0B0C0E), modifier = Modifier.fillMaxSize()) {
                    HidePanel(ctx)
                }
            }
        }
    }

    @Composable
    private fun HidePanel(context: Context) {
        val scope = rememberCoroutineScope()
        var hidden by remember { mutableStateOf<Boolean?>(null) }
        var activated by remember { mutableStateOf(CardLicense.isActivated(context)) }
        var code by remember { mutableStateOf(HideKit.dialCode(context)) }
        var busy by remember { mutableStateOf(false) }
        var log by remember { mutableStateOf("就绪") }

        fun refresh() {
            scope.launch {
                val h = withContext(Dispatchers.IO) { HideKit.isHidden() }
                hidden = h
                activated = CardLicense.isActivated(context)
            }
        }

        LaunchedEffect(Unit) { refresh() }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("管理器隐身 · v2", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(
                "内置功能，无需安装模块。隐身时管理器会从桌面消失；在拨号盘输入暗码即可解除。",
                fontSize = 13.sp,
                color = Color(0xFF9AA39A),
            )

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF171A1E))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("卡密状态", color = Color(0xFF9AA39A), fontSize = 13.sp)
                        Text(
                            if (activated) "已激活" else "未激活",
                            color = if (activated) Color(0xFF66BB6A) else Color(0xFFEF5350),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("隐身状态", color = Color(0xFF9AA39A), fontSize = 13.sp)
                        val text = when (hidden) {
                            null -> "检测中…"
                            true -> "已隐身"
                            false -> "未隐身"
                        }
                        Text(
                            text,
                            color = when (hidden) {
                                true -> Color(0xFF66BB6A)
                                false -> Color.White
                                null -> Color(0xFF9AA39A)
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("拨号暗码（解除隐藏用）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            )
            Text(
                "在电话/拨号盘里输入上面的暗码，会自动解除隐藏并恢复管理器。",
                fontSize = 12.sp,
                color = Color(0xFF9AA39A),
            )

            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        log = "正在保存暗码…"
                        val r = withContext(Dispatchers.IO) {
                            HideKit.ensureInstalled(context)
                            HideKit.saveDialCode(context, code)
                        }
                        log = r.output.ifEmpty { "暗码已保存" }
                        busy = false
                        Toast.makeText(context, "暗码已保存", Toast.LENGTH_SHORT).show()
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text("保存暗码") }

            Button(
                onClick = {
                    if (!CardLicense.isActivated(context)) {
                        Toast.makeText(context, "请先激活卡密", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    scope.launch {
                        busy = true
                        log = "正在开启隐身…"
                        val r = withContext(Dispatchers.IO) { HideKit.hide(context) }
                        log = r.output.ifEmpty { "完成" }
                        busy = false
                        if (r.code != 0) {
                            Toast.makeText(context, "开启失败，详见下方日志", Toast.LENGTH_LONG).show()
                        }
                        withContext(Dispatchers.IO) { hidden = HideKit.isHidden() }
                    }
                },
                enabled = !busy && activated,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text(if (hidden == true) "重新应用隐身" else "开启隐身") }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        log = "正在解除隐藏…"
                        val r = withContext(Dispatchers.IO) { HideKit.unhide() }
                        log = r.output.ifEmpty { "完成" }
                        busy = false
                        withContext(Dispatchers.IO) { hidden = HideKit.isHidden() }
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text("解除隐藏") }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        log = "正在触发系统框架软重启（约 20 秒），无需整机重启…"
                        val r = withContext(Dispatchers.IO) { HideKit.softRestart() }
                        log = r.output.ifEmpty { "已发送软重启信号" }
                        busy = false
                        Toast.makeText(context, "已触发软重启，稍等片刻桌面图标会消失", Toast.LENGTH_LONG).show()
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text("立即生效（免重启）") }

            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF171A1E))) {
                Text(
                    log,
                    modifier = Modifier.padding(14.dp),
                    fontSize = 12.sp,
                    color = Color(0xFFB8C0B6),
                )
            }

            Text(
                "开机后拨号监听会自动恢复；若暗码无效，可在管理器里重新保存一次。",
                fontSize = 12.sp,
                color = Color(0xFF6F746C),
            )
        }
    }
}
