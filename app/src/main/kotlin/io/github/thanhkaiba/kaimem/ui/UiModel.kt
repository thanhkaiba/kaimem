package io.github.thanhkaiba.kaimem.ui

import io.github.thanhkaiba.kaimem.core.ai.StuckReason
import io.github.thanhkaiba.kaimem.core.logic.NowPick
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.Task
import java.io.File
import java.time.ZonedDateTime

/** Everything the home screen shows. */
data class NowUi(
    val now: ZonedDateTime,
    val pick: NowPick?,
    /** Other tasks that could also be done now. */
    val others: Int,
    /** The next task that is waiting for its set time. */
    val nextTimed: Task?,
    val openCount: Int,
    val hasApiKey: Boolean,
    val notificationsOn: Boolean,
    /** The daily step worth offering at this hour, if any. */
    val dayStep: DayStep? = null,
)

/** The two daily steps: choosing the day's few tasks, and looking back on the day. */
enum class DayStep { MORNING, EVENING }

/** The bottom sheet that is open, if any. */
sealed interface Sheet {
    data object None : Sheet
    data object QuickAdd : Sheet

    /** Choosing when a task comes back. [countsAsPostpone] is false after the person made a start. */
    data class Snooze(val task: Task, val countsAsPostpone: Boolean) : Sheet

    /** Asking what is in the way of a task that keeps being put off. */
    data class StuckAsk(val task: Task) : Sheet
    data class StuckThinking(val task: Task, val reason: StuckReason) : Sheet

    /** A reworded task and smaller first step to accept or decline. */
    data class StuckProposal(val task: Task, val title: String, val firstStep: String, val fromAi: Boolean) : Sheet
    data class Edit(val task: Task) : Sheet
}

/**
 * A line read from the page. [doneBefore] marks a line that matches a task already closed: it
 * is shown apart and left out unless the person picks it.
 */
data class DraftRow(val key: Int, val draft: DraftTask, val included: Boolean = true, val doneBefore: Boolean = false)

data class CompletedRow(val task: Task, val included: Boolean = true)

/** Where a page scan is: nothing, being read, waiting for confirmation, or failed. */
sealed interface ScanState {
    data object Idle : ScanState
    data class Reading(val image: File?) : ScanState
    data class Review(
        val pageId: String,
        val image: File,
        val drafts: List<DraftRow>,
        val completed: List<CompletedRow>,
        val alreadyTracked: Int,
        val tickedUntracked: Int,
        val note: String?,
    ) : ScanState {
        val newCount: Int get() = drafts.count { it.included && it.draft.title.isNotBlank() }
        val doneCount: Int get() = completed.count { it.included }
    }

    data class Failed(val image: File?, val message: String, val needsKey: Boolean, val canRetry: Boolean) : ScanState
}

/**
 * A short line shown at the bottom of the screen, optionally with one thing to do about it.
 * The action is an undo unless [actionLabel] names something else.
 */
data class Message(val text: String, val action: (suspend () -> Unit)? = null, val actionLabel: String? = null)
