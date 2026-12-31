package io.github.thanhkaiba.kaimem.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.logic.DayPlan
import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.LocalDate

/**
 * Morning: a few tasks for the day, to be copied by hand into the notebook.
 *
 * Writing the plan out is the point. A plan a person wrote themselves is one they are more
 * likely to act on, and it puts the day's tasks on the page they will tick them off on.
 */
@Composable
fun MorningScreen(
    candidates: List<Task>,
    timedToday: List<Task>,
    today: LocalDate,
    onBack: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val res = LocalContext.current.resources
    var picked by rememberSaveable(candidates.map { it.id }) {
        val planned = candidates.filter { it.plannedFor == today }.map { it.id }
        mutableStateOf(planned.ifEmpty { candidates.take(DayPlan.TASKS_PER_DAY).map { it.id } })
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackBar(Format.longDate(today, res), onBack) },
        bottomBar = {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                PrimaryButton(
                    stringResource(R.string.morning_confirm),
                    onClick = { onConfirm(picked.toSet()) },
                    modifier = Modifier.fillMaxWidth(),
                    icon = KaiIcons.Check,
                    enabled = picked.isNotEmpty(),
                )
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Text(stringResource(R.string.morning_title), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.morning_text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))

            if (candidates.isEmpty()) {
                Text(stringResource(R.string.morning_empty), style = MaterialTheme.typography.bodyLarge)
            }
            for (task in candidates) {
                val on = task.id in picked
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { picked = if (on) picked - task.id else picked + task.id },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TickBox(on, { picked = if (it) picked + task.id else picked - task.id })
                    Column(
                        Modifier
                            .weight(1f)
                            .padding(vertical = 10.dp),
                    ) {
                        Text(task.title, style = MaterialTheme.typography.bodyLarge)
                        Format.due(task, today, res)?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (picked.size > DayPlan.TASKS_PER_DAY) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.morning_too_many),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            if (timedToday.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                SectionLabel(stringResource(R.string.morning_timed))
                Spacer(Modifier.height(6.dp))
                for (task in timedToday) {
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text(
                            Format.time(task.dueTime!!),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(56.dp),
                        )
                        Text(task.title, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Evening: photograph the page so ticked boxes are picked up, then decide about what is left.
 *
 * What was done comes first and nothing is called late: guilt about unfinished tasks is a
 * reliable way to make a person avoid the list tomorrow.
 */
@Composable
fun EveningScreen(
    doneToday: List<Task>,
    leftOver: List<Task>,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onTomorrow: (Task) -> Unit,
    onSplit: (Task) -> Unit,
    onDrop: (Task) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { BackBar(stringResource(R.string.evening_bar), onBack) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Text(
                if (doneToday.isEmpty()) stringResource(R.string.evening_title_none) else stringResource(R.string.evening_title, doneToday.size),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.evening_text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            InkButton(stringResource(R.string.evening_scan), onScan, Modifier.fillMaxWidth(), KaiIcons.Camera)

            if (leftOver.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                SectionLabel(stringResource(R.string.evening_left, leftOver.size))
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (task in leftOver) {
                        PaperCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 4.dp)) {
                                Text(task.title, style = MaterialTheme.typography.titleMedium)
                                Row {
                                    TextButton(onClick = { onTomorrow(task) }) { Text(stringResource(R.string.evening_tomorrow)) }
                                    TextButton(onClick = { onSplit(task) }) { Text(stringResource(R.string.evening_split)) }
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = { onDrop(task) }) {
                                        Text(stringResource(R.string.evening_drop), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (doneToday.isNotEmpty()) {
                Spacer(Modifier.height(28.dp))
                SectionLabel(stringResource(R.string.evening_done))
                Spacer(Modifier.height(4.dp))
                for (task in doneToday) {
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TickMark(checked = true)
                        Spacer(Modifier.width(12.dp))
                        Text(task.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}
