package com.sukisu.nova.license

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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import com.sukisu.nova.data.repository.SettingsRepositoryImpl
import com.sukisu.nova.ui.LocalUiMode
import com.sukisu.nova.ui.UiMode
import com.sukisu.nova.ui.MainActivity
import com.sukisu.nova.ui.component.material.ExpressiveScaffold
import com.sukisu.nova.ui.component.material.expressiveTopAppBarColors
import com.sukisu.nova.ui.component.miuix.AppCard
import com.sukisu.nova.ui.component.miuix.AppScaffold
import com.sukisu.nova.ui.theme.ColorMode
import com.sukisu.nova.ui.theme.KernelSUTheme
import com.sukisu.nova.ui.theme.ThemeController
import com.sukisu.nova.ui.theme.backgroundAwareColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles

/**
 * 卡密验证页 —— 使用管理器自己的主题与组件（Miuix / Material 跟随设置），
 * 每次冷启动都要重新验证，底部实时显示服务器状态。
 */
class CardActivationActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settingsRepo = remember { SettingsRepositoryImpl() }
            val uiMode = remember { UiMode.fromValue(settingsRepo.uiMode) }
            // 与主界面一致：强制深色（背景视频是浅色，浅色主题看不清）
            val appSettings = remember {
                ThemeController.getAppSettings().copy(colorMode = ColorMode.DARK)
            }
            CompositionLocalProvider(LocalUiMode provides uiMode) {
                KernelSUTheme(appSettings = appSettings, uiMode = uiMode) {
                    LicenseGate(this)
                }
            }
        }
    }

    @Composable
    private fun LicenseGate(activity: ComponentActivity) {
        var card by remember { mutableStateOf("") }
        var message by remember { mutableStateOf("") }
        var success by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(false) }
        var online by remember { mutableStateOf<Boolean?>(null) }
        var shown by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val deviceId = remember { CardLicense.deviceId(activity) }

        fun goIn() {
            activity.startActivity(
                android.content.Intent(activity, MainActivity::class.java),
            )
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
                val result = withContext(Dispatchers.IO) { CardLicense.activate(activity, value) }
                loading = false
                if (result.ok) {
                    success = true
                    message = "验证通过，正在进入…"
                    CardLicense.markSessionVerified()
                    delay(380)
                    goIn()
                } else {
                    success = false
                    message = result.error ?: "验证失败"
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

        val state = LicenseUiState(
            card = card,
            message = message,
            success = success,
            loading = loading,
            online = online,
            shown = shown,
            deviceId = deviceId,
        )
        val actions = LicenseActions(
            onCardChange = { card = it },
            onSubmit = { submit() },
        )

        when (LocalUiMode.current) {
            UiMode.Miuix -> LicenseMiuix(state, actions)
            UiMode.Material -> LicenseMaterial(state, actions)
        }
    }
}

internal data class LicenseUiState(
    val card: String = "",
    val message: String = "",
    val success: Boolean = false,
    val loading: Boolean = false,
    val online: Boolean? = null,
    val shown: Boolean = false,
    val deviceId: String = "",
)

internal data class LicenseActions(
    val onCardChange: (String) -> Unit,
    val onSubmit: () -> Unit,
)

private val STATUS_OK = Color(0xFF57D98A)
private val STATUS_BAD = Color(0xFFF0564B)
private val STATUS_IDLE = Color(0xFF8B9089)

private fun statusText(online: Boolean?): String = when (online) {
    true -> "已连接服务器 · 服务运行中"
    false -> "未连接服务器 · 服务未运行"
    null -> "正在连接服务器…"
}

private fun statusColor(online: Boolean?): Color = when (online) {
    true -> STATUS_OK
    false -> STATUS_BAD
    null -> STATUS_IDLE
}

/** 徽标 + 标题：光晕呼吸、圆环缓慢缩放 */
@Composable
private fun Badge(glow: Float, scale: Float) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(150.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xFFE9CE85).copy(alpha = glow), Color.Transparent),
                            radius = 300f,
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .scale(scale)
                    .size(96.dp)
                    .border(1.dp, Color(0xFFE9CE85).copy(alpha = 0.55f), CircleShape)
                    .padding(7.dp),
            ) {
                Image(
                    painter = painterResource(R.mipmap.ic_launcher),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "安全网络控制台",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "一机一码 · 联网校验 · 独立守护",
            fontSize = 12.sp,
            color = Color(0xFF9A9585),
        )
    }
}

