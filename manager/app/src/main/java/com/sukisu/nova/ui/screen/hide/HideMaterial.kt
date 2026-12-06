package com.sukisu.nova.ui.screen.hide

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.sukisu.nova.R
import com.sukisu.nova.ui.component.material.ExpressiveScaffold
import com.sukisu.nova.ui.component.material.TopBarBackButton
import com.sukisu.nova.ui.component.material.expressiveTopAppBarColors
import com.sukisu.nova.ui.component.statustag.StatusTag
import com.sukisu.nova.ui.theme.backgroundAwareColor
import com.sukisu.nova.ui.theme.LocalEnableFloatingBottomBar

@Composable
internal fun HideMaterial(s: HideUiState, a: HideActions) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.hide_panel_title)) },
                navigationIcon = { TopBarBackButton(onClick = a.onBack) },
                colors = expressiveTopAppBarColors(),
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .nestedScroll(scroll.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (s.busy || s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

            HideStatusSection(s)
            HideTriggerSection(s, a)
            HideActionSection(s, a)
            HideLogSection(s)

            Text(
                text = stringResource(R.string.hide_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(if (LocalEnableFloatingBottomBar.current) 96.dp else 16.dp))
        }
    }
}

@Composable
private fun HideStatusSection(s: HideUiState) {
    val licenseBg = if (s.activated) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val licenseFg = if (s.activated) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }
    val licenseText = if (s.activated) {
        stringResource(R.string.hide_license_ok)
    } else {
        stringResource(R.string.hide_license_none)
    }

    val backupBg = when (s.backupReady) {
        true -> MaterialTheme.colorScheme.primaryContainer
        false -> MaterialTheme.colorScheme.errorContainer
        null -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val backupFg = when (s.backupReady) {
        true -> MaterialTheme.colorScheme.onPrimaryContainer
        false -> MaterialTheme.colorScheme.onErrorContainer
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val backupText = when (s.backupReady) {
        true -> stringResource(R.string.hide_backup_ready, s.backupMb)
        false -> stringResource(R.string.hide_backup_missing)
        null -> stringResource(R.string.hide_state_checking)
    }

    HideSection(R.string.hide_section_status) {
        HideInfoRow(
            label = stringResource(R.string.hide_section_license),
            tag = licenseText,
            tagBackground = licenseBg,
            tagContent = licenseFg,
        )
        HideInfoRow(
            label = stringResource(R.string.hide_section_backup),
            tag = backupText,
            tagBackground = backupBg,
            tagContent = backupFg,
        )
    }
}

@Composable
private fun HideInfoRow(
    label: String,
    tag: String,
    tagBackground: androidx.compose.ui.graphics.Color,
    tagContent: androidx.compose.ui.graphics.Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        StatusTag(
            label = tag,
            backgroundColor = tagBackground,
            contentColor = tagContent,
        )
    }
}

@Composable
private fun HideTriggerSection(s: HideUiState, a: HideActions) {
    HideSection(R.string.hide_section_trigger) {
        OutlinedTextField(
            value = s.trigger,
            onValueChange = a.onTriggerChange,
            label = { Text(stringResource(R.string.hide_trigger_label)) },
            singleLine = true,
            enabled = !s.busy,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.hide_trigger_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = a.onSaveTrigger,
            enabled = !s.busy && s.trigger.length >= 2,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
        ) {
            Text(stringResource(R.string.hide_action_save_trigger))
        }
    }
}

@Composable
private fun HideActionSection(s: HideUiState, a: HideActions) {
    HideSection(R.string.hide_section_actions) {
        Button(
            onClick = a.onHide,
            enabled = !s.busy && s.activated,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
        ) {
            Text(stringResource(R.string.hide_action_hide))
        }
        TextButton(
            onClick = a.onPrepare,
            enabled = !s.busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
        ) {
            Text(stringResource(R.string.hide_action_prepare))
        }
        TextButton(
            onClick = a.onDiagnose,
            enabled = !s.busy,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
        ) {
            Text(stringResource(R.string.hide_action_diagnose))
        }
    }
}

@Composable
private fun HideLogSection(s: HideUiState) {
    HideSection(R.string.hide_section_log) {
        SelectionContainer {
            Text(
                text = s.log.ifBlank { stringResource(R.string.hide_log_idle) },
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = if (s.log.isBlank()) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun HideSection(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceContainerLow),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}