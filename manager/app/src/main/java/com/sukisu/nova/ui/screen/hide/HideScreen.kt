package com.sukisu.nova.ui.screen.hide

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
 * 管理器「隐身」面板。
 *
 * 现在的实现是：把自身 APK 备份到「下载」目录，然后**真的卸载自己**（保留数据）。
 * 恢复不需要 root —— 点备份的 APK 覆盖安装即可。
 */
@Composable
fun HideScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember { mutableStateOf(HideUiState()) }

    val idleText = stringResource(R.string.hide_log_idle)
    val preparingText = stringResource(R.string.hide_msg_preparing)
    val hidingText = stringResource(R.string.hide_msg_hiding)
    val needLicenseText = stringResource(R.string.hide_msg_need_license)

    fun refresh() {
        scope.launch {
            val backup = withContext(Dispatchers.IO) { HideKit.backup() }
            state = state.copy(
                loading = false,
                activated = CardLicense.isActivated(context),
                backupReady = backup.ready,
                backupPath = HideKit.BACKUP_USER,
                backupMb = backup.bytes / 1024 / 1024,
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }

    fun prepare() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true, log = preparingText)
            val r = runCatching {
                withContext(Dispatchers.IO) { HideKit.prepare(context) }
            }.getOrElse { HideKit.CmdResult(-1, it.message ?: "unknown") }
            val backup = withContext(Dispatchers.IO) { HideKit.backup() }
            state = state.copy(
                busy = false,
                backupReady = backup.ready,
                backupMb = backup.bytes / 1024 / 1024,
                log = r.output.ifBlank { preparingText },
            )
            Toast.makeText(
                context,
                r.output.ifBlank { preparingText },
                if (r.code == 0) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun hideNow() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true, log = hidingText)
            val r = runCatching {
                withContext(Dispatchers.IO) { HideKit.hide(context) }
            }.getOrElse { HideKit.CmdResult(-1, it.message ?: "unknown") }
            state = state.copy(busy = false, log = r.output.ifBlank { hidingText })
            if (r.code != 0) {
                Toast.makeText(context, r.output.ifBlank { hidingText }, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun confirmHide() {
        if (state.busy) return
        if (!state.activated) {
            Toast.makeText(context, needLicenseText, Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(context)
            .setTitle(R.string.hide_confirm_title)
            .setMessage(
                context.getString(
                    R.string.hide_confirm_message,
                    HideKit.BACKUP_USER,
                ),
            )
            .setNegativeButton(R.string.hide_confirm_cancel, null)
            .setPositiveButton(R.string.hide_confirm_ok) { _, _ -> hideNow() }
            .show()
    }

    fun diagnose() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true, log = "")
            val text = runCatching {
                withContext(Dispatchers.IO) { HideKit.diagnose(context) }
            }.getOrElse { it.message ?: "unknown" }
            state = state.copy(busy = false, log = text.ifBlank { idleText })
        }
    }

    fun copyPath() {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("path", HideKit.BACKUP_USER))
            Toast.makeText(context, HideKit.BACKUP_USER, Toast.LENGTH_SHORT).show()
        }
    }

    val actions = HideActions(
        onBack = { navigator.pop() },
        onRefresh = { if (!state.busy) refresh() },
        onPrepare = { prepare() },
        onHide = { confirmHide() },
        onDiagnose = { diagnose() },
        onCopyPath = { copyPath() },
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> HideMiuix(state, actions)
        UiMode.Material -> HideMaterial(state, actions)
    }
}

internal data class HideUiState(
    val loading: Boolean = true,
    val busy: Boolean = false,
    val activated: Boolean = false,
    val backupReady: Boolean? = null,
    val backupPath: String = HideKit.BACKUP_USER,
    val backupMb: Long = 0L,
    val log: String = "",
)

internal data class HideActions(
    val onBack: () -> Unit,
    val onRefresh: () -> Unit,
    val onPrepare: () -> Unit,
    val onHide: () -> Unit,
    val onDiagnose: () -> Unit,
    val onCopyPath: () -> Unit,
)
