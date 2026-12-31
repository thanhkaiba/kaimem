package io.github.thanhkaiba.kaimem.core.logic

import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Reminder times the page reader proposes for lines that name none.
 *
 * A proposal is shown to the person and becomes a reminder only when they accept it. What the
 * reader returns is checked here first, because a proposal that is already past, or that
 * contradicts what the person wrote, would be worse than none.
 */
object Suggestions {
    /** A proposal this close to now would fire before the person has put the phone down. */
    const val MIN_LEAD_MINUTES = 10L

    /** Further out than this, the proposal is a guess about a day the person has not planned. */
    const val MAX_DAYS_AHEAD = 14L

    /**
     * The proposal to show for a line, or null when there is none worth showing.
     *
     * [dueDate] and [dueTime] are what the line itself says. A line with a time needs no
     * proposal. A line with a date keeps that date: only the time of day is proposed.
     */
    fun usable(
        dueDate: LocalDate?,
        dueTime: LocalTime?,
        suggestedDate: LocalDate?,
        suggestedTime: LocalTime?,
        now: ZonedDateTime,
    ): LocalDateTime? {
        if (dueTime != null || suggestedTime == null) return null
        val date = dueDate ?: suggestedDate ?: return null
        val at = LocalDateTime.of(date, suggestedTime)
        val current = now.toLocalDateTime()
        if (at.isBefore(current.plusMinutes(MIN_LEAD_MINUTES))) return null
        if (dueDate == null && date.isAfter(now.toLocalDate().plusDays(MAX_DAYS_AHEAD))) return null
        return at
    }

    /**
     * The proposal still on offer for a saved task, or null when there is nothing to ask: the
     * task is closed, has a time of its own, or the proposed moment has passed. A date the task
     * has gained since wins over the proposed one.
     */
    fun pending(task: Task, now: ZonedDateTime): LocalDateTime? {
        val proposed = task.suggestedAt ?: return null
        if (!task.isOpen || task.dueTime != null) return null
        val at = LocalDateTime.of(task.dueDate ?: proposed.toLocalDate(), proposed.toLocalTime())
        return at.takeIf { it.isAfter(now.toLocalDateTime()) }
    }
}
