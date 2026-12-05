package com.sukisu.nova.ui.screen.hide

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.sukisu.nova.R
import com.sukisu.nova.hide.HideKit
import com.sukisu.nova.license.CardLicense
import com.sukisu.nova.ui.LocalUiMode
import com.sukisu.nova.ui.UiMode
import com.sukisu.nova.ui.navigation3.LocalNavigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 管理器内置「隐身」面板。
 *
 * 走管理器的导航栈而不是独立 Activity，因此会跟随当前 UI 模式（Miuix / Material）、
 * 主题色、自定义背景与顶栏模糊，和设置页等原生页面保持一致。
 */
@Composable
fun HideScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember {
        mutableStateOf(HideUiState(dialCode = HideKit.dialCode(context)))
    }

    val idleText = stringResource(R.string.hide_log_idle)
    val hidingText = stringResource(R.string.hide_msg_hiding)
    val unhidingText = stringResource(R.string.hide_msg_unhiding)
    val restartingText = stringResource(R.string.hide_msg_restarting)
    val savedText = stringResource(R.string.hide_msg_saved)
    val needLicenseText = stringResource(R.string.hide_msg_need_license)
    val kitMissingText = stringResource(R.string.hide_kit_missing)

    fun refresh() {
        scope.launch {
            val st = withContext(Dispatchers.IO) { HideKit.status() }
            val kit = withContext(Dispatchers.IO) { HideKit.ensureInstalled(context) }
            state = state.copy(
                loading = false,
                hidden = st.hidden,
                marked = st.marked,
                activated = CardLicense.isActivated(context),
                kitReady = kit.code == 0,
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }

    fun startHide() {
        if (state.busy) return
        if (!state.activated) {
            Toast.makeText(context, needLicenseText, Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            state = state.copy(busy = true, log = hidingText)
            val result = runCatching {
                withContext(Dispatchers.IO) { HideKit.hide(context) }
            }.getOrElse { HideKit.CmdResult(-1, it.message ?: "unknown") }
            val st = withContext(Dispatchers.IO) { HideKit.status() }
            state = state.copy(
                busy = false,
                hidden = st.hidden,
                marked = st.marked,
                kitReady = result.code == 0 || state.kitReady == true,
                log = result.output.ifBlank { hidingText },
            )
            if (result.code != 0) {
                Toast.makeText(
                    context,
                    result.output.ifBlank { kitMissingText },
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun startUnhide() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true, log = unhidingText)
            val result = runCatching {
                withContext(Dispatchers.IO) { HideKit.unhide() }
            }.getOrElse { HideKit.CmdResult(-1, it.message ?: "unknown") }
            val st = withContext(Dispatchers.IO) { HideKit.status() }
            state = state.copy(
                busy = false,
                hidden = st.hidden,
                marked = st.marked,
                log = result.output.ifBlank { unhidingText },
            )
        }
    }

    fun softRestart() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true, log = restartingText)
            val result = runCatching {
                withContext(Dispatchers.IO) { HideKit.softRestart() }
            }.getOrElse { HideKit.CmdResult(-1, it.message ?: "unknown") }
            state = state.copy(busy = false, log = result.output.ifBlank { restartingText })
        }
    }

    fun saveDialCode() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true)
            val result = runCatching {
                withContext(Dispatchers.IO) { HideKit.saveDialCode(context, state.dialCode) }
            }.getOrElse { HideKit.CmdResult(-1, it.message ?: "unknown") }
            state = state.copy(busy = false, log = result.output.ifBlank { savedText })
            Toast.makeText(
                context,
                result.output.ifBlank { savedText },
                if (result.code == 0) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun diagnose() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true, log = "")
            val text = runCatching {
                withContext(Dispatchers.IO) { HideKit.diagnose() }
            }.getOrElse { it.message ?: "unknown" }
            state = state.copy(busy = false, log = text.ifBlank { kitMissingText })
        }
    }

    fun openExitPage() {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(HideKit.exitUrl())))
        }.onFailure {
            Toast.makeText(context, HideKit.exitUrl(), Toast.LENGTH_LONG).show()
        }
    }

    val actions = HideActions(
        onBack = { navigator.pop() },
        onRefresh = { if (!state.busy) refresh() },
        onDialCodeChange = { value ->
            state = state.copy(
                dialCode = value.filter { it.isDigit() || it == '*' || it == '#' || it == '+' }
                    .take(24),
            )
        },
        onSaveDialCode = { saveDialCode() },
        onHide = { startHide() },
        onUnhide = { startUnhide() },
        onSoftRestart = { softRestart() },
        onDiagnose = { diagnose() },
        onOpenExitPage = { openExitPage() },
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> HideMiuix(state, actions)
        UiMode.Material -> HideMaterial(state, actions)
    }
}

internal data class HideUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val hidden: Boolean? = null,
    val marked: Boolean? = null,
    val activated: Boolean = false,
    val kitReady: Boolean? = null,
    val dialCode: String = HideKit.DEFAULT_DIAL_CODE,
    val log: String = "",
)

internal data class HideActions(
    val onBack: () -> Unit,
    val onRefresh: () -> Unit,
    val onDialCodeChange: (String) -> Unit,
    val onSaveDialCode: () -> Unit,
    val onHide: () -> Unit,
    val onUnhide: () -> Unit,
    val onSoftRestart: () -> Unit,
    val onDiagnose: () -> Unit,
    val onOpenExitPage: () -> Unit,
)
