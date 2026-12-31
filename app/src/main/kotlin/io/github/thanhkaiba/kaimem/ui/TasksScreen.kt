package io.github.thanhkaiba.kaimem.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.model.Task
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import java.time.Instant
import java.time.ZonedDateTime

/** Screen bar with a back arrow and a title, shared by the secondary screens. */
@Composable
fun BackBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(KaiIcons.Back, contentDescription = stringResource(R.string.action_back)) }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
        )
        actions()
    }
}

/** Every task, for looking something up or fixing it. Not the place work starts from. */
@Composable
fun TasksScreen(
    tasks: List<Task>,
    now: ZonedDateTime,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onToggleDone: (Task, Boolean) -> Unit,
    onEdit: (Task) -> Unit,
    onQuick: () -> Unit,
    onOpenDayStep: (DayStep) -> Unit,
) {
    val today = now.toLocalDate()
    val groups = remember(tasks, today) {
        val open = tasks.filter { it.isOpen }
        val forToday = open.filter { (it.dueDate != null && !it.dueDate!!.isAfter(today)) || it.plannedFor == today }
        val upcoming = open.filter { it.dueDate != null && it.dueDate!!.isAfter(today) && it.plannedFor != today }
        val someday = open.filter { it.dueDate == null && it.plannedFor != today }
        val done = tasks.filter { it.status == TaskStatus.DONE }.sortedByDescending { it.closedAt }.take(30)
        listOf(
            R.string.tasks_today to forToday.sortedWith(compareBy<Task> { it.dueDate ?: today }.thenBy { it.dueTime }.thenBy { it.createdAt }),
            R.string.tasks_upcoming to upcoming.sortedWith(compareBy<Task> { it.dueDate }.thenBy { it.dueTime }),
            R.string.tasks_someday to someday.sortedBy { it.createdAt },
            R.string.tasks_done to done,
        ).filter { it.second.isNotEmpty() }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            BackBar(stringResource(R.string.all_tasks), onBack) {
                IconButton(onClick = onQuick) { Icon(KaiIcons.Plus, contentDescription = stringResource(R.string.action_quick)) }
            }
        },
    ) { padding ->
        if (groups.isEmpty()) {
            Text(
                stringResource(R.string.tasks_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(padding)
                    .padding(24.dp),
            )
            return@Scaffold
        }
        LazyColumn(
            Modifier
                .padding(padding)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 20.dp, bottom = 32.dp),
        ) {
            item(key = "day-steps") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuietButton(stringResource(R.string.tasks_plan_today), { onOpenDayStep(DayStep.MORNING) }, Modifier.weight(1f), height = 44.dp)
                    QuietButton(stringResource(R.string.tasks_look_back), { onOpenDayStep(DayStep.EVENING) }, Modifier.weight(1f), height = 44.dp)
                }
            }
            for ((label, group) in groups) {
                item(key = "label-$label") {
                    SectionLabel(stringResource(label), Modifier.padding(start = 12.dp, top = 20.dp, bottom = 4.dp))
                }
                items(group, key = { it.id }) { task ->
                    TaskRow(task, now, onToggleDone, onEdit)
                }
            }
        }
    }
}

@Composable
private fun TaskRow(task: Task, now: ZonedDateTime, onToggleDone: (Task, Boolean) -> Unit, onEdit: (Task) -> Unit) {
    val res = LocalResources.current
    val today = now.toLocalDate()
    val done = !task.isOpen
    val details = buildList {
        Format.due(task, today, res)?.let(::add)
        val snoozed = task.snoozedUntil
        if (!done && snoozed != null && snoozed > now.toInstant().toEpochMilli()) {
            val until = Instant.ofEpochMilli(snoozed).atZone(now.zone)
            add(stringResource(R.string.tasks_snoozed, Format.due(until.toLocalDate(), until.toLocalTime(), today, res).orEmpty()))
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onEdit(task) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TickBox(done, { onToggleDone(task, it) })
        Column(
            Modifier
                .weight(1f)
                .padding(vertical = 10.dp),
        ) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            )
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
