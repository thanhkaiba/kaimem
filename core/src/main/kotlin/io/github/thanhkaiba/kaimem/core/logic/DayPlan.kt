package io.github.thanhkaiba.kaimem.core.logic

import io.github.thanhkaiba.kaimem.core.model.Task
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import java.time.ZoneId
import java.time.ZonedDateTime

/** The morning suggestion and the evening look back. */
object DayPlan {
    /** Few enough to copy by hand into the notebook, and to finish. */
    const val TASKS_PER_DAY = 3

    /**
     * What to suggest for today: tasks already picked for today first, then the rest in the order
     * the "now" card would offer them. Snoozes are ignored, since planning the day is the moment
     * to reconsider them.
     */
    fun suggest(tasks: List<Task>, now: ZonedDateTime, count: Int = TASKS_PER_DAY): List<Task> {
        val today = now.toLocalDate()
        val awake = tasks.map { it.copy(snoozedUntil = null) }
        val ranked = NowPicker.rank(awake, now).map { it.task.id }
        val byId = tasks.associateBy { it.id }
        val planned = ranked.filter { byId.getValue(it).plannedFor == today }
        val others = ranked.filter { byId.getValue(it).plannedFor != today }
        return (planned + others).take(maxOf(count, planned.size)).map(byId::getValue)
    }

    /** Open tasks that have a set time today, earliest first. */
    fun timedToday(tasks: List<Task>, now: ZonedDateTime): List<Task> {
        val today = now.toLocalDate()
        return tasks.filter { it.isOpen && it.dueTime != null && it.dueDate == today }.sortedBy { it.dueTime }
    }

    /** Tasks closed as done on the day of [now]. */
    fun doneToday(tasks: List<Task>, now: ZonedDateTime): List<Task> {
        val today = now.toLocalDate()
        return tasks.filter {
            it.status == TaskStatus.DONE && it.closedAt != null && dayOf(it.closedAt, now.zone) == today
        }
    }

    /** Open tasks that were meant for today or earlier: the ones to decide about in the evening. */
    fun leftOver(tasks: List<Task>, now: ZonedDateTime): List<Task> {
        val today = now.toLocalDate()
        return tasks.filter { task ->
            task.isOpen && (
                (task.dueDate != null && !task.dueDate.isAfter(today)) ||
                    (task.plannedFor != null && !task.plannedFor.isAfter(today))
                )
        }.sortedWith(compareBy<Task> { it.dueDate ?: it.plannedFor }.thenBy { it.createdAt })
    }

    private fun dayOf(millis: Long, zone: ZoneId) = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
}
