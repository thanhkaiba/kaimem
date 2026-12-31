package io.github.thanhkaiba.kaimem.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.thanhkaiba.kaimem.Format
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.model.Task
import kotlinx.coroutines.delay

/**
 * Five minutes on one task.
 *
 * The promise is small on purpose: starting is the hard part, and "only five minutes" is easy to
 * say yes to. Stopping when the time is up is a real, accepted outcome, not a failure.
 */
@Composable
fun FocusScreen(
    task: Task,
    endsAt: Long,
    totalMillis: Long,
    clock: () -> Long,
    onDone: () -> Unit,
    onMore: () -> Unit,
    onStop: () -> Unit,
) {
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(endsAt) {
        while (true) {
            now = clock()
            delay(250)
        }
    }
    val remaining = (endsAt - now).coerceAtLeast(0)
    val finished = remaining == 0L

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { BackBar(stringResource(R.string.focus_bar), onStop) },
        bottomBar = {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PrimaryButton(stringResource(R.string.action_done), onDone, Modifier.fillMaxWidth(), KaiIcons.Check)
                if (finished) {
                    QuietButton(stringResource(R.string.focus_more), onMore, Modifier.fillMaxWidth())
                    TextButton(onClick = onStop) {
                        Text(stringResource(R.string.focus_stop), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    QuietButton(stringResource(R.string.focus_stop), onStop, Modifier.fillMaxWidth())
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(16.dp))
            Countdown(remaining, totalMillis)
            Spacer(Modifier.height(28.dp))
            Text(task.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            if (finished) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.focus_finished),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                task.firstStep?.let { step ->
                    Spacer(Modifier.height(20.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text(stringResource(R.string.focus_start_with), style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(2.dp))
                            Text(step, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** The time left, inside a ring that empties as it runs down. */
@Composable
private fun Countdown(remaining: Long, total: Long) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.primary
    val fraction = if (total > 0) (remaining.toFloat() / total).coerceIn(0f, 1f) else 0f
    Box(Modifier.size(232.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = 10.dp.toPx()
            val inset = width / 2
            val arcSize = Size(size.width - width, size.height - width)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(width))
            drawArc(ink, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(width, cap = StrokeCap.Round))
        }
        Text(Format.countdown(remaining), style = MaterialTheme.typography.displayLarge)
    }
}
