package io.github.thanhkaiba.kaimem.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.logic.NowPick
import io.github.thanhkaiba.kaimem.core.logic.Suggestions
import io.github.thanhkaiba.kaimem.core.logic.NowReason
import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.ZonedDateTime

/**
 * Home: one task, and the two ways to write something down.
 *
 * The screen never shows a list. A long list is what a person who puts things off opens, scans,
 * and closes again; one task with a first step small enough to do now is what gets started.
 */
@Composable
fun NowScreen(
    ui: NowUi,
    snackbar: SnackbarHostState,
    onStartFive: (Task) -> Unit,
    onDone: (Task) -> Unit,
    onLater: (Task) -> Unit,
    onDrop: (Task) -> Unit,
    onEdit: (Task) -> Unit,
    onAcceptSuggestion: (Task) -> Unit,
    onDismissSuggestion: (Task) -> Unit,
    onScan: () -> Unit,
    onQuick: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenDayStep: (DayStep) -> Unit,
    onOpenSettings: () -> Unit,
    onEnableNotifications: () -> Unit,
) {
    val res = LocalResources.current
    val today = ui.now.toLocalDate()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Row(
                Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    Format.longDate(today, res),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onOpenTasks) {
                    Icon(KaiIcons.List, contentDescription = stringResource(R.string.all_tasks))
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(KaiIcons.Settings, contentDescription = stringResource(R.string.settings))
                }
            }
        },
        bottomBar = {
            Row(
                Modifier
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                InkButton(stringResource(R.string.action_scan), onScan, Modifier.weight(1.4f), KaiIcons.Camera)
                QuietButton(stringResource(R.string.action_quick), onQuick, Modifier.weight(1f), KaiIcons.Pencil, height = 56.dp)
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!ui.hasApiKey) {
                Notice(
                    KaiIcons.Key,
                    stringResource(R.string.notice_key),
                    stringResource(R.string.notice_key_action),
                    onOpenSettings,
                )
            }
            // Shown next to the key notice, not instead of it: without notifications the app
            // cannot remind at all, with or without a key.
            if (!ui.notificationsOn && ui.openCount > 0) {
                Notice(
                    KaiIcons.Bell,
                    stringResource(R.string.notice_notifications),
                    stringResource(R.string.notice_notifications_action),
                    onEnableNotifications,
                )
            }

            val pick = ui.pick
            if (pick != null) {
                NowCard(pick, ui, onStartFive, onDone, onLater, onDrop, onEdit, onAcceptSuggestion, onDismissSuggestion)
                if (ui.others > 0) {
                    TextButton(onClick = onOpenTasks, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(
                            stringResource(R.string.now_others, ui.others),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Icon(
                            KaiIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (ui.openCount == 0) {
                HowItWorks()
            } else {
                NothingNow()
            }

            ui.dayStep?.let { step ->
                TextButton(onClick = { onOpenDayStep(step) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(
                        stringResource(if (step == DayStep.MORNING) R.string.now_plan_today else R.string.now_look_back),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Icon(KaiIcons.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            ui.nextTimed?.let { next ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        KaiIcons.Clock,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.now_next, Format.due(next, today, res).orEmpty(), next.title),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun NowCard(
    pick: NowPick,
    ui: NowUi,
    onStartFive: (Task) -> Unit,
    onDone: (Task) -> Unit,
    onLater: (Task) -> Unit,
    onDrop: (Task) -> Unit,
    onEdit: (Task) -> Unit,
    onAcceptSuggestion: (Task) -> Unit,
    onDismissSuggestion: (Task) -> Unit,
) {
    val task = pick.task
    val res = LocalResources.current
    val due = Format.due(task, ui.now.toLocalDate(), res)
    PaperCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    reasonText(pick, ui.now),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { onEdit(task) }, modifier = Modifier.size(32.dp)) {
                    Icon(
                        KaiIcons.Pencil,
                        contentDescription = stringResource(R.string.action_edit),
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(task.title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            if (due != null) {
                Spacer(Modifier.height(6.dp))
                Text(due, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Suggestions.pending(task, ui.now)?.let { at ->
                Spacer(Modifier.height(12.dp))
                SuggestedTime(
                    text = Format.due(at.toLocalDate(), at.toLocalTime(), ui.now.toLocalDate(), res).orEmpty(),
                    onAccept = { onAcceptSuggestion(task) },
                    onDismiss = { onDismissSuggestion(task) },
                )
            }

            task.firstStep?.let { step ->
                Spacer(Modifier.height(20.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(stringResource(R.string.first_step_label), style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.height(2.dp))
                        Text(step, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            PrimaryButton(
                stringResource(R.string.action_five_minutes),
                onClick = { onStartFive(task) },
                modifier = Modifier.fillMaxWidth(),
                icon = KaiIcons.Play,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QuietButton(stringResource(R.string.action_done), { onDone(task) }, Modifier.weight(1f), KaiIcons.Check)
                QuietButton(stringResource(R.string.action_later), { onLater(task) }, Modifier.weight(1f), KaiIcons.Clock)
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { onDrop(task) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(
                    stringResource(R.string.action_drop),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun reasonText(pick: NowPick, now: ZonedDateTime): String = stringResource(
    when (pick.reason) {
        // A timed task is brought up a little ahead of its time.
        NowReason.DUE_NOW ->
            if (pick.task.dueAt?.isAfter(now.toLocalDateTime()) == true) R.string.reason_due_soon else R.string.reason_due_now
        NowReason.DUE_TODAY -> R.string.reason_due_today
        NowReason.PLANNED_TODAY -> R.string.reason_planned
        NowReason.CARRIED_OVER -> R.string.reason_carried
        NowReason.ANYTIME -> R.string.reason_anytime
    },
)

/** A one-line prompt with one action, shown above the card when something needs setting up. */
@Composable
private fun Notice(icon: ImageVector, text: String, action: String, onAction: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

/** Shown before the first task exists: the whole method in three lines. */
@Composable
private fun HowItWorks() {
    PaperCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(stringResource(R.string.how_title), style = MaterialTheme.typography.headlineSmall)
            Step(1, stringResource(R.string.how_step_1))
            Step(2, stringResource(R.string.how_step_2))
            Step(3, stringResource(R.string.how_step_3))
        }
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, shape = CircleShape) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Text(number.toString(), style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

/** There are open tasks, but none for this moment (all snoozed or waiting for their time). */
@Composable
private fun NothingNow() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TickMark(checked = true, size = 72.dp)
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.nothing_now_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.nothing_now_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
