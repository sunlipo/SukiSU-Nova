package com.sukisu.nova.ui.screen.hide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sukisu.nova.R
import com.sukisu.nova.ui.component.miuix.AppCard
import com.sukisu.nova.ui.component.miuix.AppScaffold
import com.sukisu.nova.ui.component.statustag.StatusTag
import com.sukisu.nova.ui.theme.LocalBackgroundImagePath
import com.sukisu.nova.ui.theme.LocalEnableBlur
import com.sukisu.nova.ui.util.BlurredBar
import com.sukisu.nova.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles

@Composable
internal fun HideMiuix(s: HideUiState, a: HideActions) {
    val scroll = MiuixScrollBehavior()
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val barColor = if (backdrop != null || hasCustomBackground) {
        Color.Transparent
    } else {
        colorScheme.surface
    }

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                TopAppBar(
                    title = stringResource(R.string.hide_panel_title),
                    color = barColor,
                    navigationIcon = {
                        IconButton(onClick = a.onBack) {
                            val layoutDirection = LocalLayoutDirection.current
                            Icon(
                                modifier = Modifier.graphicsLayer {
                                    if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                                },
                                imageVector = MiuixIcons.Back,
                                contentDescription = null,
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = a.onRefresh, enabled = !s.busy) {
                            Icon(
                                imageVector = MiuixIcons.Refresh,
                                contentDescription = null,
                                tint = colorScheme.onBackground,
                            )
                        }
                    },
                    scrollBehavior = scroll,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                .fillMaxSize()
                .nestedScroll(scroll.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (s.busy || s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

            HideStatusCardMiuix(s)
            HideDialCardMiuix(s, a)
            HideActionCardMiuix(s, a)
            HideLogCardMiuix(s)

            Text(
                text = stringResource(R.string.hide_note),
                style = textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun HideStatusCardMiuix(s: HideUiState) {
    val broken = s.hidden != true && s.marked == true
    val (stateBg, stateFg) = when {
        s.hidden == true -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
        broken -> colorScheme.errorContainer to colorScheme.onErrorContainer
        s.hidden == null -> colorScheme.surfaceContainerHigh to colorScheme.onSurfaceContainerVariant
        else -> colorScheme.surfaceContainerHigh to colorScheme.onSurfaceContainerHigh
    }
    val stateText = when {
        s.hidden == true -> stringResource(R.string.hide_state_hidden)
        broken -> stringResource(R.string.hide_state_broken)
        s.hidden == null -> stringResource(R.string.hide_state_checking)
        else -> stringResource(R.string.hide_state_visible)
    }
    val licenseBg = if (s.activated) colorScheme.tertiaryContainer else colorScheme.errorContainer
    val licenseFg = if (s.activated) colorScheme.onTertiaryContainer else colorScheme.onErrorContainer

    HideRowsCardMiuix {
        BasicComponent(
            title = stringResource(R.string.hide_section_status),
            summary = stringResource(R.string.hide_panel_summary),
            endActions = {
                StatusTag(
                    label = stateText,
                    backgroundColor = stateBg,
                    contentColor = stateFg,
                )
            },
        )
        BasicComponent(
            title = stringResource(R.string.hide_section_license),
            summary = "",
            endActions = {
                StatusTag(
                    label = if (s.activated) {
                        stringResource(R.string.hide_license_ok)
                    } else {
                        stringResource(R.string.hide_license_none)
                    },
                    backgroundColor = licenseBg,
                    contentColor = licenseFg,
                )
            },
        )
        if (broken) {
            Text(
                text = stringResource(R.string.hide_warn_stale),
                style = textStyles.footnote1,
                color = colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun HideDialCardMiuix(s: HideUiState, a: HideActions) {
    HideSectionMiuix(R.string.hide_section_dial) {
        TextField(
            value = s.dialCode,
            onValueChange = a.onDialCodeChange,
            label = stringResource(R.string.hide_dial_label),
            useLabelAsPlaceholder = true,
            singleLine = true,
            enabled = !s.busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.hide_dial_desc),
            style = textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        TextButton(
            text = stringResource(R.string.hide_dial_save),
            onClick = a.onSaveDialCode,
            enabled = !s.busy && s.dialCode.length >= 4,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            cornerRadius = 8.dp,
        )
    }
}

@Composable
private fun HideActionCardMiuix(s: HideUiState, a: HideActions) {
    val primaryEnabled = !s.busy && s.activated
    val actionText = when {
        s.hidden == true -> stringResource(R.string.hide_action_reenable)
        s.marked == true -> stringResource(R.string.hide_action_repair)
        else -> stringResource(R.string.hide_action_enable)
    }
    HideSectionMiuix(R.string.hide_section_actions) {
        TextButton(
            text = actionText,
            colors = ButtonDefaults.textButtonColorsPrimary(),
            onClick = a.onHide,
            enabled = primaryEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            cornerRadius = 8.dp,
        )
        TextButton(
            text = stringResource(R.string.hide_action_disable),
            onClick = a.onUnhide,
            enabled = !s.busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            cornerRadius = 8.dp,
        )
        TextButton(
            text = stringResource(R.string.hide_action_soft_restart),
            onClick = a.onSoftRestart,
            enabled = !s.busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            cornerRadius = 8.dp,
        )
        TextButton(
            text = stringResource(R.string.hide_action_open_page),
            onClick = a.onOpenExitPage,
            enabled = !s.busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            cornerRadius = 8.dp,
        )
        TextButton(
            text = stringResource(R.string.hide_action_diagnose),
            onClick = a.onDiagnose,
            enabled = !s.busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            cornerRadius = 8.dp,
        )
    }
}

@Composable
private fun HideLogCardMiuix(s: HideUiState) {
    HideSectionMiuix(R.string.hide_section_log) {
        SelectionContainer {
            Text(
                text = s.log.ifBlank { stringResource(R.string.hide_log_idle) },
                style = textStyles.footnote2,
                fontFamily = FontFamily.Monospace,
                color = if (s.log.isBlank()) {
                    colorScheme.onSurfaceVariantSummary
                } else {
                    colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun HideRowsCardMiuix(content: @Composable ColumnScope.() -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        content()
    }
}

@Composable
private fun HideSectionMiuix(title: Int, content: @Composable ColumnScope.() -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(title),
            style = textStyles.title4,
            color = colorScheme.primary,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}
