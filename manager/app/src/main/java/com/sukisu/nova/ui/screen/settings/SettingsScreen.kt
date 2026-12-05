package com.sukisu.nova.ui.screen.settings

import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sukisu.nova.R
import com.sukisu.nova.ui.LocalUiMode
import com.sukisu.nova.ui.UiMode
import com.sukisu.nova.ui.component.dialog.rememberLoadingDialog
import com.sukisu.nova.ui.navigation3.Navigator
import com.sukisu.nova.ui.navigation3.Route
import com.sukisu.nova.ui.util.flashModule
import com.sukisu.nova.ui.viewmodel.MainActivityViewModel
import com.sukisu.nova.ui.viewmodel.MainPagerConfig
import com.sukisu.nova.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingPager(
    navigator: Navigator,
    bottomInnerPadding: Dp,
    isCurrentPage: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loadingDialog = rememberLoadingDialog()
    val viewModel = viewModel<SettingsViewModel>()
    val activityOwner = LocalActivity.current as? ViewModelStoreOwner
    val mainViewModel: MainActivityViewModel = if (activityOwner != null) {
        viewModel(viewModelStoreOwner = activityOwner)
    } else {
        viewModel()
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pageRequest by mainViewModel.pageRequest.collectAsStateWithLifecycle()
    val sectionRequest = pageRequest?.takeIf {
        it.page == MainPagerConfig.LAST_PAGE_INDEX && isCurrentPage
    }
    val latestIsCurrentPage by rememberUpdatedState(isCurrentPage)
    val initialResumeHandled = rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(isCurrentPage) {
        if (isCurrentPage) {
            viewModel.refresh()
        }
    }

    LifecycleResumeEffect(Unit) {
        if (initialResumeHandled.value && latestIsCurrentPage) {
            viewModel.refresh()
        }
        initialResumeHandled.value = true
        onPauseOrDispose { }
    }


    val actions = SettingsScreenActions(
        onSetCheckUpdate = viewModel::setCheckUpdate,
        onSetCheckCiUpdate = viewModel::setCheckCiUpdate,
        onSetCheckModuleUpdate = viewModel::setCheckModuleUpdate,
        onSetAutoDeleteModuleZip = viewModel::setAutoDeleteModuleZip,
        onSetAutoDeleteUpdateApk = viewModel::setAutoDeleteUpdateApk,
        onOpenTheme = { navigator.push(Route.ColorPalette()) },
        onOpenThemeStore = { navigator.push(Route.ThemeStore()) },
        onSetUiModeIndex = { index ->
            viewModel.setUiMode(if (index == 0) UiMode.Miuix.value else UiMode.Material.value)
        },
        onOpenProfileTemplate = { navigator.push(Route.AppProfileTemplate) },
        onSetLanguage = { tag -> viewModel.setLanguage(context, tag) },
        onSetSuCompatMode = viewModel::setSuCompatMode,
        onSetKernelUmountEnabled = viewModel::setKernelUmountEnabled,
        onSetSelinuxHideEnabled = viewModel::setSelinuxHideEnabled,
        onSetAvcSpoofEnabled = viewModel::setAvcSpoofEnabled,
        onSetMountHideEnabled = viewModel::setMountHideEnabled,
        onSetSulogEnabled = viewModel::setSulogEnabled,
        onSetAdbRootEnabled = viewModel::setAdbRootEnabled,
        onSetShellSuAdbOnlyEnabled = viewModel::setShellSuAdbOnlyEnabled,
        onSetDefaultUmountModules = viewModel::setDefaultUmountModules,
        onSetEnableWebDebugging = viewModel::setEnableWebDebugging,
        onSetAutoJailbreak = viewModel::setAutoJailbreak,
        onSetBuiltinZygisk = viewModel::setBuiltinZygisk,
        onDismissBuiltinZygiskFailure = viewModel::dismissBuiltinZygiskFailure,
        onSetUseSoftReboot = viewModel::setUseSoftReboot,
        onOpenAbout = { navigator.push(Route.About) },
        onOpenTools = { navigator.push(Route.Tool) },
        onOpenSusfsConfig = { navigator.push(Route.SuSFS()) },
        onOpenExtensions = { navigator.push(Route.Extensions) },
        onOpenBuiltinZygisk = { navigator.push(Route.BuiltinZygisk) },
        onInstallBuiltinHideModule = {
            scope.launch {
                loadingDialog.showLoading()
                val installed = withContext(Dispatchers.IO) {
                    runCatching {
                        val zip = java.io.File(context.cacheDir, "xdovosu-hide-module.zip")
                        context.assets.open("builtin/xdovosu-hide-module.zip").use { input ->
                            zip.outputStream().use { output -> input.copyTo(output) }
                        }
                        flashModule(
                            android.net.Uri.fromFile(zip),
                            onStdout = {},
                            onStderr = {},
                        ).code == 0
                    }.getOrDefault(false)
                }
                loadingDialog.hide()
                Toast.makeText(
                    context,
                    if (installed) R.string.builtin_module_install_success
                    else R.string.builtin_module_install_failed,
                    Toast.LENGTH_LONG,
                ).show()
            }
        },
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> SettingPagerMiuix(
            uiState = uiState,
            actions = actions,
            bottomInnerPadding = bottomInnerPadding,
            sectionRequest = sectionRequest,
            onSectionConsumed = { token -> mainViewModel.consumePageRequest(token) },
        )
        UiMode.Material -> SettingPagerMaterial(
            uiState = uiState,
            actions = actions,
            bottomInnerPadding = bottomInnerPadding,
            sectionRequest = sectionRequest,
            onSectionConsumed = { token -> mainViewModel.consumePageRequest(token) },
        )
    }
}
