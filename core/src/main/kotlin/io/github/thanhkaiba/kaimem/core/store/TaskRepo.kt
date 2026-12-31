package io.github.thanhkaiba.kaimem.core.store

import io.github.thanhkaiba.kaimem.core.logic.Suggestions
import io.github.thanhkaiba.kaimem.core.model.AppData
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.Page
import io.github.thanhkaiba.kaimem.core.model.Task
import io.github.thanhkaiba.kaimem.core.model.TaskSource
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import kotlinx.coroutines.flow.StateFlow
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.UUID

/** Every change the app makes to tasks goes through here. */
class TaskRepo(
    private val store: TaskStore,
    /** Fixed in tests. Left null, the time zone is looked up each time, so a trip is noticed. */
    private val fixedClock: Clock? = null,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val clock: Clock get() = fixedClock ?: Clock.systemDefaultZone()

    val data: StateFlow<AppData> get() = store.data

    fun now(): ZonedDateTime = ZonedDateTime.now(clock)

    fun task(id: String): Task? = store.data.value.tasks.firstOrNull { it.id == id }

    suspend fun add(draft: DraftTask, source: TaskSource, pageId: String? = null): Task =
        addAll(listOf(draft), source, pageId).first()

    suspend fun addAll(drafts: List<DraftTask>, source: TaskSource, pageId: String? = null): List<Task> {
        val created = drafts.map { it.toTask(source, pageId) }
        store.update { it.copy(tasks = it.tasks + created) }
        return created
    }

    suspend fun addPage(id: String, fileName: String): Page {
        val page = Page(id = id, fileName = fileName, capturedAt = clock.millis())
        store.update { it.copy(pages = it.pages + page) }
        return page
    }

    suspend fun markDone(ids: Collection<String>) = close(ids, TaskStatus.DONE)

    suspend fun markDone(id: String) = close(listOf(id), TaskStatus.DONE)

    /** "Not doing this any more": kept in the data, gone from every list of things to do. */
    suspend fun drop(id: String) = close(listOf(id), TaskStatus.DROPPED)

    suspend fun reopen(id: String) = change(id) {
        it.copy(status = TaskStatus.OPEN, closedAt = null, snoozedUntil = null, remindAt = null)
    }

    /**
     * Hides the task until [until]. [countsAsPostpone] is false when the person made a start
     * (stopping after five minutes of work is progress, not putting it off).
     */
    suspend fun snooze(id: String, until: ZonedDateTime, remind: Boolean, countsAsPostpone: Boolean) = change(id) {
        val millis = until.toInstant().toEpochMilli()
        val day = until.toLocalDate()
        it.copy(
            // Put off to a later day, a dated task moves with it and keeps its time. Left on the
            // old date, its time would never come round again and nothing would remind.
            dueDate = if (it.dueDate != null && it.dueDate.isBefore(day)) day else it.dueDate,
            snoozedUntil = millis,
            remindAt = if (remind) millis else null,
            postponeCount = if (countsAsPostpone) it.postponeCount + 1 else it.postponeCount,
        )
    }

    suspend fun clearPostpones(id: String) = change(id) { it.copy(postponeCount = 0) }

    suspend fun edit(id: String, title: String, firstStep: String?, dueDate: LocalDate?, dueTime: LocalTime?) = change(id) {
        it.copy(
            title = title.trim().ifEmpty { it.title },
            firstStep = firstStep?.trim()?.takeIf(String::isNotEmpty),
            dueDate = dueDate,
            // A time without a date has no meaning.
            dueTime = if (dueDate != null) dueTime else null,
            // Once the person has set a time themselves, the proposed one is moot.
            suggestedAt = if (dueDate != null && dueTime != null) null else it.suggestedAt,
        )
    }

    /** Makes the proposed reminder time the task's own. A proposal that has passed is just cleared. */
    suspend fun acceptSuggestion(id: String) = change(id) {
        val at = Suggestions.pending(it, now())
        if (at == null) {
            it.copy(suggestedAt = null)
        } else {
            it.copy(dueDate = at.toLocalDate(), dueTime = at.toLocalTime(), suggestedAt = null)
        }
    }

    suspend fun dismissSuggestion(id: String) = change(id) { it.copy(suggestedAt = null) }

    /** Replaces the wording and first step, and gives the task a fresh start. */
    suspend fun rewrite(id: String, title: String, firstStep: String) = change(id) {
        it.copy(
            title = title.trim().ifEmpty { it.title },
            firstStep = firstStep.trim().ifEmpty { it.firstStep },
            postponeCount = 0,
        )
    }

    /** Moves an open task to the next day without counting it against the person. */
    suspend fun moveToTomorrow(id: String) = change(id) {
        val tomorrow = now().toLocalDate().plusDays(1)
        it.copy(
            // A deadline stays a deadline and keeps its time; a task without one stays without.
            dueDate = if (it.dueDate != null) tomorrow else null,
            plannedFor = tomorrow,
            snoozedUntil = null,
            remindAt = null,
        )
    }

    /** Makes [ids] the tasks picked for [date], replacing any earlier pick for that date. */
    suspend fun planDay(date: LocalDate, ids: Collection<String>) {
        val picked = ids.toSet()
        store.update { data ->
            data.copy(
                tasks = data.tasks.map { task ->
                    when {
                        task.id in picked -> task.copy(plannedFor = date, snoozedUntil = null, remindAt = null)
                        task.plannedFor == date -> task.copy(plannedFor = null)
                        else -> task
                    }
                },
            )
        }
    }

    /**
     * Applies what a model understood from a quick note that was first saved word for word as
     * [rawId]. The first draft replaces the raw task, unless the person has changed or closed it
     * in the meantime; further drafts (one note, several tasks) are added. Returns the tasks as
     * they now stand, or nothing when the parse was not applied.
     */
    suspend fun applyNoteParse(rawId: String, rawTitle: String, drafts: List<DraftTask>): List<Task> {
        if (drafts.isEmpty()) return emptyList()
        var applied = emptyList<Task>()
        store.update { data ->
            val raw = data.tasks.firstOrNull { it.id == rawId }
            if (raw == null || !raw.isOpen || raw.title != rawTitle) return@update data
            val first = drafts.first()
            val dueDate = first.dueDate ?: raw.dueDate
            val dueTime = if (dueDate != null) first.dueTime ?: raw.dueTime else null
            val replaced = raw.copy(
                title = first.title.trim().ifEmpty { raw.title },
                firstStep = first.firstStep ?: raw.firstStep,
                dueDate = dueDate,
                dueTime = dueTime,
                suggestedAt = first.suggestedAt.takeIf { dueTime == null },
            )
            val extra = drafts.drop(1).map { it.toTask(TaskSource.QUICK, null) }
            applied = listOf(replaced) + extra
            data.copy(tasks = data.tasks.map { if (it.id == rawId) replaced else it } + extra)
        }
        return applied
    }

    private fun DraftTask.toTask(source: TaskSource, pageId: String?) = Task(
        id = newId(),
        title = title.trim(),
        firstStep = firstStep?.trim()?.takeIf(String::isNotEmpty),
        dueDate = dueDate,
        dueTime = if (dueDate != null) dueTime else null,
        suggestedAt = suggestedAt.takeIf { dueDate == null || dueTime == null },
        source = source,
        pageId = pageId,
        createdAt = clock.millis(),
    )

    private suspend fun close(ids: Collection<String>, status: TaskStatus) {
        val set = ids.toSet()
        if (set.isEmpty()) return
        val at = clock.millis()
        store.update { data ->
            data.copy(
                tasks = data.tasks.map {
                    if (it.id in set && it.isOpen) {
                        it.copy(status = status, closedAt = at, snoozedUntil = null, remindAt = null)
                    } else {
                        it
                    }
                },
            )
        }
    }

    private suspend fun change(id: String, transform: (Task) -> Task) {
        store.update { data -> data.copy(tasks = data.tasks.map { if (it.id == id) transform(it) else it }) }
    }
}
