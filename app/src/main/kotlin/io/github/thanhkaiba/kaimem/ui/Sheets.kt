package io.github.thanhkaiba.kaimem.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalResources
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.ai.StuckReason
import io.github.thanhkaiba.kaimem.core.logic.Snooze
import io.github.thanhkaiba.kaimem.core.logic.SnoozeChoice
import io.github.thanhkaiba.kaimem.core.logic.Suggestions
import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** What the sheets ask the rest of the app to do. */
class SheetActions(
    val dismiss: () -> Unit,
    val quickAdd: (String) -> Unit,
    val snooze: (Task, SnoozeChoice, Boolean) -> Unit,
    val stuckReason: (Task, StuckReason) -> Unit,
    val notNow: (Task) -> Unit,
    val acceptProposal: (Sheet.StuckProposal) -> Unit,
    val keepAsIs: (Task) -> Unit,
    val saveEdit: (Task, String, String, LocalDate?, LocalTime?) -> Unit,
    val drop: (Task) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetHost(sheet: Sheet, now: ZonedDateTime, morning: LocalTime, hasApiKey: Boolean, actions: SheetActions) {
    if (sheet == Sheet.None) return
    ModalBottomSheet(
        onDismissRequest = actions.dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 28.dp),
        ) {
            when (sheet) {
                Sheet.None -> Unit
                Sheet.QuickAdd -> QuickAdd(hasApiKey, actions.quickAdd)
                is Sheet.Snooze -> SnoozeChoices(sheet, now, morning, actions.snooze)
                is Sheet.StuckAsk -> StuckAsk(sheet.task, actions.stuckReason, actions.notNow)
                is Sheet.StuckThinking -> StuckThinking()
                is Sheet.StuckProposal -> StuckProposal(sheet, actions.acceptProposal, actions.keepAsIs)
                is Sheet.Edit -> EditTask(sheet.task, now, actions.saveEdit, actions.drop)
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String, sub: String? = null) {
    Text(text, style = MaterialTheme.typography.headlineSmall)
    if (sub != null) {
        Spacer(Modifier.height(4.dp))
        Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(20.dp))
}

/** Writing a task down without the notebook: one field, typed or spoken, saved at once. */
@Composable
private fun QuickAdd(hasApiKey: Boolean, onAdd: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var noVoice by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!heard.isNullOrBlank()) text = if (text.isBlank()) heard else "$text $heard"
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    SheetTitle(stringResource(R.string.quick_title))
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus),
        placeholder = { Text(stringResource(R.string.quick_placeholder)) },
        trailingIcon = {
            IconButton(onClick = {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                try {
                    voice.launch(intent)
                } catch (e: ActivityNotFoundException) {
                    noVoice = true
                }
            }) {
                Icon(KaiIcons.Mic, contentDescription = stringResource(R.string.quick_voice))
            }
        },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onAdd(text.trim()) }),
        minLines = 2,
        maxLines = 5,
        shape = MaterialTheme.shapes.large,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(
            when {
                noVoice -> R.string.quick_no_voice
                hasApiKey -> R.string.quick_hint
                else -> R.string.quick_hint_no_key
            },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))
    PrimaryButton(
        stringResource(R.string.quick_save),
        onClick = { onAdd(text.trim()) },
        modifier = Modifier.fillMaxWidth(),
        enabled = text.isNotBlank(),
    )
}