@Composable
private fun rememberAnim(): Triple<Float, Float, Float> {
    val anim = rememberInfiniteTransition(label = "license")
    val glow by anim.animateFloat(
        initialValue = 0.10f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(
            tween(2400, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "glow",
    )
    val scale by anim.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.015f,
        animationSpec = infiniteRepeatable(
            tween(3200, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "scale",
    )
    val pulse by anim.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(900, easing = LinearEasing),
            RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    return Triple(glow, scale, pulse)
}

// ────────────────────────── Miuix ──────────────────────────

@Composable
private fun LicenseMiuix(s: LicenseUiState, a: LicenseActions) {
    val scroll = MiuixScrollBehavior()
    val (glow, badgeScale, pulse) = rememberAnim()

    AppScaffold(
        topBar = {
            TopAppBar(
                title = "卡密验证",
                color = colorScheme.surface,
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Badge(glow = glow, scale = badgeScale)
            }

            AnimatedVisibility(
                visible = s.shown,
                enter = fadeIn(tween(520)) + slideInVertically(tween(520)) { it / 7 },
            ) {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        MiuixText(
                            text = "LICENSE KEY · 每次进入均需验证",
                            style = textStyles.footnote1,
                            color = colorScheme.primary,
                        )
                        Spacer(Modifier.height(10.dp))
                        TextField(
                            value = s.card,
                            onValueChange = a.onCardChange,
                            label = "请输入卡密",
                            useLabelAsPlaceholder = true,
                            singleLine = true,
                            enabled = !s.loading,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(14.dp))
                        TextButton(
                            text = if (s.loading) "校验中…" else "验证并进入",
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            onClick = a.onSubmit,
                            enabled = !s.loading && s.card.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            cornerRadius = 12.dp,
                        )
                        if (s.message.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            MiuixText(
                                text = s.message,
                                style = textStyles.footnote1,
                                color = if (s.success) STATUS_OK else STATUS_BAD,
                            )
                        }
                    }
                }
            }

            AppCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .alpha(if (s.online == true) pulse else 1f)
                            .clip(CircleShape)
                            .background(statusColor(s.online)),
                    )
                    Spacer(Modifier.width(10.dp))
                    MiuixText(
                        text = statusText(s.online),
                        style = textStyles.body2,
                        color = statusColor(s.online),
                    )
                }
            }

            MiuixText(
                text = "设备 ${s.deviceId} · 卡密一机一码，换机联系作者解绑",
                style = textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

// ────────────────────────── Material ──────────────────────────

@Composable
private fun LicenseMaterial(s: LicenseUiState, a: LicenseActions) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val (glow, badgeScale, pulse) = rememberAnim()

    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("卡密验证") },
                colors = expressiveTopAppBarColors(),
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Badge(glow = glow, scale = badgeScale)
            }

            AnimatedVisibility(
                visible = s.shown,
                enter = fadeIn(tween(520)) + slideInVertically(tween(520)) { it / 7 },
            ) {
                Section {
                    Text(
                        text = "LICENSE KEY · 每次进入均需验证",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = s.card,
                        onValueChange = a.onCardChange,
                        label = { Text("请输入卡密") },
                        singleLine = true,
                        enabled = !s.loading,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = a.onSubmit,
                        enabled = !s.loading && s.card.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    ) {
                        Text(if (s.loading) "校验中…" else "验证并进入")
                    }
                    if (s.message.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = s.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (s.success) STATUS_OK else STATUS_BAD,
                        )
                    }
                }
            }

            Section {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .alpha(if (s.online == true) pulse else 1f)
                            .clip(CircleShape)
                            .background(statusColor(s.online)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = statusText(s.online),
                        style = MaterialTheme.typography.bodyMedium,
                        color = statusColor(s.online),
                    )
                }
            }

            Text(
                text = "设备 ${s.deviceId} · 卡密一机一码，换机联系作者解绑",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun Section(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceContainerLow),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}
