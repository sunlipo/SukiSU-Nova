package com.sukisu.nova.ui.screen.hide

import android.app.AlertDialog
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
 * 备份 APK → 起 root 守候进程 → 卸载管理器；之后在联系人里出现「触发名字」时，
 * 守候进程会静默装回管理器并拉起界面。
 */
@Composable
fun HideScreen() {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember {
        mutableStateOf(HideUiState(trigger = HideKit.triggerName(context)))
    }

    val idleText = stringResource(R.string.hide_log_idle)
    val preparingText = stringResource(R.string.hide_msg_preparing)
    val hidingText = stringResource(R.string.hide_msg_hiding)
    val needLicenseText = stringResource(R.string.hide_msg_need_license)
    val triggerSavedText = stringResource(R.string.hide_msg_trigger_saved)

    fun refresh() {
        scope.launch {
            val backup = withContext(Dispatchers.IO) { HideKit.backup() }
            state = state.copy(
                loading = false,
                activated = CardLicense.isActivated(context),
                backupReady = backup.ready,
                backupMb = backup.bytes / 1024 / 1024,
                watchRunning = backup.raw.contains("running=yes"),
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

    fun saveTrigger() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true)
            val r = runCatching {
                withContext(Dispatchers.IO) { HideKit.saveTriggerName(context, state.trigger) }
            }.getOrElse { HideKit.CmdResult(-1, it.message ?: "unknown") }
            val backup = withContext(Dispatchers.IO) { HideKit.backup() }
            state = state.copy(
                busy = false,
                backupReady = backup.ready,
                log = r.output.ifBlank { triggerSavedText },
            )
            Toast.makeText(
                context,
                r.output.ifBlank { triggerSavedText },
                if (r.code == 0) Toast.LENGTH_SHORT else Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun hideNow() {
        if (state.busy) return
        scope.launch {
            state = state.copy(busy = true, log = hidingText)
            val r = runCatching {
                withContext(Dispatchers.IO) { HideKit.hideAndReboot(context) }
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
                context.getString(R.string.hide_confirm_message, HideKit.triggerName(context)),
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

    val actions = HideActions(
        onBack = { navigator.pop() },
        onRefresh = { if (!state.busy) refresh() },
        onTriggerChange = { value ->
            state = state.copy(
                trigger = value.filter {
                    it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_'
                }.take(24),
            )
        },
        onSaveTrigger = { saveTrigger() },
        onPrepare = { prepare() },
        onHide = { confirmHide() },
        onDiagnose = { diagnose() },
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
    val backupMb: Long = 0L,
    val watchRunning: Boolean? = null,
    val trigger: String = HideKit.DEFAULT_TRIGGER,
    val log: String = "",
)

internal data class HideActions(
    val onBack: () -> Unit,
    val onRefresh: () -> Unit,
    val onTriggerChange: (String) -> Unit,
    val onSaveTrigger: () -> Unit,
    val onPrepare: () -> Unit,
    val onHide: () -> Unit,
    val onDiagnose: () -> Unit,
)