@Composable
private fun SnoozeChoices(sheet: Sheet.Snooze, now: ZonedDateTime, morning: LocalTime, onSnooze: (Task, SnoozeChoice, Boolean) -> Unit) {
    SheetTitle(
        stringResource(if (sheet.countsAsPostpone) R.string.snooze_title else R.string.snooze_title_after_start),
        sheet.task.title,
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (choice in Snooze.choices(now)) {
            val until = Snooze.until(choice, now, morning)
            val label = stringResource(
                when (choice) {
                    SnoozeChoice.ONE_HOUR -> R.string.snooze_hour
                    SnoozeChoice.THIS_EVENING -> R.string.snooze_evening
                    SnoozeChoice.TOMORROW -> R.string.snooze_tomorrow
                },
            )
            QuietButton(
                "$label  ·  ${Format.time(until.toLocalTime())}",
                onClick = { onSnooze(sheet.task, choice, sheet.countsAsPostpone) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Asked instead of a third "later": naming what is in the way is the first step past it. */
@Composable
private fun StuckAsk(task: Task, onReason: (Task, StuckReason) -> Unit, onNotNow: (Task) -> Unit) {
    SheetTitle(stringResource(R.string.stuck_title), task.title)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        QuietButton(stringResource(R.string.stuck_too_big), { onReason(task, StuckReason.TOO_BIG) }, Modifier.fillMaxWidth())
        QuietButton(stringResource(R.string.stuck_unclear), { onReason(task, StuckReason.UNCLEAR) }, Modifier.fillMaxWidth())
        QuietButton(stringResource(R.string.stuck_dread), { onReason(task, StuckReason.DREAD) }, Modifier.fillMaxWidth())
        TextButton(onClick = { onNotNow(task) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.stuck_not_now), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StuckThinking() {
    Row(Modifier.padding(vertical = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
        Spacer(Modifier.width(16.dp))
        Text(stringResource(R.string.stuck_thinking), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun StuckProposal(sheet: Sheet.StuckProposal, onAccept: (Sheet.StuckProposal) -> Unit, onKeep: (Task) -> Unit) {
    SheetTitle(stringResource(R.string.proposal_title))
    if (sheet.title != sheet.task.title) {
        SectionLabel(stringResource(R.string.proposal_new_title))
        Spacer(Modifier.height(4.dp))
        Text(sheet.title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
    }
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(stringResource(R.string.first_step_label), style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.height(2.dp))
            Text(sheet.firstStep, style = MaterialTheme.typography.titleMedium)
        }
    }
    Spacer(Modifier.height(24.dp))
    PrimaryButton(stringResource(R.string.proposal_accept), { onAccept(sheet) }, Modifier.fillMaxWidth())
    Spacer(Modifier.height(10.dp))
    QuietButton(stringResource(R.string.proposal_keep), { onKeep(sheet.task) }, Modifier.fillMaxWidth())
}

@Composable
private fun EditTask(
    task: Task,
    now: ZonedDateTime,
    onSave: (Task, String, String, LocalDate?, LocalTime?) -> Unit,
    onDrop: (Task) -> Unit,
) {
    val today = now.toLocalDate()
    val res = LocalResources.current
    var title by rememberSaveable(task.id) { mutableStateOf(task.title) }
    var step by rememberSaveable(task.id) { mutableStateOf(task.firstStep.orEmpty()) }
    var date by remember(task.id) { mutableStateOf(task.dueDate) }
    var time by remember(task.id) { mutableStateOf(task.dueTime) }

    SheetTitle(stringResource(R.string.edit_title))
    OutlinedTextField(
        value = title,
        onValueChange = { title = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.edit_task)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = MaterialTheme.shapes.large,
    )
    Spacer(Modifier.height(12.dp))
    OutlinedTextField(
        value = step,
        onValueChange = { step = it },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.edit_first_step)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = MaterialTheme.shapes.large,
    )
    Spacer(Modifier.height(16.dp))
    SectionLabel(stringResource(R.string.edit_due))
    Spacer(Modifier.height(4.dp))
    DueEditor(date, time, today, onChange = { d, t -> date = d; time = t })
    // Offered against what is in the fields now; taking it fills them in, and saving keeps it.
    Suggestions.pending(task.copy(dueDate = date, dueTime = time), now)?.let { at ->
        Spacer(Modifier.height(8.dp))
        SuggestedTime(
            text = Format.due(at.toLocalDate(), at.toLocalTime(), today, res).orEmpty(),
            onAccept = { date = at.toLocalDate(); time = at.toLocalTime() },
        )
    }
    Spacer(Modifier.height(24.dp))
    PrimaryButton(
        stringResource(R.string.action_save),
        onClick = { onSave(task, title, step, date, time) },
        modifier = Modifier.fillMaxWidth(),
        enabled = title.isNotBlank(),
    )
    if (task.isOpen) {
        TextButton(onClick = { onDrop(task) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_drop), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
