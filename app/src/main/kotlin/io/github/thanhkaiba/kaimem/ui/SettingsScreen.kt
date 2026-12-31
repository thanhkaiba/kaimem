package io.github.thanhkaiba.kaimem.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.data.SettingsState
import java.time.LocalTime

@Composable
fun SettingsScreen(
    state: SettingsState,
    notificationsOn: Boolean,
    version: String,
    onBack: () -> Unit,
    onSaveKey: (String) -> Unit,
    onRemoveKey: () -> Unit,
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
                    Text(stringResource(R.string.settings_key_text), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    if (state.hasApiKey) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TickMark(checked = true)
                            Spacer(Modifier.width(10.dp))
                            Text(stringResource(R.string.settings_key_saved), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = onRemoveKey) { Text(stringResource(R.string.settings_key_remove)) }
                        }
                    } else {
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
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        stringResource(R.string.settings_privacy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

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
