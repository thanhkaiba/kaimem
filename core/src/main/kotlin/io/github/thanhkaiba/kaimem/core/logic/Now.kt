package io.github.thanhkaiba.kaimem.core.logic

import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZonedDateTime

/** Why a task is the one shown now. The order is the order of preference. */
enum class NowReason {
    /** It has a set time, and that time is here (or was earlier today). */
    DUE_NOW,
    /** Its deadline is today. */
    DUE_TODAY,
    /** It was picked this morning as one of today's few tasks. */
    PLANNED_TODAY,
    /** Its date has passed. */
    CARRIED_OVER,
    /** Nothing says it must be today. */
    ANYTIME,
}

data class NowPick(val task: Task, val reason: NowReason)

/**
 * Decides which single task to put in front of the person.
 *
 * A task with a set time (an appointment, a call at 17:00) is not offered before its time: it
 * cannot be done early, and its reminder brings it up when the time comes.
 */
object NowPicker {
    /** A timed task counts as "now" this long before its time. */
    const val LEAD_MINUTES = 30L

    fun pick(tasks: List<Task>, now: ZonedDateTime): NowPick? = rank(tasks, now).firstOrNull()

    /** Every task that could be done now, best first. */
    fun rank(tasks: List<Task>, now: ZonedDateTime): List<NowPick> {
        val nowMillis = now.toInstant().toEpochMilli()
        val local = now.toLocalDateTime()
        return tasks
            .filter { it.isOpen && (it.snoozedUntil == null || it.snoozedUntil <= nowMillis) }
            .mapNotNull { task -> reasonFor(task, local)?.let { NowPick(task, it) } }
            .sortedWith(
                compareBy<NowPick> { it.reason.ordinal }
                    .thenBy { it.task.dueAt ?: LocalDateTime.MAX }
                    .thenBy { it.task.dueDate?.toEpochDay() ?: Long.MAX_VALUE }
                    .thenBy { it.task.createdAt }
                    .thenBy { it.task.id },
            )
    }

    /** The next open task that is waiting for its set time, if any. */
    fun nextTimed(tasks: List<Task>, now: ZonedDateTime): Task? {
        val local = now.toLocalDateTime()
        return tasks
            .filter { it.isOpen && it.dueAt != null && reasonFor(it, local) == null }
            .minByOrNull { it.dueAt!! }
    }

    /**
     * The next moment at which the pick can change with no change to the data: a timed task
     * comes within its lead, a snooze ends, or the day turns. Null when nothing is open.
     */
    fun nextChange(tasks: List<Task>, now: ZonedDateTime): ZonedDateTime? {
        val open = tasks.filter { it.isOpen }
        if (open.isEmpty()) return null
        val moments = buildList {
            add(now.toLocalDate().plusDays(1).atStartOfDay(now.zone))
            for (task in open) {
                task.dueAt?.let { add(it.minusMinutes(LEAD_MINUTES).atZone(now.zone)) }
                task.snoozedUntil?.let { add(Instant.ofEpochMilli(it).atZone(now.zone)) }
            }
        }
        return moments.filter { it.isAfter(now) }.minOrNull()
    }

    private fun reasonFor(task: Task, now: LocalDateTime): NowReason? {
        val today = now.toLocalDate()
        val dueAt = task.dueAt
        if (dueAt != null) {
            return when {
                dueAt.toLocalDate().isBefore(today) -> NowReason.CARRIED_OVER
                !dueAt.isAfter(now.plusMinutes(LEAD_MINUTES)) -> NowReason.DUE_NOW
                else -> null
            }
        }
        val dueDate = task.dueDate
        return when {
            dueDate == today -> NowReason.DUE_TODAY
            task.plannedFor == today -> NowReason.PLANNED_TODAY
            dueDate != null && dueDate.isBefore(today) -> NowReason.CARRIED_OVER
            else -> NowReason.ANYTIME
        }
    }
}
