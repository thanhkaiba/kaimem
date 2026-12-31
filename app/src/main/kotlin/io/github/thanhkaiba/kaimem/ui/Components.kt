package io.github.thanhkaiba.kaimem.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** The main action of a screen: one per screen, in the pen-tick red. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(56.dp),
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 24.dp),
    ) {
        ButtonContent(text, icon)
    }
}

/** A solid ink button, for writing things down (photographing a page). */
@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Button(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
        ),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        ButtonContent(text, icon)
    }
}

/** A secondary action: outlined, same height as the others so rows line up. */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 52.dp,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(height),
        shape = CircleShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        ButtonContent(text, icon)
    }
}

@Composable
private fun ButtonContent(text: String, icon: ImageVector?) {
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** A flat card on the paper background. */
@Composable
fun PaperCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.extraLarge,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

/** A small heading above a group of rows. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * The checkbox as it is drawn in the notebook: a rounded square, and when ticked, a red tick
 * that runs past the corner the way a pen does.
 */
@Composable
fun TickMark(checked: Boolean, modifier: Modifier = Modifier, size: Dp = 24.dp, boxColor: Color = MaterialTheme.colorScheme.onSurface) {
    val tick = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / 24f
        val stroke = 2f * unit
        drawRoundRect(
            color = boxColor.copy(alpha = if (checked) 0.45f else 1f),
            topLeft = Offset(4f * unit, 5f * unit),
            size = Size(15f * unit, 15f * unit),
            cornerRadius = CornerRadius(3.5f * unit),
            style = Stroke(width = stroke),
        )
        if (checked) {
            val path = Path().apply {
                moveTo(8f * unit, 12.5f * unit)
                lineTo(11.5f * unit, 16f * unit)
                lineTo(21f * unit, 3.5f * unit)
            }
            drawPath(path, tick, style = Stroke(width = 2.6f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** [TickMark] with a full-size touch target. */
@Composable
fun TickBox(checked: Boolean, onToggle: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .defaultMinSize(48.dp, 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        TickMark(checked)
    }
}

/**
 * Chooses when a task is due: no date, today, tomorrow or a picked date, and optionally a time.
 * The common answers are one tap; the calendar is there for the rest.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DueEditor(
    date: LocalDate?,
    time: LocalTime?,
    today: LocalDate,
    onChange: (LocalDate?, LocalTime?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    val res = LocalResources.current
    val otherDay = date != null && date != today && date != today.plusDays(1)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // Wraps, so that no choice ends up off the edge of the screen.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = date == null, onClick = { onChange(null, null) }, label = { Text(stringResource(R.string.due_none)) })
            FilterChip(selected = date == today, onClick = { onChange(today, time) }, label = { Text(stringResource(R.string.day_today)) })
            FilterChip(
                selected = date == today.plusDays(1),
                onClick = { onChange(today.plusDays(1), time) },
                label = { Text(stringResource(R.string.day_tomorrow)) },
            )
            FilterChip(
                selected = otherDay,
                onClick = { pickingDate = true },
                label = { Text(if (otherDay) Format.day(date!!, today, res) else stringResource(R.string.due_pick_date)) },
                leadingIcon = { Icon(KaiIcons.Calendar, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }
        if (date != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = time != null,
                    onClick = { pickingTime = true },
                    label = { Text(time?.let(Format::time) ?: stringResource(R.string.due_add_time)) },
                    leadingIcon = { Icon(KaiIcons.Clock, contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
                if (time != null) {
                    TextButton(onClick = { onChange(date, null) }) { Text(stringResource(R.string.due_remove_time)) }
                }
            }
        }
    }

    if (pickingDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: today).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate(), time)
                    }
                    pickingDate = false
                }) { Text(stringResource(R.string.action_choose)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) {
            DatePicker(state)
        }
    }

    if (pickingTime) {
        TimeDialog(
            initial = time ?: LocalTime.of(9, 0),
            onDismiss = { pickingTime = false },
            onPicked = {
                onChange(date, it)
                pickingTime = false
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPicked: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPicked(LocalTime.of(state.hour, state.minute)) }) { Text(stringResource(R.string.action_choose)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state) } },
    )
}

/**
 * A reminder time proposed for a task that names none. It is drawn apart from the task's own
 * date so it cannot be mistaken for something the person wrote, and it turns into a reminder only
 * when accepted. Without [onDismiss] the offer cannot be declined here, only taken or left.
 */
@Composable
fun SuggestedTime(text: String, onAccept: () -> Unit, modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp, end = if (onDismiss == null) 4.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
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
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) {
                    Icon(KaiIcons.Close, contentDescription = stringResource(R.string.scan_suggest_dismiss), modifier = Modifier.width(18.dp))
                }
            }
        }
    }
}
