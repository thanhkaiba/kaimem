package io.github.thanhkaiba.kaimem.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * After a page is photographed: what the app read, for the person to check before it is saved.
 *
 * Handwriting is read imperfectly, so nothing is saved unseen. The photo stays at the top to
 * compare against, every line can be corrected in place, and lines the reader was unsure about
 * are pointed out.
 */
@Composable
fun ScanScreen(
    state: ScanState,
    today: LocalDate,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onPickImage: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleDraft: (Int) -> Unit,
    onChangeDraft: (Int, DraftTask) -> Unit,
    onToggleCompleted: (String) -> Unit,
    onConfirm: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                Modifier
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onCancel) { Icon(KaiIcons.Close, contentDescription = stringResource(R.string.action_cancel)) }
                Text(
                    stringResource(if (state is ScanState.Review) R.string.scan_review_title else R.string.scan_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 4.dp),
                )
                IconButton(onClick = onPickImage) {
                    Icon(KaiIcons.Image, contentDescription = stringResource(R.string.scan_pick_image))
                }
            }
        },
        bottomBar = {
            if (state is ScanState.Review) {
                Box(
                    Modifier
                        .navigationBarsPadding()
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    val new = state.newCount
                    val done = state.doneCount
                    if (new == 0 && done == 0) {
                        QuietButton(stringResource(R.string.action_close), onCancel, Modifier.fillMaxWidth(), height = 56.dp)
                    } else {
                        PrimaryButton(
                            when {
                                new > 0 && done > 0 -> stringResource(R.string.scan_save_both, new, done)
                                new > 0 -> stringResource(R.string.scan_save_new, new)
                                else -> stringResource(R.string.scan_save_done, done)
                            },
                            onConfirm,
                            Modifier.fillMaxWidth(),
                            KaiIcons.Check,
                        )
                    }
                }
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
            when (state) {
                ScanState.Idle -> Unit
                is ScanState.Reading -> {
                    PagePhoto(state.image)
                    Spacer(Modifier.height(24.dp))
                    Text(stringResource(R.string.scan_reading), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.scan_reading_sub),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is ScanState.Failed -> {
                    PagePhoto(state.image)
                    Spacer(Modifier.height(24.dp))
                    Text(state.message, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (state.needsKey) {
                            PrimaryButton(stringResource(R.string.notice_key_action), onOpenSettings, Modifier.fillMaxWidth(), KaiIcons.Key)
                        }
                        if (state.canRetry) {
                            PrimaryButton(stringResource(R.string.action_retry), onRetry, Modifier.fillMaxWidth())
                        }
                        QuietButton(stringResource(R.string.scan_pick_image), onPickImage, Modifier.fillMaxWidth(), KaiIcons.Image)
                    }
                }
                is ScanState.Review -> Review(state, today, onToggleDraft, onChangeDraft, onToggleCompleted)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Review(
    state: ScanState.Review,
    today: LocalDate,
    onToggleDraft: (Int) -> Unit,
    onChangeDraft: (Int, DraftTask) -> Unit,
    onToggleCompleted: (String) -> Unit,
) {
    PagePhoto(state.image)
    Spacer(Modifier.height(20.dp))

    if (state.drafts.isEmpty() && state.completed.isEmpty()) {
        Text(
            state.note ?: stringResource(if (state.alreadyTracked > 0) R.string.scan_nothing_new else R.string.scan_no_boxes),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.scan_box_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (state.drafts.isNotEmpty()) {
        SectionLabel(stringResource(R.string.scan_new, state.drafts.size))
        Spacer(Modifier.height(4.dp))
        val offered = state.drafts.filter { it.included && it.draft.pendingSuggestion() != null }
        if (offered.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.scan_suggest_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (offered.size > 1) {
                    TextButton(onClick = { offered.forEach { onChangeDraft(it.key, it.draft.acceptSuggestion()) } }) {
                        Text(stringResource(R.string.scan_suggest_accept_all))
                    }
                }
            }
        }
        for (row in state.drafts) {
            DraftLine(row, today, { onToggleDraft(row.key) }, { onChangeDraft(row.key, it) })
        }
        Spacer(Modifier.height(16.dp))
    }

    if (state.completed.isNotEmpty()) {
        SectionLabel(stringResource(R.string.scan_ticked, state.completed.size))
        Spacer(Modifier.height(4.dp))
        for (row in state.completed) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onToggleCompleted(row.task.id) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TickBox(row.included, { onToggleCompleted(row.task.id) })
                Text(
                    row.task.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textDecoration = if (row.included) TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    val footnotes = buildList {
        if (state.alreadyTracked > 0) add(stringResource(R.string.scan_already, state.alreadyTracked))
        if (state.tickedUntracked > 0) add(stringResource(R.string.scan_ticked_untracked, state.tickedUntracked))
    }
    for (line in footnotes) {
        Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun DraftLine(row: DraftRow, today: LocalDate, onToggle: () -> Unit, onChange: (DraftTask) -> Unit) {
    val res = LocalResources.current
    var editingDue by remember(row.key) { mutableStateOf(false) }
    val draft = row.draft
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        TickBox(row.included, { onToggle() })
        Column(
            Modifier
                .weight(1f)
                .padding(top = 10.dp, bottom = 6.dp),
        ) {
            BasicTextField(
                value = draft.title,
                onValueChange = { onChange(draft.copy(title = it, uncertain = false)) },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = if (row.included) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            if (draft.uncertain) {
                Text(
                    stringResource(R.string.scan_uncertain),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssistChip(
                    onClick = { editingDue = !editingDue },
                    label = { Text(Format.due(draft.dueDate, draft.dueTime, today, res) ?: stringResource(R.string.due_add)) },
                    leadingIcon = { Icon(KaiIcons.Clock, contentDescription = null, modifier = Modifier.width(18.dp)) },
                )
            }
            if (editingDue) {
                DueEditor(draft.dueDate, draft.dueTime, today, onChange = { d, t -> onChange(draft.copy(dueDate = d, dueTime = t)) })
            }
            val suggested = draft.pendingSuggestion()
            if (suggested != null && row.included) {
                SuggestedTime(
                    text = Format.due(suggested.toLocalDate(), suggested.toLocalTime(), today, res).orEmpty(),
                    onAccept = { onChange(draft.acceptSuggestion()) },
                    onDismiss = { onChange(draft.copy(suggestedAt = null)) },
                )
            }
        }
    }
}

/**
 * The reminder time on offer for a draft, or null once the task has a time or the offer was
 * declined. A date the person set meanwhile wins over the proposed one.
 */
private fun DraftTask.pendingSuggestion(): LocalDateTime? {
    val at = suggestedAt ?: return null
    if (dueTime != null) return null
    return LocalDateTime.of(dueDate ?: at.toLocalDate(), at.toLocalTime())
}

private fun DraftTask.acceptSuggestion(): DraftTask {
    val at = pendingSuggestion() ?: return this
    return copy(dueDate = at.toLocalDate(), dueTime = at.toLocalTime(), suggestedAt = null)
}

/**
 * A reminder time the reader proposes for a line that names none. It is drawn apart from the
 * task's own date so it cannot be mistaken for something the person wrote, and it turns into a
 * reminder only when accepted.
 */
@Composable
private fun SuggestedTime(text: String, onAccept: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp, end = 4.dp),
    ) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(KaiIcons.Spark, contentDescription = null, modifier = Modifier.width(18.dp))
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(stringResource(R.string.scan_suggest_label), style = MaterialTheme.typography.labelSmall)
                Text(text, style = MaterialTheme.typography.titleSmall)
            }
            TextButton(onClick = onAccept, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(stringResource(R.string.scan_suggest_accept))
            }
            IconButton(onClick = onDismiss) {
                Icon(KaiIcons.Close, contentDescription = stringResource(R.string.scan_suggest_dismiss), modifier = Modifier.width(18.dp))
            }
        }
    }
}

/** The photographed page, shown short by default; a tap shows all of it. */
@Composable
private fun PagePhoto(file: File?) {
    var expanded by remember { mutableStateOf(false) }
    val bitmap by produceState<ImageBitmap?>(null, file) {
        value = if (file == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                // Half size is plenty for the screen and quarters the memory.
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 })?.asImageBitmap()
            }
        }
    }
    val shape = MaterialTheme.shapes.large
    val current = bitmap
    if (current == null) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(shape),
        ) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxSize()) {}
        }
    } else {
        Image(
            bitmap = current,
            contentDescription = stringResource(R.string.scan_photo),
            contentScale = if (expanded) ContentScale.FillWidth else ContentScale.Crop,
            // Cropped, it shows the top of the page: that is where a day's list starts.
            alignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expanded) Modifier else Modifier.height(200.dp))
                .clip(shape)
                .clickable { expanded = !expanded },
        )
    }
}
