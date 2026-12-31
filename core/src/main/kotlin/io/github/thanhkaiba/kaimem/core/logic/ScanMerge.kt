package io.github.thanhkaiba.kaimem.core.logic

import io.github.thanhkaiba.kaimem.core.ai.PageReading
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.Task

/** What a page scan would change, shown to the person for confirmation before anything is saved. */
data class ScanProposal(
    /** Unticked lines the app does not know yet. */
    val newTasks: List<DraftTask>,
    /** Open tasks whose box is now ticked on paper. */
    val completed: List<Task>,
    /**
     * Unticked lines that match only a task already closed. A second photo of the same page and
     * a task written again for a new day ("Uống thuốc") look the same from here, so the person
     * decides: these are shown but not added unless they pick them.
     */
    val doneBefore: List<DraftTask>,
    /** Lines that are already tracked and need nothing. */
    val alreadyTracked: Int,
    /** Lines ticked on paper that the app never tracked; they are not added. */
    val tickedUntracked: Int,
    val note: String?,
)

object ScanMerge {
    /**
     * Compares what was read on the page with the tasks the app already tracks.
     *
     * The same page is photographed more than once (when written, and again in the evening), so a
     * line is matched to a tracked task by the id the reader returned and, failing that, by a
     * loose comparison of titles. Recently closed tasks are matched too, so a task marked done in
     * the app but not ticked on paper does not come back as new without being asked about.
     */
    fun propose(reading: PageReading, tracked: List<Task>): ScanProposal {
        val byId = tracked.associateBy { it.id }
        val newTasks = mutableListOf<DraftTask>()
        val doneBefore = mutableListOf<DraftTask>()
        val completed = LinkedHashMap<String, Task>()
        var alreadyTracked = 0
        var tickedUntracked = 0

        for (line in reading.lines) {
            val title = line.title.trim()
            if (title.isEmpty()) continue
            val sameTitle = tracked.filter { Titles.same(it.title, title) }
            val named = line.existingId?.let(byId::get)
            // An open task is what a line on the page is about; a closed one with the same name
            // (the same thing, done last week) must not hide it.
            val match = named?.takeIf { it.isOpen }
                ?: sameTitle.firstOrNull { it.isOpen }
                ?: named
                ?: sameTitle.firstOrNull()
            val draft = DraftTask(
                title = title,
                firstStep = line.firstStep?.trim()?.takeIf { it.isNotEmpty() },
                dueDate = line.dueDate,
                dueTime = line.dueTime,
                uncertain = line.uncertain,
                suggestedAt = line.suggestedAt,
            )
            when {
                match != null && match.isOpen && line.checked -> completed[match.id] = match
                match != null && (match.isOpen || line.checked) -> alreadyTracked++
                // The same line can appear twice in one reading (overlapping photos, a model slip).
                match != null -> if (doneBefore.any { Titles.same(it.title, title) }) alreadyTracked++ else doneBefore += draft
                line.checked -> tickedUntracked++
                newTasks.any { Titles.same(it.title, title) } -> alreadyTracked++
                else -> newTasks += draft
            }
        }
        return ScanProposal(newTasks, completed.values.toList(), doneBefore, alreadyTracked, tickedUntracked, reading.note)
    }

    /** The tasks worth showing the reader: open ones, and ones closed within [days] days. */
    fun trackedForReading(tasks: List<Task>, nowMillis: Long, days: Long = 14): List<Task> {
        val cutoff = nowMillis - days * 24 * 60 * 60 * 1000
        return tasks.filter { it.isOpen || (it.closedAt ?: 0) >= cutoff }
    }
}
