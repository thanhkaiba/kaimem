package io.github.thanhkaiba.kaimem.core.logic

import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime

enum class ReminderKind {
    /** A task's set time has come. */
    TASK_DUE,
    /** A short snooze has ended. */
    TASK_BACK,
    /** Time to choose today's few tasks. */
    MORNING_PLAN,
    /** Time to photograph today's page. */
    EVENING_PAGE,
}

data class Reminder(val kind: ReminderKind, val at: ZonedDateTime, val taskId: String? = null)

/**
 * Works out which reminders fall in a stretch of time.
 *
 * The app keeps a single alarm for the next reminder. When it fires, the app asks for everything
 * that came due since the last time it looked ([due]), then sets the alarm for [next].
 */
object Reminders {
    /** A task reminder missed for longer than this (phone off) is not shown late. */
    private val TASK_GRACE: Duration = Duration.ofHours(12)

    /** A daily reminder missed for longer than this is skipped until its next day. */
    private val DAILY_GRACE: Duration = Duration.ofHours(2)

    /** Reminders with a time in ([after], [upTo]], oldest first. */
    fun due(
        tasks: List<Task>,
        morning: LocalTime,
        evening: LocalTime,
        after: ZonedDateTime,
        upTo: ZonedDateTime,
    ): List<Reminder> = candidates(tasks, morning, evening, after, upTo)
        .filter { it.at.isAfter(after) && !it.at.isAfter(upTo) }
        .filter { Duration.between(it.at, upTo) <= if (it.taskId != null) TASK_GRACE else DAILY_GRACE }
        .sortedBy { it.at }

    /** The first reminder strictly after [after], or null when nothing is scheduled. */
    fun next(tasks: List<Task>, morning: LocalTime, evening: LocalTime, after: ZonedDateTime): Reminder? =
        candidates(tasks, morning, evening, after, after.plusDays(2))
            .filter { it.at.isAfter(after) }
            .minByOrNull { it.at }

    private fun candidates(
        tasks: List<Task>,
        morning: LocalTime,
        evening: LocalTime,
        from: ZonedDateTime,
        to: ZonedDateTime,
    ): List<Reminder> {
        val zone = from.zone
        val out = mutableListOf<Reminder>()
        val open = tasks.filter { it.isOpen }
        for (task in open) {
            task.dueAt?.atZone(zone)?.let { due ->
                // Put off past its own time, the task comes back when the snooze ends, not twice.
                val snoozedPast = (task.snoozedUntil ?: 0) > due.toInstant().toEpochMilli()
                if (!snoozedPast) out += Reminder(ReminderKind.TASK_DUE, due, task.id)
            }
            task.remindAt?.let {
                out += Reminder(ReminderKind.TASK_BACK, java.time.Instant.ofEpochMilli(it).atZone(zone), task.id)
            }
        }
        val weekAgo = from.minusDays(7).toInstant().toEpochMilli()
        val inUse = open.isNotEmpty() || tasks.any { (it.closedAt ?: 0) >= weekAgo }
        var day = from.toLocalDate()
        val lastDay = to.toLocalDate()
        while (!day.isAfter(lastDay)) {
            // The morning plan has nothing to offer when there are no open tasks.
            if (open.isNotEmpty()) out += Reminder(ReminderKind.MORNING_PLAN, day.atTime(morning).atZone(zone))
            // The evening page is for someone using the notebook: not before the first task
            // exists, and not after a week in which nothing was open or closed.
            if (inUse) out += Reminder(ReminderKind.EVENING_PAGE, day.atTime(evening).atZone(zone))
            day = day.plusDays(1)
        }
        return out
    }
}
