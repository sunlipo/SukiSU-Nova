package com.sukisu.nova.ui.screen.hide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.sukisu.nova.ui.theme.LocalEnableFloatingBottomBar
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
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (s.busy || s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

            HideStatusCardMiuix(s)
            HideTriggerCardMiuix(s, a)
            HideActionCardMiuix(s, a)
            HideLogCardMiuix(s)

            Text(
                text = stringResource(R.string.hide_note),
                style = textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(if (LocalEnableFloatingBottomBar.current) 96.dp else 16.dp))
        }
    }
}

@Composable
private fun HideStatusCardMiuix(s: HideUiState) {
    val licenseBg = if (s.activated) colorScheme.tertiaryContainer else colorScheme.errorContainer
    val licenseFg = if (s.activated) colorScheme.onTertiaryContainer else colorScheme.onErrorContainer
    val licenseText = if (s.activated) {
        stringResource(R.string.hide_license_ok)
    } else {
        stringResource(R.string.hide_license_none)
    }

    val backupBg = when (s.backupReady) {
        true -> colorScheme.primaryContainer
        false -> colorScheme.errorContainer
        null -> colorScheme.surfaceContainerHigh
    }
    val backupFg = when (s.backupReady) {
        true -> colorScheme.onPrimaryContainer
        false -> colorScheme.onErrorContainer
        null -> colorScheme.onSurfaceContainerVariant
    }
    val backupText = when (s.backupReady) {
        true -> stringResource(R.string.hide_backup_ready, s.backupMb)
        false -> stringResource(R.string.hide_backup_missing)
        null -> stringResource(R.string.hide_state_checking)
    }

    AppCard(modifier = Modifier.fillMaxWidth()) {
        BasicComponent(
            title = stringResource(R.string.hide_section_license),
            summary = "",
            endActions = {
                StatusTag(
                    label = licenseText,
                    backgroundColor = licenseBg,
                    contentColor = licenseFg,
                )
            },
        )
        BasicComponent(
            title = stringResource(R.string.hide_section_backup),
            summary = "",
            endActions = {
                StatusTag(
                    label = backupText,
                    backgroundColor = backupBg,
                    contentColor = backupFg,
                )
            },
        )
    }
}

@Composable
private fun HideTriggerCardMiuix(s: HideUiState, a: HideActions) {
    HideSectionMiuix(R.string.hide_section_trigger) {
        TextField(
            value = s.trigger,
            onValueChange = a.onTriggerChange,
            label = stringResource(R.string.hide_trigger_label),
            useLabelAsPlaceholder = true,
            singleLine = true,
            enabled = !s.busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.hide_trigger_desc),
            style = textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        TextButton(
            text = stringResource(R.string.hide_action_save_trigger),
            onClick = a.onSaveTrigger,
            enabled = !s.busy && s.trigger.length >= 2,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            cornerRadius = 8.dp,
        )
    }
}

@Composable
private fun HideActionCardMiuix(s: HideUiState, a: HideActions) {
    HideSectionMiuix(R.string.hide_section_actions) {
        TextButton(
            text = stringResource(R.string.hide_action_prepare),
            onClick = a.onPrepare,
            enabled = !s.busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            cornerRadius = 8.dp,
        )
        TextButton(
            text = stringResource(R.string.hide_action_hide),
            colors = ButtonDefaults.textButtonColorsPrimary(),
            onClick = a.onHide,
            enabled = !s.busy && s.activated,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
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