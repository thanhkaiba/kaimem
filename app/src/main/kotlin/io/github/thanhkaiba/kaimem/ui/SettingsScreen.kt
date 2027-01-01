package io.github.thanhkaiba.kaimem.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.data.Credential
import io.github.thanhkaiba.kaimem.data.InstallState
import io.github.thanhkaiba.kaimem.data.SettingsState
import java.time.LocalTime
import kotlin.math.roundToInt

/** With a Claude Code token saved: the download of Claude Code itself, which the token needs. */
@Composable
private fun ClaudeCodeStep(install: InstallState, onInstall: () -> Unit) {
    when (install) {
        InstallState.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
            TickMark(checked = true)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.claude_ready), style = MaterialTheme.typography.titleSmall)
        }
        InstallState.Unsupported -> Text(
            stringResource(R.string.claude_unsupported),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        is InstallState.Downloading -> {
            KeepScreenOn()
            LinearProgressIndicator(progress = { install.progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.claude_downloading, (install.progress * 100).roundToInt()),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        InstallState.Missing, is InstallState.Failed -> {
            if (install is InstallState.Failed) {
                Text(
                    stringResource(if (install.mismatch) R.string.claude_mismatch else R.string.claude_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(8.dp))
            }
            Text(stringResource(R.string.claude_missing), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                stringResource(if (install is InstallState.Failed) R.string.claude_retry else R.string.claude_download),
                onClick = onInstall,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** A line to tap for an explanation most people need once, if at all. */
@Composable
private fun More(label: String, text: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Row(
            Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button) { open = !open }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(
                KaiIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp).rotate(if (open) 90f else 0f),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        if (open) {
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** A long download should not be cut off by the screen switching off. */
@Composable
private fun KeepScreenOn() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
}

@Composable
fun SettingsScreen(
    state: SettingsState,
    install: InstallState,
    notificationsOn: Boolean,
    version: String,
    onBack: () -> Unit,
    onSaveKey: (String) -> Unit,
    onRemoveKey: () -> Unit,
    onInstall: () -> Unit,
    onMorning: (LocalTime) -> Unit,
    onEvening: (LocalTime) -> Unit,
    onEnableNotifications: () -> Unit,
) {
    var key by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackBar(stringResource(R.string.settings), onBack) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            SectionLabel(stringResource(R.string.settings_key))
            Spacer(Modifier.height(8.dp))
            PaperCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    if (state.credential == Credential.NONE) {
                        Text(stringResource(R.string.settings_key_text), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = key,
                            onValueChange = { key = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.settings_key_label)) },
                            placeholder = { Text("sk-ant-…") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            shape = MaterialTheme.shapes.large,
                        )
                        Spacer(Modifier.height(12.dp))
                        PrimaryButton(
                            stringResource(R.string.settings_key_save),
                            onClick = {
                                onSaveKey(key)
                                key = ""
                            },
                            modifier = Modifier.fillMaxWidth(),
                            icon = KaiIcons.Key,
                            enabled = key.isNotBlank(),
                        )
                        Spacer(Modifier.height(4.dp))
                        More(stringResource(R.string.settings_key_help_label), stringResource(R.string.settings_key_help))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TickMark(checked = true)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                stringResource(
                                    if (state.credential == Credential.CLAUDE_CODE) R.string.settings_token_saved else R.string.settings_key_saved,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onRemoveKey) { Text(stringResource(R.string.settings_key_remove)) }
                        }
                        if (state.credential == Credential.CLAUDE_CODE) {
                            Spacer(Modifier.height(8.dp))
                            ClaudeCodeStep(install, onInstall)
                        }
                    }
                }
            }
            More(
                stringResource(R.string.settings_privacy_label),
                stringResource(R.string.settings_privacy),
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )

            Spacer(Modifier.height(28.dp))
            SectionLabel(stringResource(R.string.settings_times))
            Spacer(Modifier.height(8.dp))
            PaperCard(Modifier.fillMaxWidth()) {
                Column {
                    TimeRow(stringResource(R.string.settings_morning), stringResource(R.string.settings_morning_sub), state.morning) { picking = "morning" }
                    TimeRow(stringResource(R.string.settings_evening), stringResource(R.string.settings_evening_sub), state.evening) { picking = "evening" }
                }
            }

            if (!notificationsOn) {
                Spacer(Modifier.height(28.dp))
                SectionLabel(stringResource(R.string.settings_notifications))
                Spacer(Modifier.height(8.dp))
                PaperCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp)) {
                        Text(stringResource(R.string.settings_notifications_off), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(12.dp))
                        QuietButton(
                            stringResource(R.string.notice_notifications_action),
                            onEnableNotifications,
                            Modifier.fillMaxWidth(),
                            KaiIcons.Bell,
                        )
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                stringResource(R.string.settings_version, version),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
        }
    }

    picking?.let { which ->
        TimeDialog(
            initial = if (which == "morning") state.morning else state.evening,
            onDismiss = { picking = null },
            onPicked = {
                if (which == "morning") onMorning(it) else onEvening(it)
                picking = null
            },
        )
    }
}

@Composable
private fun TimeRow(title: String, sub: String, time: LocalTime, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(Format.time(time), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(4.dp))
        Icon(KaiIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
